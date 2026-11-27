# Helper integration contract

Status: preparation only, 2026-11-10. No helper transport or runtime detection is implemented by this document.

## Existing authority

Android Settings.Global is canonical. The app writes through SystemManager.putGlobalString; values are verified and the framework epoch is updated. Secure settings mirroring is compatibility behavior, not an independent source of truth. A helper must not introduce bidirectional repair loops.

## Profile ownership

- `kaorios_keybox_hw_xml`: hardware/OEM profile.
- `kaorios_keybox_rkp_xml`: remote-provisioned profile.
- `kaorios_keybox_active_profile`: `hw` or `rkp`.
- `kaorios_keybox_xml`: active runtime value, not storage for both profiles.

Selecting or downloading an RKP entry must write the RKP slot, regardless of the previously selected tab. Switching profiles must never copy the outgoing active XML into an empty incoming slot. API synchronization caches separate `Keybox-hw.xml` and `Keybox-rkp.xml` files in app-private storage and selects a matching entry per profile. Never expose these files in diagnostics or release artifacts.

## PIF contract

`kaorios_pif_json` stores PIF configuration. The app normalizes valid SECURITY_PATCH and *.security_patch values to yyyyMMdd before applying. Invalid dates must not silently become a different date. Unknown configuration fields must be preserved.

## Proposed helper API v1 (not implemented)

Use an authenticated local IPC endpoint; do not assume a network listener or public Binder service exists. Transport selection, caller authentication and deployment remain implementation decisions.

### getCapabilities

Request: apiVersion=1.
Response: apiVersion, helperVersion, supportedOperations, supportedAbi. Unsupported versions return UNSUPPORTED_VERSION without applying changes.

### getStatus

Response: availability (READY, DISABLED, UNAVAILABLE, ERROR), moduleLoaded, processHooked, appliedGeneration, errorCode. Distinguish installed files, loaded module and confirmed per-process hook execution. Advanced Policy Binder availability is not proof of services.jar patch installation.

### applyConfiguration

Request: apiVersion, requestId, expectedGeneration, desiredGeneration, configuration reference.
Response: requestId, appliedGeneration, success, per-field write/verification outcomes, errorCode. Reject stale generations. Repeated requestId must be idempotent. Do not claim atomic rollback for multiple Settings writes. Retain retry state after any required write fails.

### diagnostics

Return allowlisted booleans, versions, capability names and stable error codes only. Never return XML, keys, device identifiers, raw attestation, credentials or full configuration payloads. Status refresh must state whether it uses cached initialization or performs a fresh probe.

## Acceptance gates

1. Missing helper leaves the app usable.
2. Wrong caller and stale generation are rejected with distinct errors.
3. HW/RKP profile round-trip preserves both independent slots.
4. Partial apply remains retryable and is not reported as full success.
5. Process restart and disconnect invalidate stale readiness evidence.
6. Diagnostic output contains no confidential material.
