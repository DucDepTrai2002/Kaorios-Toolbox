# Disable `FLAG_SECURE` Guide (Clean Stock Android 13–17)

Allows screenshots and screen recording inside `FLAG_SECURE` windows when the user enables **Disable `FLAG_SECURE`** (`kaorios_secure_flag = 1` in `Settings.Global`) in Kaorios Toolbox.

> [!NOTE]
> Requires `classes.dex` imported into `framework.jar` and `SystemServer.startOtherServices` (`S1`) hooked from [`Patch_Guide_2.0.6.2.md`](Patch_Guide_2.0.6.2.md). Start from a **clean stock** `services.jar`.

---

## Option 1: Automated Patcher

```bash
python3 script/kaorios_patcher.py patch-services \
  --input stock/services.jar \
  --output out/services.jar \
  --enable-secure-flag

python3 script/kaorios_patcher.py verify \
  --services out/services.jar \
  --expect-secure-flag
```

---

## Option 2: Manual Smali Patching (`services.jar`)

### 1. Required Hook — `com/android/server/wm/WindowState.smali`

- **Target Method:** `.method public isSecureLocked()Z`
- **Placement:** Method entry (ensure `.locals >= 1`).
- **Injected Smali:**
  ```smali
  invoke-static {}, Landroid/security/kaorios/KaoriosHook;->isSecureFlag()Z
  move-result v0
  if-eqz v0, :kaorios_secflag_passthrough_0
  const/4 v0, 0x0
  return v0
  :kaorios_secflag_passthrough_0
  ```

### 2. Optional Secondary Check — `com/android/server/wm/WindowManagerService.smali`

On ROMs that also expose `.method isSecureLocked(Lcom/android/server/wm/WindowState;)Z` in `WindowManagerService`:
- **Placement:** Method entry (ensure `.locals >= 1`).
- **Injected Smali:** Same 6 lines at method entry before existing logic.

---

## How It Works & Verification (`KaoriosHook.java`)

- `KaoriosHook.isSecureFlag()` reads `Settings.Global` key `kaorios_secure_flag` (`1` = disable `FLAG_SECURE`, default `0`).
- Inside `system_server` (UID `< 10000`), it automatically marks sticky `kaorios_secure_flag_work = 1` once so the Kaorios Toolbox UI detects the live hook.
- Verify on device after booting the patched `services.jar`:
  ```sh
  adb shell settings get global kaorios_secure_flag_work   # Expect: 1
  adb shell settings put global kaorios_secure_flag 1      # Toggle via app or adb
  ```
