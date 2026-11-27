# Standalone Native Diagnostic Library (`libkaoripif_diagnostic.so`) Specification

## 1. Executive Summary and Architecture Scope

`libkaoripif_diagnostic.so` is a standalone, read-only native C++20 diagnostic utility engineered for Android ROM environments. It provides isolated hardware property resolution and system telemetry without hooking platform memory, modifying Bionic property spaces, or intercepting Keystore attestation calls.

### Core Architectural Invariants
1. **Strictly Read-Only Operation**: The diagnostic library installs zero memory-mapping hooks, issues no `mremap` or `mprotect` calls, performs no `__system_property_set` operations, and does not alter Bionic property structures (`struct prop_area`).
2. **Explicit Opt-In Activation**: Runtime initialization is driven strictly by explicit invocation of `PifNative.initialize()`. The library is never automatically loaded by the companion application (`:app`) or platform framework.
3. **Isolated Snapshot Resolution**: Property queries pass through `nativeResolve()`, which operates entirely on private immutable snapshots. It does not alter Android property resolution for third-party applications.
4. **Diagnostic Boundary**: Returning `PifNativeStatus.State.READY` certifies first-party diagnostic engine readiness only. It does not certify attestation tampering, Play Integrity passing, or ROM hook presence.

```
Diagnostic Subsystem Topology
┌────────────────────────────────────────────────────────────────────────┐
│                     Java Framework Layer (:framework)                  │
│  android.security.kaorios.PifNative                                    │
│  ├── PifNative.initialize() ──▶ Explicit Opt-In Gate                   │
│  └── PifNative.resolve()    ──▶ JNI Dispatch to nativeResolve          │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │ JNI Binding (-Xcheck:jni compliant)
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│             Native Diagnostic Engine (libkaoripif_diagnostic.so)       │
│  ├── Snapshot Registry: std::shared_mutex + Snapshot Swapping          │
│  ├── Property Resolver: Native C++20 Property Lookup Engine            │
│  └── Telemetry Buffer: Read-only memory diagnostics                    │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │ Standard POSIX / Bionic APIs
                                   ▼
┌────────────────────────────────────────────────────────────────────────┐
│                   Android OS Platform Boundary                         │
│  ├── __system_property_read_callback (Read-Only AOSP API)              │
│  └── /system/lib64/libkaoripif_diagnostic.so (System Partition Only)   │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Dual-ABI Architecture and Partition Layout

While the Kaorios Toolbox application (`:app`) is strictly packaged for 64-bit (`arm64-v8a`) to minimize APK footprint, the standalone ROM diagnostic library supports dual-ABI deployment to ensure compatibility across hybrid and split-Zygote ROM architectures:

| Architecture | Deployment Destination | Execution Context | Target Zygote |
|---|---|---|---|
| **`arm64-v8a`** (Primary) | `/system/lib64/libkaoripif_diagnostic.so` | 64-bit Framework & SystemServer | `zygote64` / `zygote64_32` |
| **`armeabi-v7a`** (Secondary) | `/system/lib/libkaoripif_diagnostic.so` | 32-bit Framework Processes | `zygote32` / `zygote64_32` |

---

## 3. Concurrency Model and Thread Safety

To guarantee deterministic, lock-free performance under concurrent multi-threaded caller inspection:
- **Snapshot Swap Architecture**: The native resolver maintains state using double-buffered snapshot structures protected by a `std::shared_mutex`.
- **Concurrent Readers**: Multiple concurrent threads acquire `std::shared_lock`, allowing lock-free concurrent lookups without contention.
- **Atomic Re-Configuration**: Configuration reloads acquire an exclusive `std::unique_lock`, compile a fresh immutable snapshot off-thread, and atomically swap pointers, guaranteeing readers never observe partially initialized states.

---

## 4. Build System and Verification Toolchain

The native diagnostic module includes dual build configurations supporting both in-tree AOSP platform builds and out-of-tree standalone builds:
- **In-Tree AOSP Build**: Defined via `Android.bp` as a `cc_library_shared` target with strict C++20 compiler flags (`-std=c++20`, `-Wall`, `-Werror`, `-fexceptions`).
- **Out-of-Tree Standalone Build**: Defined via `CMakeLists.txt` supporting cross-compilation with Android NDK (r28+).

### Verification Suites and Test Automation
```bash
# 1. Host Native and JNI Bridge Test Harness (Under -Xcheck:jni)
bash tools/native-diagnostic-test/run.sh

# 2. C++20 Microbenchmarks (Latency, Throughput, Concurrency, Allocation)
bash tools/native-diagnostic-test/benchmark.sh

# 3. Deterministic ROM Packaging Verification Suite
python3 tools/package-native-diagnostic-test.py
```

*Note: Host JVM test harnesses validate JNI calling conventions, memory boundaries, and exception safety. They do not simulate Android kernel SELinux enforcement or real device boot routines.*

---

## 5. ROM Packaging and Transactional Rollback Protocol

Deployment into a target ROM filesystem is orchestrated via `tools/package-native-diagnostic.py`:

```bash
python3 tools/package-native-diagnostic.py \
    path/to/libkaoripif_diagnostic.so \
    --rom-root /path/to/extracted_rom \
    --manifest staging-manifest.json \
    --rollback-script rollback.sh
```

### 5.1 Strict Staging and Metadata Enforcement
- **Permission Invariant**: Deployed ELF binaries must strictly enforce file permission mode `0644` (`-rw-r--r--`).
- **Ownership Invariant**: Ownership must resolve strictly to `0:0` (`root:root`).
- **SELinux Security Context**: File context must enforce `u:object_r:system_file:s0`.
- **CI / Host Staging**: The `--staging-only` flag allows safe validation on standard non-root host filesystems without triggering permission failures.

### 5.2 Transactional Rollback Pipeline
In the event of an interruption, validation failure, or uninstallation request:
1. The generated `rollback.sh` restores original pre-existing library binaries and file attributes from backup snapshots.
2. Newly created library entries are deleted.
3. Because the diagnostic utility installs zero persistent property hooks or kernel drivers, rollback completely returns the filesystem to its pristine stock state.
