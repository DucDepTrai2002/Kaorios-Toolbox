#include "diagnostic.h"

#include <algorithm>
#include <atomic>
#include <cctype>
#include <set>

namespace kaoripif {
namespace {
constexpr std::size_t kMaxEntries = 512;
constexpr std::size_t kMaxField = 256;
bool key_char(unsigned char c) {
    return std::isalnum(c) || c == '_' || c == '.' || c == '-';
}
bool valid_pattern(std::string_view value) {
    if (value.empty() || value.size() > kMaxField) return false;
    if (value.rfind("*.", 0) == 0) value.remove_prefix(2);
    if (value.empty() || value.find('*') != std::string_view::npos || value.front() == '.' || value.back() == '.') return false;
    bool component = false;
    for (unsigned char c : value) {
        if (c == '.') { if (!component) return false; component = false; }
        else if (key_char(c)) component = true;
        else return false;
    }
    return component;
}
}
struct Diagnostic::Snapshot {
    std::map<std::string, std::string, std::less<>> exact;
    std::vector<Entry> wildcards;
};
Diagnostic::Diagnostic() : snapshot_(std::make_shared<const Snapshot>()) {}

bool Diagnostic::valid(const std::vector<Entry>& entries) {
    if (entries.size() > kMaxEntries) return false;
    std::set<std::string> seen;
    std::size_t bytes = 0;
    for (const auto& entry : entries) {
        if (!valid_pattern(entry.pattern) || entry.value.size() > kMaxField || entry.value.find('\0') != std::string::npos) return false;
        bytes += entry.pattern.size() + entry.value.size();
        if (bytes > 64 * 1024 || !seen.insert(entry.pattern).second) return false;
    }
    return true;
}

Status Diagnostic::initialize() {
    std::unique_lock lock(mutex_);
    if (!initialized_) {
        const std::vector<Entry> probe{{"selftest.exact", "exact"}, {"*.selftest", "wildcard"}};
        if (!valid(probe)) return {State::kInvalidInput, "selftest validation failed"};
        auto test = std::make_shared<Snapshot>();
        test->exact.emplace(probe[0].pattern, probe[0].value);
        test->wildcards.push_back(probe[1]);
        if (resolve(*test, "selftest.exact") != "exact" || resolve(*test, "vendor.selftest") != "wildcard")
            return {State::kInvalidInput, "selftest lookup failed"};
        initialized_ = true;
    }
    return {State::kReady, "selftest passed"};
}

Status Diagnostic::replace(const std::vector<Entry>& entries) {
    if (!valid(entries)) return {State::kInvalidInput, "invalid configuration"};
    auto next = std::make_shared<Snapshot>();
    for (const auto& entry : entries) {
        if (entry.pattern.rfind("*.", 0) == 0) next->wildcards.push_back(entry);
        else next->exact.emplace(entry.pattern, entry.value);
    }
    std::sort(next->wildcards.begin(), next->wildcards.end(), [](const Entry& a, const Entry& b) {
        return a.pattern.size() > b.pattern.size();
    });
    std::unique_lock lock(mutex_);
    if (!initialized_) return {State::kDisabled, "initialize first"};
    snapshot_ = std::move(next);
    return {State::kReady, "configuration replaced"};
}

std::string Diagnostic::resolve(const Snapshot& snapshot, std::string_view key) {
    if (!valid_pattern(key)) return {};
    const auto exact = snapshot.exact.find(key);
    if (exact != snapshot.exact.end()) return exact->second;
    for (const auto& entry : snapshot.wildcards) {
        const std::string_view suffix(entry.pattern.data() + 1, entry.pattern.size() - 1);
        if (key.size() > suffix.size() && key.substr(key.size() - suffix.size()) == suffix) return entry.value;
    }
    return {};
}

std::string Diagnostic::resolve(std::string_view key) const {
    std::shared_ptr<const Snapshot> current;
    {
        std::shared_lock lock(mutex_);
        if (!initialized_) return {};
        current = snapshot_;
    }
    return resolve(*current, key);
}
}  // namespace kaoripif
