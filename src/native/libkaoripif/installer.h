#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace kaoripif {

// Status codes aligned with the verified prop_area installer contract.
constexpr int ERR_PROCESS_GATE = -1;        // getuid()/cmdline gate rejected
constexpr int ERR_INVALID_ARGS = -2;        // empty or malformed override list
constexpr int ERR_MAPS_OPEN = -3;           // /proc/self/maps could not be read
constexpr int ERR_ENTRY_FAILED = -4;        // layout rejected / snapshot changed
constexpr int ERR_PROP_OPEN = -5;           // open/fstat/header validation failed
constexpr int ERR_MMAP = -6;                // staging mmap/mremap failed
constexpr int ERR_MPROTECT = -7;            // mprotect staging buffer failed
constexpr int ERR_POST_INSTALL = -8;        // readback or residency check failed
constexpr int ERR_NO_TARGETS = -11;         // no area held a target property
constexpr int ERR_ALREADY_INSTALLED = -12;  // repeat call or rollback failure

// Bionic property area layout and constants.
constexpr uint32_t PROP_AREA_MAGIC = 0x504f5250;      // "PROP"
constexpr uint32_t PROP_AREA_VERSION = 0xfc6ed0ab;
constexpr uint32_t PROP_AREA_MIN_BYTES = 0x14;
constexpr size_t PROP_AREA_HEADER_SIZE = 128;         // 0x80 bytes
constexpr size_t PROP_KEY_MAX = 256;

// prop_info: serial(4) + value[92] + name[]. Long values store a delta from
// prop_info at byte offset 60 and poison value[] with PROP_LONG_ERROR_MESSAGE.
constexpr size_t PROP_VALUE_MAX = 92;
constexpr size_t PROP_LEGACY_VALUE_LIMIT = 91;
constexpr size_t PROP_LONG_VALUE_MAX = 4096;
constexpr uint32_t PROP_LONG_FLAG = 0x10000;
constexpr size_t PROP_LONG_OFFSET = 60;
constexpr uint32_t PROP_SERIAL_MASK = 0x00fefffe;
constexpr size_t PROP_MIN_ENTRY_SIZE = 0x60;          // serial + value[92]
constexpr const char* PROP_LONG_ERROR_MESSAGE =
    "Must use __system_property_read_callback() to read";
constexpr size_t PROP_LONG_ERROR_MAX = 56;

struct prop_area_header {
    uint32_t bytes_used;   // payload bytes after the 128-byte header
    uint32_t serial;
    uint32_t magic;
    uint32_t version;
    uint32_t reserved[28];
};

struct prop_info {
    uint32_t serial;
    char value[PROP_VALUE_MAX];
    char name[0];
};

struct PropertyOverride {
    std::string key;
    std::string value;
};

int install_native_pif(const std::vector<PropertyOverride>& overrides);

bool check_uid_gate();
bool check_process_gate();

#ifdef KAORIPIF_INSTALLER_TEST
void reset_installer_state_for_test();
void set_test_uid(uint32_t uid);
void set_test_cmdline(const std::string& cmdline);
void set_test_prop_area_prefix(const std::string& prefix);
void register_synthetic_prop(const std::string& key, uintptr_t address);
void set_test_fail_mremap(bool fail);
void set_test_fail_readback(bool fail);
#endif

} // namespace kaoripif
