#pragma once

#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <shared_mutex>
#include <string>
#include <string_view>
#include <vector>

namespace kaoripif {

enum class State { kDisabled, kReady, kInvalidInput };
struct Status { State state; std::string detail; };
struct Entry { std::string pattern; std::string value; };

class Diagnostic final {
public:
    Diagnostic();
    Status initialize();
    Status replace(const std::vector<Entry>& entries);
    std::string resolve(std::string_view key) const;
    static bool valid(const std::vector<Entry>& entries);
private:
    struct Snapshot;
    static std::string resolve(const Snapshot& snapshot, std::string_view key);
    mutable std::shared_mutex mutex_;
    std::shared_ptr<const Snapshot> snapshot_;
    bool initialized_ = false;
};

}  // namespace kaoripif
