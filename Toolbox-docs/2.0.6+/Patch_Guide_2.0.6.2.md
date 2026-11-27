# Kaorios Toolbox Framework Patch Guide (v2.0.6.2 — Clean Stock ROM)

This guide documents how to patch a **clean, unmodified (stock)** Android 13–17 ROM (`framework.jar`, `services.jar`, and optionally `SettingsProvider.apk` + SELinux policy) to integrate **Kaorios Toolbox v2.0.6.2**.

> [!IMPORTANT]
> - Always start from **clean stock** ROM archives extracted from your device or OTA dump. Reject and never re-patch already modified JARs.
> - In release builds (`src/framework/proguard-rules.pro`), R8 obfuscates and repackages internal helper classes (including `KaoriosHooks`) into `com.kousei.framework.*`. **Smali hooks MUST target `Landroid/security/kaorios/KaoriosHook;` exclusively** (plus `Landroid/security/kaorios/settings/AdvancedPolicyService;` for `SettingsProvider.apk`).

---

## 1. Architecture & Required Artifacts

Build or download the release artifacts produced by `.github/workflows/build-toolbox.yml` (or `:framework:assembleRelease` / CMake under `src/`):

| Artifact | Purpose | Destination on ROM / Device |
|---|---|---|
| `KaoriosToolbox-release.apk` | Manager UI app (`com.kousei.kaorios`, `arm64-v8a`, boot helper classes stripped) | Install as user/privileged app or system app |
| `classes.dex` (from `KaoriosFramework-release.apk`) | Compiled R8 framework payload (`KaoriosHook`, `KaoriosFramework`, `AdvancedPolicyService`, `KaoriosPifInstaller`, `PifNative`) | Import into `framework.jar` as the next sequential `classesN.dex` |
| `lib/arm64-v8a/libkaoripif.so` (and `armeabi-v7a` on 32/64 split-Zygote ROMs) | Optional in-process Bionic `prop_area` PIF spoof engine for DroidGuard / Play Store | `/system_ext/lib64/libkaoripif.so` or `/system/lib64/libkaoripif.so` (`lib/` for 32-bit), `0644`, `0:0`, `u:object_r:system_lib_file:s0` |
| `lib/arm64-v8a/libkaoripif_diagnostic.so` (+ `armeabi-v7a`) | Optional **read-only** native diagnostic utility loaded only on explicit `PifNative.initialize()` call | `/system/lib64/libkaoripif_diagnostic.so` (`/system/lib/`), `0644`, `0:0`, `u:object_r:system_file:s0` |

### R8-Kept Boot-Boundary Classes (`src/framework/proguard-rules.pro`)

Every smali hook and cross-DEX call relies only on classes explicitly kept by R8:
- `android.security.kaorios.KaoriosHook` — Unified static smali hook facade for `framework.jar` and `services.jar`
- `android.security.kaorios.settings.AdvancedPolicyService` (+ `AdvancedPolicyClient`, `AdvancedPolicyRuntimeStatus`, `AdvancedPolicySnapshot`, `IAdvancedPolicyService`, `SettingDecisionParcel`, `ServiceManagerBridge`) — Binder service & `SettingsProvider` hook
- `com.kousei.framework.KaoriosFramework` (+ `$InstalledAppEntry`, `$InstalledAppsSnapshot`, `$HideConfig`) — Public app/framework API & settings constants
- `android.security.kaorios.KaoriosPifInstaller` — Process-gated native PIF loader (`libkaoripif.so`)
- `android.security.kaorios.PifNative` (+ `PifNativeStatus`) — Explicit opt-in read-only native diagnostic bridge (`libkaoripif_diagnostic.so`)

### Do NOT Hook Table (Obfuscated or Intentional No-Ops)

| Reference | Reason NOT to hook |
|---|---|
| `Landroid/security/kaorios/KaoriosHooks;` | Stripped/repackaged by R8 (`-repackageclasses 'com.kousei.framework'`) in release `classes.dex` |
| `KaoriosHook;->OnGetKeyEntry(...)` | Returns `null` unconditionally; replaced by SELF-chain persistence in `CertificateChainIfNeeded` |
| `KaoriosHook;->Remove(...)` | Empty no-op in `KaoriosHook.java` |
| `KaoriosHook;->generateKey(...)` | Returns `null` unconditionally |
| `KaoriosHook;->filterPhenotypeQueryResult(...)` | Returns `stockCursor` unchanged |

---

## 2. Automated Patching (Recommended)

Use the unified Python patcher in `script/kaorios_patcher.py` with Java 17+ and Android `smali`/`baksmali` 3.0.x (via `KAORIOS_SMALI_CLASSPATH`, `BAKSMALI_JAR`+`SMALI_JAR`, or `PATH`). See [`script/README.md`](../../script/README.md) for full CLI details.

```bash
# 1. Validate payload DEX contains every R8-kept class and method
python3 script/kaorios_patcher.py inspect-payload --payload dist/classes.dex

# 2. Import payload classes.dex and apply framework.jar hooks F1-F7
python3 script/kaorios_patcher.py patch-framework \
  --input stock/framework.jar \
  --payload dist/classes.dex \
  --output out/framework.jar

# 3. Apply services.jar hooks S1-S4 (add --enable-secure-flag / --enable-corepatch if desired)
python3 script/kaorios_patcher.py patch-services \
  --input stock/services.jar \
  --output out/services.jar \
  --enable-secure-flag

# 4. Optional: Patch SettingsProvider.apk + check Android 17 SELinux rules
python3 script/kaorios_patcher.py patch-settings-provider \
  --input stock/SettingsProvider.apk \
  --output out/SettingsProvider.apk

python3 script/kaorios_patcher.py check-sepolicy \
  --service-contexts src/deployment/android17-sepolicy/service_contexts.fragment \
  --policy src/deployment/android17-sepolicy/kaorios_advanced_policy.cil \
  --settings-domain system_app

# 5. Run full host verification across all patched archives
python3 script/kaorios_patcher.py verify \
  --framework out/framework.jar \
  --services out/services.jar \
  --settings-provider out/SettingsProvider.apk \
  --payload dist/classes.dex \
  --expect-secure-flag
```

---

## 3. Manual Smali Patching Reference (Clean Stock ROM)

### Register Safety Rules (Read Before Editing Any Smali File)

1. **`invoke-*` 4-bit limit:** Standard `invoke-static`, `invoke-virtual`, and `invoke-interface` instructions ONLY encode registers `v0` through `v15` (4-bit operand slots). Parameter register `pK` has effective index `locals_count + K`.
   - If `locals_count + K > 15`, you MUST copy arguments into low local registers (`v0..v4`) using `move/from16`, `move-object/from16`, or `move-wide/from16` before calling `invoke-*`.
2. **Bumping `.locals` shifts every `pK`:** Increasing `.locals N` (or `.registers M`) shifts every `pK` upward by `delta`. Always compute `locals_count + K` **after** updating `.locals`.
3. **Never split `invoke-*` and `move-result*`:** `move-result` / `move-result-object` must immediately follow its `invoke-*` with zero intervening instructions.
4. **Wide 64-bit types (`J` = `long`, `D` = `double`):** Occupy **two** consecutive registers (`vN, vN+1` or `pN, pN+1`). Both must be included in `invoke-*` register lists.

---

### Part A: Import Payload `classes.dex` into `framework.jar`

1. Unpack or list all `classes*.dex` entries in stock `framework.jar` (for example `classes.dex` .. `classes5.dex`).
2. Confirm stock `framework.jar` does NOT already define `android.security.kaorios.*` or `com.kousei.framework.*`, and has zero class collisions with `dist/classes.dex`.
3. Place `dist/classes.dex` at the next sequential name (e.g., `classes6.dex`). Do **not** append at arbitrary gaps; Android `art` boot classpaths scan `classes.dex`, `classes2.dex`, ..., contiguously.

---

### Part B: `framework.jar` Hooks (F1–F7)

Locate the DEX file inside `framework.jar` owning each stock class below and disassemble ONLY that DEX (`baksmali disassemble ...`).

#### F1 — App Context, PIF & GameProps Initialization (`android/app/Instrumentation.smali`)

- **Class:** `Landroid/app/Instrumentation;`
- **Target Methods (hook BOTH overloads):**
  1. `.method public newApplication(Ljava/lang/ClassLoader;Ljava/lang/String;Landroid/content/Context;)Landroid/app/Application;` (`Context` is `p3`)
  2. `.method public static newApplication(Ljava/lang/Class;Landroid/content/Context;)Landroid/app/Application;` (`Context` is `p1`)
- **Placement:** Immediately before every `return-object vRet` (preserving `vRet`!).
- **Injected Smali:**
  - In 3-arg non-static overload (`vCtx = p3`):
    ```smali
    # If effective index of p3 <= 15:
    invoke-static {p3}, Landroid/security/kaorios/KaoriosHook;->initContext(Landroid/content/Context;)V

    # If effective index of p3 > 15 (pick vTmp = v0 if vRet != v0 else v1, ensure .locals >= 2):
    move-object/from16 v0, p3
    invoke-static {v0}, Landroid/security/kaorios/KaoriosHook;->initContext(Landroid/content/Context;)V
    ```
  - In 2-arg static overload (`vCtx = p1`): pass `p1` (or move via `move-object/from16` if `effective(p1) > 15`).
- **Why both & why pre-return:** Calling `initContext` right after `app.attach(context)` ensures `context.getPackageName()`, `ContentResolver`, `SettingsHelper`, `KaoriosPifInstaller`, `GamePropsSpoofService`, and `PlayIntegritySpoofService` operate on an attached context while still skipping `android`, `system`, and `com.android.providers.settings`.

#### F2 — Early Bind-Application PIF/GameProps (`android/app/ActivityThread.smali`)

- **Class:** `Landroid/app/ActivityThread;`
- **Target Method:** `.method private handleBindApplication(Landroid/app/ActivityThread$AppBindData;)V` (`p1` is `AppBindData`)
- **Placement:** Method entry (after `.locals`/`.registers`/`.param`/`.annotation`).
- **Injected Smali:**
  ```smali
  # If effective(p1) <= 15:
  invoke-static {p1}, Landroid/security/kaorios/KaoriosHook;->initActivityThread(Ljava/lang/Object;)V

  # If effective(p1) > 15 (ensure .locals >= 1):
  move-object/from16 v0, p1
  invoke-static {v0}, Landroid/security/kaorios/KaoriosHook;->initActivityThread(Ljava/lang/Object;)V
  ```
- **Why `(Ljava/lang/Object;)V`:** `KaoriosHook.initActivityThread(Object)` reads `processName` and `appInfo.packageName` reflectively so Android 13–17 field visibility changes never break compilation or linkage.

#### F3 — Java `SystemProperties` Fallback Spoofing (`android/os/SystemProperties.smali`)

- **Class:** `Landroid/os/SystemProperties;`
- **Target Method(s):**
  - `.method public static get(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;` (`p0` = key)
  - Also hook `.method public static get(Ljava/lang/String;)Ljava/lang/String;` **only if** its body does not delegate to `SystemProperties;->get(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;`.
- **Placement:** Immediately before every `return-object vRet`.
- **Injected Smali:**
  ```smali
  # When effective(p0) <= 15 and effective(vRet) <= 15:
  invoke-static {p0, vRet}, Landroid/security/kaorios/KaoriosHook;->getSpoofedProperty(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
  move-result-object vRet
  return-object vRet
  ```
  If either register exceeds `v15`, ensure `.locals >= 3`, move `p0 -> v0` and `vRet -> v1` safely (`move-object/from16`), invoke `{v0, v1}`, `move-result-object v0`, and `return-object v0`.

#### F4 — Hardware Attestation Feature Hiding (`android/app/ApplicationPackageManager.smali`)

- **Class:** `Landroid/app/ApplicationPackageManager;`
- **Target Method:** `.method public hasSystemFeature(Ljava/lang/String;I)Z` (`p1` = name, `p2` = version)
- **Placement:** Method entry (ensure `.locals >= 2`).
- **Injected Smali:**
  ```smali
  # Lower p1 -> v0, p2 -> v1 with move*/from16 if effective(p2) > 15
  invoke-static {p1, p2}, Landroid/security/kaorios/KaoriosHook;->hasSystemFeature(Ljava/lang/String;I)Ljava/lang/Boolean;
  move-result-object v0
  if-eqz v0, :kaorios_hsf_passthrough_0
  invoke-virtual {v0}, Ljava/lang/Boolean;->booleanValue()Z
  move-result v0
  return v0
  :kaorios_hsf_passthrough_0
  ```
- **Behavior:** Hides `android.hardware.strongbox_keystore`, `android.hardware.keystore.app_attest_key`, and `android.software.device_id_attestation` only for active `TrickyStoreService` targets; returns `null` otherwise to run stock code.

#### F5 — Keystore Software KeyPair Generation (`GENERATE` Mode)

- **Class:** `Landroid/security/keystore2/AndroidKeyStoreKeyPairGeneratorSpi;`
- **Target Method:** `.method public generateKeyPair()Ljava/security/KeyPair;` (`p0` = SPI instance)
- **Placement:** Method entry (ensure `.locals >= 1`).
- **Injected Smali:**
  ```smali
  # If effective(p0) > 15: move-object/from16 v0, p0 and pass v0
  invoke-static {p0}, Landroid/security/kaorios/KaoriosHook;->initGenerateSoftwareKeyPair(Ljava/lang/Object;)Ljava/security/KeyPair;
  move-result-object v0
  if-eqz v0, :kaorios_gen_passthrough_0
  return-object v0
  :kaorios_gen_passthrough_0
  ```

#### F6 — Keystore Certificate Chain Rewrite + SELF Persistence (`LEAF_HACK` Mode)

- **Class:** `Landroid/security/keystore2/AndroidKeyStoreSpi;`
- **Target Method:** `.method public engineGetCertificateChain(Ljava/lang/String;)[Ljava/security/cert/Certificate;` (`p0` = SPI, `p1` = alias)
- **Placement:** Immediately before every `return-object vChain`.
- **Injected Smali:**
  ```smali
  # Always use the 3-arg SELF-persistence overload (lower p0,p1,vChain -> v0,v1,v2 if any > v15):
  invoke-static {p0, p1, vChain}, Landroid/security/kaorios/KaoriosHook;->CertificateChainIfNeeded(Ljava/lang/Object;Ljava/lang/String;[Ljava/security/cert/Certificate;)[Ljava/security/cert/Certificate;
  move-result-object vChain
  return-object vChain
  ```

#### F7 — Hide Developer Options, ADB & Accessibility Settings (`Settings$NameValueCache`)

- **Class:** `Landroid/provider/Settings$NameValueCache;`
- **Target Method:** `.method public getStringForUser(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;` (`p1` = `ContentResolver`, `p2` = `String` key, `p3` = `int` userId)
- **Placement:** Method entry (ensure `.locals >= 3`).
- **Injected Smali:**
  ```smali
  # Lower p1, p2, p3 -> v0, v1, v2 with move*/from16 if effective(p3) > 15
  invoke-static {p1, p2, p3}, Landroid/security/kaorios/KaoriosHook;->shouldHideDevStatusFromNameValueCache(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;
  move-result-object v0
  if-eqz v0, :kaorios_nvc_passthrough_0
  return-object v0
  :kaorios_nvc_passthrough_0
  ```
- **Behavior:** Checks `HideDeveloperStatusUtils.isDeveloperSetting(name)` first (only 8 keys: `adb_enabled`, `development_settings_enabled`, `adb_wifi_enabled`, `package_verifier_user_consent`, `verify_apps_over_usb`, `accessibility_enabled`, `enabled_accessibility_services`, `accessibility_display_inversion_enabled`), skips `Process.myUid() < 10000`, uses a `ThreadLocal` recursion guard, and sets sticky `kaorios_hide_dev_work=1`.

---

### Part C: `services.jar` Core Hooks (S1–S4)

#### S1 — SystemServer Bootstrap (`com/android/server/SystemServer.smali`)

- **Class:** `Lcom/android/server/SystemServer;`
- **Target Method:** `.method private startOtherServices(Lcom/android/server/utils/TimingsTraceAndSlog;)V` (or `startOtherServices()V` on older trees)
- **Placement:** Method entry.
- **Injected Smali:**
  ```smali
  invoke-static {}, Landroid/security/kaorios/KaoriosHook;->initSystemServer()V
  ```
- **Behavior:** Starts background `"KaoriosSystemInit"` thread off the boot thread: primes `kaorios_time` and `kaorios_secure_flag_work`, reconciles dual-homed Global/Secure keys, starts `SettingsHelper` auto force-stop observer, and registers the `kaorios_advanced_policy` Binder service via `AdvancedPolicyService.initSystemServer(cr)`.

#### S2 — Hide App List, Custom ROM Hide & HMA Policy (`ComputerEngine.smali` or `AppsFilterBase.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;` (or `Lcom/android/server/pm/AppsFilterBase;` if your ROM delegates filtering there)
- **Target Methods (hook all concrete overloads present):**
  - `shouldFilterApplicationIncludingUninstalled(Lcom/android/server/pm/pkg/PackageStateInternal;II)Z` (`p1` = target `PackageStateInternal`, `p2` = `callingUid`, `p3` = `userId`)
  - `shouldFilterApplication(Lcom/android/server/pm/pkg/PackageStateInternal;II)Z` or `(Lcom/android/server/pm/pkg/PackageStateInternal;ILandroid/content/ComponentName;II)Z`
  - Or in `AppsFilterBase`: `shouldFilterApplication(Lcom/android/server/pm/snapshot/PackageDataSnapshot;ILjava/lang/Object;Lcom/android/server/pm/pkg/PackageStateInternal;I)Z` (`p2` = `callingUid`, `p4` = target `PackageStateInternal`, `p5` = `userId`)
- **Placement:** Method entry (ensure `.locals >= 3`, lower any param with effective index `> 15`).
- **Injected Smali (assuming `targetPs`, `callingUid`, `userId` all `<= v15`; otherwise move into `v0..v2`):**
  ```smali
  if-eqz p1, :kaorios_hideapp_passthrough_0
  invoke-interface {p1}, Lcom/android/server/pm/pkg/PackageStateInternal;->getPackageName()Ljava/lang/String;
  move-result-object v1
  invoke-static {p2, v1, p3}, Landroid/security/kaorios/KaoriosHook;->shouldHideAppListForCaller(ILjava/lang/String;I)Z
  move-result v0
  if-eqz v0, :kaorios_hideapp_passthrough_0
  const/4 v0, 0x1
  return v0
  :kaorios_hideapp_passthrough_0
  ```
- **Behavior:** Reads atomic in-memory `AdvancedPolicySnapshot` (zero Settings I/O on the PackageManager hot path), evaluating `custom_rom_hide`, legacy `kaorios_hide_devlist` (`hideapp=true`), and `kaorios_hma_config` while preserving manager and WebView provider visibility.

#### S3 — Installation Source Spoofing (`ComputerEngine.smali` or `IPackageManagerBase.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;` (fallback `Lcom/android/server/pm/IPackageManagerBase;`)
- **Target Method:** `getInstallerPackageName(Ljava/lang/String;I)Ljava/lang/String;` (or `getInstallerPackageName(Ljava/lang/String;)Ljava/lang/String;`)
- **Placement:** Before **every** `return-object vRet` (do NOT skip `null` returns — `INSTALL_SOURCE_USER` can spoof a `null` sideloaded installer to `"com.android.vending"`).
- **Injected Smali (ensure `.locals >= 5`; move `targetPkg -> v3`, `vRet -> v4` safely first):**
  ```smali
  # Ensure v3 holds p1 (targetPackageName) and v4 holds vRet (realValue)
  move-object/from16 v3, p1
  move-object/from16 v4, vRet
  const/4 v0, 0x0
  invoke-static {}, Landroid/os/Binder;->getCallingUid()I
  move-result v1
  const/4 v2, -0x1
  invoke-static {v0, v1, v2, v3, v4}, Landroid/security/kaorios/KaoriosHook;->filterInstallerPackageName(Landroid/content/ContentResolver;IILjava/lang/String;Ljava/lang/String;)Ljava/lang/String;
  move-result-object v0
  return-object v0
  ```
  *(Passing `userId = -1` tells `KaoriosHook.filterInstallerPackageName` to derive `HmaPolicyEngine.userIdOf(callingUid)` consistently across Android 13–17.)*

#### S4 — FakeGApps / microG Signature Spoofing (`ComputerEngine.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;`
- **Target Method:** `.method public generatePackageInfo(Lcom/android/server/pm/pkg/PackageStateInternal;JI)Landroid/content/pm/PackageInfo;` (`p1` = state, `p2, p3` = 64-bit `long flags`, `p4` = `int userId`)
- **Placement:** Before every `return-object vPi`.
- **Injected Smali:**
  ```smali
  # Fast path when effective(vPi) <= 15 and effective(p3) <= 15:
  invoke-static {vPi, p2, p3}, Landroid/security/kaorios/KaoriosHook;->spoofFakeGAppsPackageInfo(Landroid/content/pm/PackageInfo;J)Landroid/content/pm/PackageInfo;
  move-result-object vPi
  return-object vPi

  # If effective(p3) > 15 (ensure .locals >= 3):
  move-object/from16 v0, vPi
  move-wide/from16 v1, p2
  invoke-static {v0, v1, v2}, Landroid/security/kaorios/KaoriosHook;->spoofFakeGAppsPackageInfo(Landroid/content/pm/PackageInfo;J)Landroid/content/pm/PackageInfo;
  move-result-object v0
  return-object v0
  ```
  *(On legacy 32-bit `I` flags signatures, copy flags into `v1` and convert via `int-to-long v1, v1` before passing `{v0, v1, v2}`.)*

### Part D: Optional `services.jar` / `framework.jar` Guides
- **Disable `FLAG_SECURE` (S5):** See [`Disable_Secure_Flag.md`](Disable_Secure_Flag.md) ([Tiếng Việt](Disable_Secure_Flag_VI.md))
- **CorePatch Signature & Downgrade Bypass (S6):** See [`CorePatch.md`](CorePatch.md) ([Tiếng Việt](CorePatch_VI.md))

---

## 4. Optional: `SettingsProvider.apk` + Android 17 SELinux Policy (Per-App Setting Interception)

Enable this component only if you use HMA per-app `settingsTemplates` / `settingsPresets` or the in-app **Advanced Features** toggle (`kaorios_advanced_features`).

### 4.1 Patch `SettingsProvider.apk`

- **Class:** `Lcom/android/providers/settings/SettingsProvider;`
- **Target Method:** `.method public call(Ljava/lang/String;Ljava/lang/String;Landroid/os/Bundle;)Landroid/os/Bundle;` (`p1` = method e.g. `"GET_global"`, `p2` = setting name)
- **Placement:** Method entry (ensure `.locals >= 2`):
  ```smali
  # Lower p1 -> v0, p2 -> v1 with move-object/from16 if effective(p2) > 15
  invoke-static {p1, p2}, Landroid/security/kaorios/settings/AdvancedPolicyService;->filterSettingsCall(Ljava/lang/String;Ljava/lang/String;)Landroid/os/Bundle;
  move-result-object v0
  if-eqz v0, :kaorios_adv_settings_passthrough_0
  return-object v0
  :kaorios_adv_settings_passthrough_0
  ```
- Keep `classes*.dex` uncompressed (`ZIP_STORED`), 4-byte zipalign, and re-sign with your ROM's platform key if required by shared `android.uid.system`.

### 4.2 Deploy Android 17 SELinux Rules (`src/deployment/android17-sepolicy/`)

First measure the live SELinux domain of `com.android.providers.settings` on your target ROM:
```sh
adb shell ps -AZ | grep com.android.providers.settings
```
Default AOSP maps it to `system_app`; some OEM/custom ROMs use `settings_provider` or `platform_app`. Adapt the domain name if yours differs.

1. **`service_contexts`** (`plat_service_contexts` or overlay fragment):
   ```
   kaorios_advanced_policy u:object_r:kaorios_advanced_policy_service:s0
   ```
2. **TE policy (`src/deployment/android17-sepolicy/kaorios_advanced_policy.te`):**
   ```te
   type kaorios_advanced_policy_service, service_manager_type, system_server_service;

   allow system_server kaorios_advanced_policy_service:service_manager { add find };

   # Replace system_app if ps -AZ showed another domain for SettingsProvider
   allow system_app kaorios_advanced_policy_service:service_manager find;
   binder_call(system_app, system_server)

   neverallow untrusted_app_all kaorios_advanced_policy_service:service_manager { add find };
   ```
   Or compiled **CIL** equivalent (`src/deployment/android17-sepolicy/kaorios_advanced_policy.cil` for `plat_sepolicy.cil` / prebuilt CIL injection):
   ```cil
   (type kaorios_advanced_policy_service)
   (roletype object_r kaorios_advanced_policy_service)
   (typeattributeset service_manager_type (kaorios_advanced_policy_service))
   (typeattributeset system_server_service (kaorios_advanced_policy_service))
   (allow system_server kaorios_advanced_policy_service (service_manager (add find)))
   (allow system_app kaorios_advanced_policy_service (service_manager (find)))
   (allow system_app system_server (binder (call transfer)))
   (allow system_server system_app (binder (call transfer)))
   ```
3. Validate policy syntax and security boundaries on host:
   ```bash
   python3 script/kaorios_patcher.py check-sepolicy \
     --service-contexts src/deployment/android17-sepolicy/service_contexts.fragment \
     --policy src/deployment/android17-sepolicy/kaorios_advanced_policy.te \
     --settings-domain system_app
   ```

---

## 5. Optional: Native PIF & Diagnostic Libraries

- **`libkaoripif.so`** (`arm64-v8a` -> `/system_ext/lib64/` or `/system/lib64/`, `armeabi-v7a` -> `/system_ext/lib/` or `/system/lib/`):
  - `KaoriosPifInstaller` strictly gates native execution to `com.google.android.gms` (`com.google.android.gms.unstable`) and `com.android.vending` (`com.android.vending`), UID `>= 10000`, `java.lang.BootClassLoader`.
  - Emergency kill switch: `setprop persist.sys.projectryu.pif_native 0` falls back to Java-level `KaoriosHook.getSpoofedProperty`.
- **`libkaoripif_diagnostic.so`** (`arm64-v8a` -> `/system/lib64/`, `armeabi-v7a` -> `/system/lib/`):
  - Permissions: `0644`, owner `0:0` (`root:root`), context `u:object_r:system_file:s0`.
  - Strictly read-only opt-in via `PifNative.initialize()`; never installs property hooks or certifies attestation pass.

---

## 6. Deployment & Clearing Stale ART/Dexopt Caches

Whenever `framework.jar` or `services.jar` is updated on device (recovery / overlay / Magisk module / `adb remount`):
1. Preserve ownership `0:0`, mode `0644`, and `u:object_r:system_file:s0`.
2. **Clear stale ART/odex caches** or Zygote/system_server will execute old pre-compiled OAT code or crash on boot:
   - `/system/framework/oat/`
   - `/system/framework/arm*/boot-framework*`
   - `/system/framework/oat/*/services.*`
   - `/data/dalvik-cache/*`
3. Reboot cleanly and capture `logcat` if diagnosing first boot.

---

## 7. Host vs On-Device Verification Boundary

**What host verification (`kaorios_patcher.py verify`) proves:**
- Every R8-kept class and method exists in the imported payload `classesN.dex`, with zero stock collisions.
- Every stock target method calls the exact kept `Landroid/security/kaorios/KaoriosHook;` (or `AdvancedPolicyService`) signature without any forbidden `KaoriosHooks` or no-op stub calls.
- All injected smali compiles cleanly through `smali` without register width or adjacency faults.

**What requires verification on a live Android device:**
```sh
# 1. Boot init primed by S1 (SystemServer.startOtherServices)
adb shell settings get global kaorios_time
adb shell settings get global kaorios_secure_flag_work

# 2. Binder service + SELinux availability (if SettingsProvider + sepolicy deployed)
adb shell service check kaorios_advanced_policy

# 3. Verify SettingsProvider probe response
adb shell settings get global kaorios_advanced_probe_0123456789abcdef0123456789abcdef
# Expect: kaorios-advanced-v1:global:0123456789abcdef0123456789abcdef

# 4. Trigger developer-settings probe from an app UID >= 10000 and check work flag (F7)
adb shell settings get global kaorios_hide_dev_work

# 5. Optional verbose framework logs
adb shell settings put global kaorios_debug 1
adb logcat -s KaoriosHooks TrickyStoreService TrickyStoreSettings PIF GameProps KaoriosPifInstaller
```

> [!NOTE]
> Returning `kaorios-advanced-v1:...` or `PifNativeStatus.State.READY` verifies its own subsystem only. End-to-end Play Integrity verdict, keybox validity, and app-visibility behavior can only be established on target physical hardware.
