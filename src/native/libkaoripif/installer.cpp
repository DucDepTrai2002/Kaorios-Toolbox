#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include "installer.h"

#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <sys/types.h>
#include <fcntl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdio>
#include <cstring>
#include <limits>
#include <mutex>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

#ifdef ANDROID
#include <android/log.h>
#include <sys/system_properties.h>
#define LOG_TAG "KaoriosPifNative"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGW(...) fprintf(stderr, __VA_ARGS__)
#define LOGE(...) fprintf(stderr, __VA_ARGS__)
#endif

namespace kaoripif {

namespace {

constexpr const char* kPropertyAreaPrefix = "/dev/__properties__/";
constexpr const char* kMapsPath = "/proc/self/maps";
constexpr std::string_view kDroidGuardProcess = "com.google.android.gms.unstable";
constexpr std::string_view kVendingProcess = "com.android.vending";
constexpr size_t kProcessCmdlineBufferSize = 64;
constexpr size_t kMaxOverrides = 256;

std::mutex g_mutex;
bool g_installed = false;

#ifdef KAORIPIF_INSTALLER_TEST
int32_t g_test_uid = -1;
std::string g_test_cmdline;
std::string g_test_prop_prefix;
bool g_test_fail_mremap = false;
bool g_test_fail_readback = false;

struct SyntheticProp {
    std::string key;
    uintptr_t address;
};
std::vector<SyntheticProp> g_synthetic_props;
#endif

struct LiveProperty {
    std::string name;
    uintptr_t address = 0;
    uint32_t serial = 0;
};

struct AreaEntry {
    size_t offset = 0;
    std::string key;
    std::string value;
    uint32_t serial = 0;
};

struct AreaRecord {
    uintptr_t start = 0;
    uintptr_t end = 0;
    size_t length = 0;
    std::string path;
    dev_t device = 0;
    ino_t inode = 0;
    int fd = -1;
    bool installed = false;
    std::vector<AreaEntry> entries;

    AreaRecord() = default;
    AreaRecord(const AreaRecord&) = delete;
    AreaRecord& operator=(const AreaRecord&) = delete;
    AreaRecord(AreaRecord&& other) noexcept
        : start(other.start), end(other.end), length(other.length),
          path(std::move(other.path)), device(other.device), inode(other.inode),
          fd(other.fd), installed(other.installed),
          entries(std::move(other.entries)) {
        other.fd = -1;
        other.installed = false;
    }
    AreaRecord& operator=(AreaRecord&& other) noexcept {
        if (this != &other) {
            if (fd >= 0) close(fd);
            start = other.start;
            end = other.end;
            length = other.length;
            path = std::move(other.path);
            device = other.device;
            inode = other.inode;
            fd = other.fd;
            installed = other.installed;
            entries = std::move(other.entries);
            other.fd = -1;
            other.installed = false;
        }
        return *this;
    }
    ~AreaRecord() {
        if (fd >= 0) {
            close(fd);
            fd = -1;
        }
    }
};

struct MapsLine {
    uintptr_t start = 0;
    uintptr_t end = 0;
    unsigned int device_major = 0;
    unsigned int device_minor = 0;
    unsigned long long inode = 0;
    std::string path;
};

bool parse_maps_line(const char* line, MapsLine* out) {
    unsigned long start = 0;
    unsigned long end = 0;
    char perms[8] = {};
    unsigned long long offset = 0;
    unsigned int major_id = 0;
    unsigned int minor_id = 0;
    unsigned long long inode = 0;
    int consumed = 0;

    if (sscanf(line, "%lx-%lx %4s %llx %x:%x %llu %n",
               &start, &end, perms, &offset, &major_id, &minor_id,
               &inode, &consumed) != 7 || consumed < 1) {
        return false;
    }
    if (end <= start || strlen(perms) != 4) return false;
    if (perms[0] != 'r' && perms[0] != '-') return false;
    if (perms[1] != 'w' && perms[1] != '-') return false;
    if (perms[2] != 'x' && perms[2] != '-') return false;
    if (perms[3] != 's' && perms[3] != 'p') return false;

    const char* path = line + consumed;
    while (*path == ' ') ++path;
    std::string path_text(path);
    while (!path_text.empty() &&
           (path_text.back() == '\n' || path_text.back() == '\r')) {
        path_text.pop_back();
    }
    constexpr std::string_view kDeleted = " (deleted)";
    if (path_text.size() > kDeleted.size() &&
        path_text.compare(path_text.size() - kDeleted.size(),
                          kDeleted.size(), kDeleted) == 0) {
        path_text.resize(path_text.size() - kDeleted.size());
    }
    if (path_text.empty()) return false;

    out->start = start;
    out->end = end;
    out->device_major = major_id;
    out->device_minor = minor_id;
    out->inode = inode;
    out->path = std::move(path_text);
    return true;
}

#ifdef ANDROID
struct SnapshotContext {
    std::vector<LiveProperty>* properties = nullptr;
    uintptr_t address = 0;
};

void snapshot_read_callback(void* cookie, const char* name, const char* /*value*/,
                            uint32_t serial) {
    auto* context = static_cast<SnapshotContext*>(cookie);
    if (name != nullptr) {
        context->properties->push_back({name, context->address, serial});
    }
}

void snapshot_foreach_callback(const ::prop_info* pi, void* cookie) {
    auto* context = static_cast<SnapshotContext*>(cookie);
    context->address = reinterpret_cast<uintptr_t>(pi);
    __system_property_read_callback(pi, snapshot_read_callback, context);
}
#endif

std::vector<LiveProperty> harvest_live_properties() {
    std::vector<LiveProperty> properties;
#if defined(ANDROID)
    SnapshotContext context{&properties, 0};
    if (__system_property_foreach(snapshot_foreach_callback, &context) != 0) {
        properties.clear();
    }
#elif defined(KAORIPIF_INSTALLER_TEST)
    for (const auto& synthetic : g_synthetic_props) {
        LiveProperty property{synthetic.key, synthetic.address, 0};
        if (synthetic.address != 0) {
            property.serial =
                reinterpret_cast<const prop_info*>(synthetic.address)->serial;
        }
        properties.push_back(std::move(property));
    }
#endif
    return properties;
}

bool is_allowed_process_name(std::string_view name) {
    return name == kDroidGuardProcess || name == kVendingProcess;
}

bool match_override_pattern(const std::string& pattern, const std::string& name,
                            int* score_out, bool* is_wildcard_out) {
    const size_t star = pattern.find('*');
    if (star == std::string::npos) {
        if (pattern != name) return false;
        *score_out = std::numeric_limits<int>::max();
        *is_wildcard_out = false;
        return true;
    }
    // Wildcards stay scoped to ro.* properties so persist.*/sys.* cannot be matched.
    if (name.compare(0, 3, "ro.") != 0) return false;
    const size_t prefix_len = star;
    const size_t suffix_len = pattern.size() - star - 1;
    if (name.size() <= prefix_len + suffix_len) return false;
    if (prefix_len > 0 && name.compare(0, prefix_len, pattern, 0, prefix_len) != 0) {
        return false;
    }
    if (suffix_len > 0 &&
        name.compare(name.size() - suffix_len, suffix_len,
                     pattern, star + 1, suffix_len) != 0) {
        return false;
    }
    *score_out = static_cast<int>(prefix_len + suffix_len);
    *is_wildcard_out = true;
    return true;
}

bool rollback_areas(const std::vector<AreaRecord*>& areas) {
    bool ok = true;
    for (auto* area : areas) {
        if (!area->installed || area->fd < 0) continue;
        void* restored = mmap(reinterpret_cast<void*>(area->start), area->length,
                              PROT_READ, MAP_PRIVATE | MAP_FIXED, area->fd, 0);
        if (restored == MAP_FAILED) {
            LOGE("rollback failed: errno=%d\n", errno);
            ok = false;
            continue;
        }
        area->installed = false;
    }
    return ok;
}

bool valid_header(const prop_area_header& header, size_t area_length) {
    return area_length >= PROP_AREA_HEADER_SIZE &&
           header.magic == PROP_AREA_MAGIC &&
           header.version == PROP_AREA_VERSION &&
           header.bytes_used >= PROP_AREA_MIN_BYTES &&
           header.bytes_used <= area_length - PROP_AREA_HEADER_SIZE;
}

bool validate_area_header(int fd, size_t mapped_length, prop_area_header* out) {
    prop_area_header header = {};
    if (pread(fd, &header, sizeof(header), 0) != static_cast<ssize_t>(sizeof(header))) {
        return false;
    }
    if (!valid_header(header, mapped_length)) return false;
    *out = header;
    return true;
}

bool write_entry(void* base, size_t area_length, size_t offset,
                 const std::string& key, const std::string& value,
                 uint32_t expected_serial) {
    if (base == nullptr) return false;
    auto* bytes = static_cast<char*>(base);
    auto* header = reinterpret_cast<prop_area_header*>(bytes);
    if (!valid_header(*header, area_length)) return false;
    if (offset < PROP_AREA_HEADER_SIZE || (offset & 3u) != 0) return false;

    const size_t used_end = PROP_AREA_HEADER_SIZE + header->bytes_used;
    if (used_end < offset || used_end - offset < PROP_MIN_ENTRY_SIZE) return false;
    if ((expected_serial & 1u) != 0) return false;

    auto* info = reinterpret_cast<prop_info*>(bytes + offset);
    if (info->serial != expected_serial) return false;

    const size_t name_offset = offset + PROP_MIN_ENTRY_SIZE;
    if (name_offset > used_end || used_end - name_offset < key.size() + 1) return false;
    if (memcmp(bytes + name_offset, key.c_str(), key.size() + 1) != 0) return false;

    const uint32_t next_serial = (expected_serial & PROP_SERIAL_MASK) + 2u;
    const uint32_t length_bits = static_cast<uint32_t>(value.size()) << 24;

    if (value.size() < PROP_VALUE_MAX) {
        if (value.size() > PROP_LEGACY_VALUE_LIMIT) return false;
        memset(info->value, 0, PROP_VALUE_MAX);
        memcpy(info->value, value.data(), value.size());
        info->value[value.size()] = '\0';
        info->serial = length_bits | next_serial;
        return true;
    }

    if (key.compare(0, 3, "ro.") == 0) return false;
    const size_t long_offset =
        (static_cast<size_t>(header->bytes_used) + 3u) & ~size_t(3u);
    const size_t body_pos = PROP_AREA_HEADER_SIZE + long_offset;
    if (body_pos <= offset || value.size() + 1 > area_length - body_pos) return false;

    const size_t delta = body_pos - offset;
    if (delta > UINT32_MAX) return false;

    char* long_value = bytes + body_pos;
    memcpy(long_value, value.data(), value.size());
    long_value[value.size()] = '\0';

    memset(info->value, 0, PROP_VALUE_MAX);
    const size_t message_len = strlen(PROP_LONG_ERROR_MESSAGE);
    memcpy(info->value, PROP_LONG_ERROR_MESSAGE,
           message_len < PROP_LONG_ERROR_MAX ? message_len : PROP_LONG_ERROR_MAX);

    const uint32_t stored_offset = static_cast<uint32_t>(delta);
    memcpy(bytes + offset + PROP_LONG_OFFSET, &stored_offset, sizeof(stored_offset));
    header->bytes_used = static_cast<uint32_t>(long_offset + value.size() + 1);
    info->serial = length_bits | next_serial | PROP_LONG_FLAG;
    return true;
}

bool verify_entry(const AreaRecord& area, const AreaEntry& entry) {
    const auto* info =
        reinterpret_cast<const prop_info*>(area.start + entry.offset);
    if ((info->serial & PROP_LONG_FLAG) != 0) {
        uint32_t delta = 0;
        memcpy(&delta,
               reinterpret_cast<const char*>(info) + PROP_LONG_OFFSET,
               sizeof(delta));
        if (delta == 0) return false;
        const char* base = reinterpret_cast<const char*>(info) + delta;
        const size_t body_pos =
            static_cast<size_t>(base - reinterpret_cast<const char*>(area.start));
        if (body_pos >= area.length) return false;
        const size_t available = area.length - body_pos;
        if (strnlen(base, available) != entry.value.size()) return false;
        return memcmp(base, entry.value.data(), entry.value.size()) == 0;
    }

    if ((info->serial >> 24) != entry.value.size()) return false;
    if (entry.value.size() >= PROP_VALUE_MAX) return false;
    if (memcmp(info->value, entry.value.data(), entry.value.size()) != 0) return false;
    return info->value[entry.value.size()] == '\0';
}

bool verify_entries(const std::vector<AreaRecord*>& areas) {
#ifdef KAORIPIF_INSTALLER_TEST
    if (g_test_fail_readback) return false;
#endif
    for (const auto* area : areas) {
        for (const auto& entry : area->entries) {
            if (verify_entry(*area, entry)) continue;
#ifdef ANDROID
            if (__system_property_find(entry.key.c_str()) !=
                reinterpret_cast<const ::prop_info*>(area->start + entry.offset)) {
                LOGE("snapshot changed for property %s\n", entry.key.c_str());
            }
#endif
            return false;
        }
    }
    return true;
}

bool verify_residency(const std::vector<AreaRecord*>& areas) {
    if (areas.empty()) return true;
    FILE* maps = fopen(kMapsPath, "re");
    if (maps == nullptr) return false;

    size_t found = 0;
    char line[1024];
    while (fgets(line, sizeof(line), maps) != nullptr) {
        MapsLine parsed;
        if (!parse_maps_line(line, &parsed)) continue;
        for (const auto* area : areas) {
            if (parsed.start == area->start &&
                parsed.end == area->end &&
                parsed.path == area->path &&
                major(area->device) == parsed.device_major &&
                minor(area->device) == parsed.device_minor &&
                static_cast<unsigned long long>(area->inode) == parsed.inode) {
                ++found;
            }
        }
    }
    fclose(maps);
    return found == areas.size();
}

int validate_overrides(const std::vector<PropertyOverride>& overrides) {
    if (overrides.empty() || overrides.size() > kMaxOverrides) {
        return ERR_INVALID_ARGS;
    }
    for (const auto& item : overrides) {
        if (item.key.empty() ||
            item.key.size() > PROP_KEY_MAX ||
            item.value.size() > PROP_LONG_VALUE_MAX) {
            return ERR_INVALID_ARGS;
        }
        const size_t star = item.key.find('*');
        if (star != std::string::npos &&
            (item.key == "*" || item.key.find('*', star + 1) != std::string::npos)) {
            return ERR_INVALID_ARGS;
        }
    }
    return 0;
}

int collect_prop_areas(const std::string& area_prefix,
                       std::vector<AreaRecord>* out_areas) {
    FILE* maps = fopen(kMapsPath, "re");
    if (maps == nullptr) return ERR_MAPS_OPEN;

    size_t candidate_count = 0;
    char line[1024];
    while (fgets(line, sizeof(line), maps) != nullptr) {
        MapsLine parsed;
        if (!parse_maps_line(line, &parsed) ||
            parsed.path.compare(0, area_prefix.size(), area_prefix) != 0) {
            continue;
        }
        const size_t length = parsed.end - parsed.start;
        if (length < PROP_AREA_HEADER_SIZE) continue;
        ++candidate_count;

        const dev_t device = makedev(parsed.device_major, parsed.device_minor);
        const auto inode = static_cast<ino_t>(parsed.inode);
        int fd = open(parsed.path.c_str(), O_RDONLY | O_CLOEXEC);
        if (fd < 0) continue;

        struct stat status = {};
        prop_area_header header = {};
        if (fstat(fd, &status) != 0 || !S_ISREG(status.st_mode) ||
            status.st_dev != device || status.st_ino != inode ||
            !validate_area_header(fd, length, &header) ||
            static_cast<size_t>(status.st_size) <
                PROP_AREA_HEADER_SIZE + header.bytes_used) {
            close(fd);
            continue;
        }

        AreaRecord area;
        area.start = parsed.start;
        area.end = parsed.end;
        area.length = length;
        area.path = std::move(parsed.path);
        area.device = device;
        area.inode = inode;
        area.fd = fd;
        out_areas->push_back(std::move(area));
    }
    fclose(maps);

    if (candidate_count == 0) return ERR_MAPS_OPEN;
    if (out_areas->size() != candidate_count) {
        LOGW("ignored %zu non-prop-area mappings\n",
             candidate_count - out_areas->size());
    }
    return out_areas->empty() ? ERR_PROP_OPEN : 0;
}

int plan_area_entries(const std::vector<LiveProperty>& live,
                      const std::vector<PropertyOverride>& overrides,
                      std::vector<AreaRecord>* areas) {
    int matched = 0;
    for (const auto& property : live) {
        if (property.address == 0) continue;
        const PropertyOverride* best = nullptr;
        int best_score = -1;
        bool best_is_wildcard = false;
        for (const auto& item : overrides) {
            int score = -1;
            bool is_wildcard = false;
            if (match_override_pattern(item.key, property.name,
                                       &score, &is_wildcard) &&
                score > best_score) {
                best = &item;
                best_score = score;
                best_is_wildcard = is_wildcard;
            }
        }
        if (best == nullptr) continue;
        if (best_is_wildcard && best->value.size() >= PROP_VALUE_MAX) {
            LOGW("Property '%s' override exceeds PROP_VALUE_MAX; skipping\n",
                 property.name.c_str());
            continue;
        }
        for (auto& area : *areas) {
            if (property.address < area.start ||
                property.address + PROP_MIN_ENTRY_SIZE > area.end) {
                continue;
            }
            area.entries.push_back({property.address - area.start,
                                    property.name, best->value, property.serial});
            ++matched;
            break;
        }
    }
    return matched;
}

int apply_area(AreaRecord& area, size_t completed_count) {
    void* staging = mmap(nullptr, area.length, PROT_READ | PROT_WRITE,
                         MAP_PRIVATE, area.fd, 0);
    if (staging == MAP_FAILED) return ERR_MMAP;

    memcpy(staging, reinterpret_cast<const void*>(area.start), area.length);

    for (const auto& entry : area.entries) {
        if (!write_entry(staging, area.length, entry.offset, entry.key,
                         entry.value, entry.serial)) {
            LOGW("layout rejected name=%s offset=%zu area=%zu used=%u\n",
                 entry.key.c_str(), entry.offset, area.length,
                 reinterpret_cast<const prop_area_header*>(staging)->bytes_used);
            munmap(staging, area.length);
            return ERR_ENTRY_FAILED;
        }
    }

    if (mprotect(staging, area.length, PROT_READ) != 0) {
        munmap(staging, area.length);
        return ERR_MPROTECT;
    }

#ifdef KAORIPIF_INSTALLER_TEST
    if (g_test_fail_mremap && completed_count == 1) {
        munmap(staging, area.length);
        return ERR_MMAP;
    }
#else
    (void)completed_count;
#endif

    void* remapped = mremap(staging, area.length, area.length,
                            MREMAP_MAYMOVE | MREMAP_FIXED,
                            reinterpret_cast<void*>(area.start));
    if (remapped == MAP_FAILED) {
        munmap(staging, area.length);
        return ERR_MMAP;
    }
    area.installed = true;
    return 0;
}

} // namespace

bool check_uid_gate() {
#ifdef KAORIPIF_INSTALLER_TEST
    if (g_test_uid >= 0) {
        return (static_cast<uint32_t>(g_test_uid) % 100000) >= 10000;
    }
#endif
    return (getuid() % 100000) >= 10000;
}

bool check_process_gate() {
#ifdef KAORIPIF_INSTALLER_TEST
    if (!g_test_cmdline.empty()) {
        return is_allowed_process_name(g_test_cmdline);
    }
#endif
    int fd = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    char buffer[kProcessCmdlineBufferSize] = {};
    const ssize_t read_bytes = read(fd, buffer, sizeof(buffer));
    close(fd);
    if (read_bytes <= 0) return false;
    const size_t nread = static_cast<size_t>(read_bytes);
    const size_t len = strnlen(buffer, nread);
    if (len >= nread) return false;
    return is_allowed_process_name(std::string_view(buffer, len));
}

#ifdef KAORIPIF_INSTALLER_TEST
void reset_installer_state_for_test() {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_installed = false;
    g_test_uid = -1;
    g_test_cmdline.clear();
    g_test_prop_prefix.clear();
    g_test_fail_mremap = false;
    g_test_fail_readback = false;
    g_synthetic_props.clear();
}

void set_test_uid(uint32_t uid) { g_test_uid = static_cast<int32_t>(uid); }
void set_test_cmdline(const std::string& cmdline) { g_test_cmdline = cmdline; }
void set_test_prop_area_prefix(const std::string& prefix) { g_test_prop_prefix = prefix; }
void register_synthetic_prop(const std::string& key, uintptr_t address) {
    g_synthetic_props.push_back({key, address});
}
void set_test_fail_mremap(bool fail) { g_test_fail_mremap = fail; }
void set_test_fail_readback(bool fail) { g_test_fail_readback = fail; }
#endif

int install_native_pif(const std::vector<PropertyOverride>& overrides) {
    if (!check_uid_gate() || !check_process_gate()) return ERR_PROCESS_GATE;
    if (int rc = validate_overrides(overrides); rc != 0) return rc;

    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_installed) return ERR_ALREADY_INSTALLED;

    const std::string area_prefix =
#ifdef KAORIPIF_INSTALLER_TEST
        g_test_prop_prefix.empty() ? std::string(kPropertyAreaPrefix) : g_test_prop_prefix;
#else
        std::string(kPropertyAreaPrefix);
#endif

    const std::vector<LiveProperty> live = harvest_live_properties();
    std::vector<AreaRecord> areas;
    if (int rc = collect_prop_areas(area_prefix, &areas); rc != 0) return rc;

    const int matched = plan_area_entries(live, overrides, &areas);
    if (matched == 0) return ERR_NO_TARGETS;

    std::vector<AreaRecord*> completed;
    for (auto& area : areas) {
        if (area.entries.empty()) continue;
        if (int rc = apply_area(area, completed.size()); rc != 0) {
            const bool restored = rollback_areas(completed);
            return (rc == ERR_MMAP && !restored) ? ERR_ALREADY_INSTALLED : rc;
        }
        completed.push_back(&area);
    }

    if (!verify_entries(completed) || !verify_residency(completed)) {
        const bool restored = rollback_areas(completed);
        return restored ? ERR_POST_INSTALL : ERR_ALREADY_INSTALLED;
    }

    g_installed = true;
    return matched;
}

} // namespace kaoripif
