# Hướng Dẫn Patch Framework Kaorios Toolbox (v2.0.6.2 — ROM Stock Sạch)

Tài liệu này hướng dẫn patch từ đầu trên **ROM Android 13–17 nguyên bản (stock sạch, chưa từng patch)** bao gồm `framework.jar`, `services.jar`, và tuỳ chọn `SettingsProvider.apk` + chính sách SELinux cho **Kaorios Toolbox v2.0.6.2**.

> [!IMPORTANT]
> - Luôn bắt đầu từ file **`framework.jar` / `services.jar` / `SettingsProvider.apk` stock sạch**. Không patch đè lên file đã từng chèn hook hoặc DEX cũ.
> - Trong bản phát hành R8 (`src/framework/proguard-rules.pro`), các class nội bộ (bao gồm **`KaoriosHooks`**!) bị làm rối tên và gom về `com.kousei.framework.*`. **Mọi hook smali BẮT BUỘC gọi qua `Landroid/security/kaorios/KaoriosHook;`** (và `Landroid/security/kaorios/settings/AdvancedPolicyService;` cho `SettingsProvider.apk`).

---

## 1. Kiến Trúc & Thành Phần Bắt Buộc

Lấy bộ file phát hành từ GitHub Actions (`.github/workflows/build-toolbox.yml`) hoặc tự build từ thư mục `src/`:

| Thành phần | Vai trò | Vị trí trên ROM / Thiết bị |
|---|---|---|
| `KaoriosToolbox-release.apk` | Ứng dụng quản lý (`com.kousei.kaorios`, `arm64-v8a`, đã lọc class framework nội bộ) | Cài như app người dùng hoặc system app |
| `classes.dex` (tách từ `KaoriosFramework-release.apk`) | DEX framework đã được R8 tối ưu & giữ lại API chuẩn (`KaoriosHook`, `KaoriosFramework`, `AdvancedPolicyService`, `KaoriosPifInstaller`, `PifNative`) | Nhập vào `framework.jar` ở slot `classesN.dex` kế tiếp |
| `lib/arm64-v8a/libkaoripif.so` (và `armeabi-v7a` nếu ROM 32/64) | Tuỳ chọn: spoof Bionic `prop_area` native bên trong process DroidGuard / Play Store | `/system_ext/lib64/libkaoripif.so` hoặc `/system/lib64/libkaoripif.so` (`lib/` cho 32-bit), `0644`, `0:0`, `u:object_r:system_lib_file:s0` |
| `lib/arm64-v8a/libkaoripif_diagnostic.so` (+ `armeabi-v7a`) | Tuỳ chọn: thư viện **chỉ-đọc** chẩn đoán native, chỉ nạp khi gọi `PifNative.initialize()` | `/system/lib64/libkaoripif_diagnostic.so` (`/system/lib/`), `0644`, `0:0`, `u:object_r:system_file:s0` |

### Các Class Được R8 Giữ Nguyên Danh Tính (`src/framework/proguard-rules.pro`)

- `android.security.kaorios.KaoriosHook` — Cổng hook smali duy nhất cho `framework.jar` và `services.jar`
- `android.security.kaorios.settings.AdvancedPolicyService` (+ `AdvancedPolicyClient`, `AdvancedPolicyRuntimeStatus`, `AdvancedPolicySnapshot`, `IAdvancedPolicyService`, `SettingDecisionParcel`, `ServiceManagerBridge`) — Binder service & hook `SettingsProvider`
- `com.kousei.framework.KaoriosFramework` (+ `$InstalledAppEntry`, `$InstalledAppsSnapshot`, `$HideConfig`) — API giao tiếp giữa app và framework
- `android.security.kaorios.KaoriosPifInstaller` — Trình nạp `libkaoripif.so` có khoá tiến trình nghiêm ngặt
- `android.security.kaorios.PifNative` (+ `PifNativeStatus`) — API chẩn đoán native chỉ-đọc

### Bảng CẤM Hook (Bị R8 đổi tên hoặc là hàm rỗng No-Op)

| Ký hiệu | Lý do KHÔNG được hook |
|---|---|
| `Landroid/security/kaorios/KaoriosHooks;` | Bị R8 đổi tên/gom gói sang `com.kousei.framework.*` trong `classes.dex` |
| `KaoriosHook;->OnGetKeyEntry(...)` | Luôn trả `null`; việc giữ chuỗi SELF đồng bộ nằm trong `CertificateChainIfNeeded` 3 tham số |
| `KaoriosHook;->Remove(...)` | Hàm rỗng (no-op) |
| `KaoriosHook;->generateKey(...)` | Luôn trả `null` |
| `KaoriosHook;->filterPhenotypeQueryResult(...)` | Luôn trả lại `stockCursor` nguyên gốc |

---

## 2. Patch Tự Động Bằng Tool Thống Nhất (Khuyên Dùng)

Chạy công cụ Python thống nhất tại `script/kaorios_patcher.py` (cần Python 3.10+, Java 17+ và `smali`/`baksmali` 3.0.x qua `KAORIOS_SMALI_CLASSPATH`, `BAKSMALI_JAR`+`SMALI_JAR` hoặc `PATH`). Chi tiết xem [`script/README.md`](../../script/README.md).

```bash
# 1. Kiểm tra file payload classes.dex có đủ toàn bộ class/method R8 keep
python3 script/kaorios_patcher.py inspect-payload --payload dist/classes.dex

# 2. Nhập payload classes.dex và patch framework.jar (F1-F7)
python3 script/kaorios_patcher.py patch-framework \
  --input stock/framework.jar \
  --payload dist/classes.dex \
  --output out/framework.jar

# 3. Patch services.jar (S1-S4, thêm --enable-secure-flag / --enable-corepatch nếu cần)
python3 script/kaorios_patcher.py patch-services \
  --input stock/services.jar \
  --output out/services.jar \
  --enable-secure-flag

# 4. Tuỳ chọn: Patch SettingsProvider.apk + kiểm tra SELinux Android 17
python3 script/kaorios_patcher.py patch-settings-provider \
  --input stock/SettingsProvider.apk \
  --output out/SettingsProvider.apk

python3 script/kaorios_patcher.py check-sepolicy \
  --service-contexts src/deployment/android17-sepolicy/service_contexts.fragment \
  --policy src/deployment/android17-sepolicy/kaorios_advanced_policy.cil \
  --settings-domain system_app

# 5. Xác minh chéo toàn bộ file đã patch trước khi đóng gói lên máy
python3 script/kaorios_patcher.py verify \
  --framework out/framework.jar \
  --services out/services.jar \
  --settings-provider out/SettingsProvider.apk \
  --payload dist/classes.dex \
  --expect-secure-flag
```

---

## 3. Hướng Dẫn Patch Smali Thủ Công (ROM Stock Sạch)

### Quy Tắc An Toàn Thanh Ghi Dalvik (Bắt Buộc Đọc Trước Khi Sửa)

1. **Giới hạn 4-bit của lệnh `invoke-*`:** `invoke-static`, `invoke-virtual`, `invoke-interface` chỉ nhận tối đa từ `v0` đến `v15`. Tham số `pK` có chỉ số thanh ghi thực = `so_locals + K`.
   - Nếu `so_locals + K > 15`, BẮT BUỘC chép xuống các thanh ghi thấp (`v0..v4`) bằng `move/from16`, `move-object/from16` hoặc `move-wide/from16` trước khi `invoke-*`.
2. **Tăng `.locals` làm dịch chuyển `pK`:** Mỗi lần tăng `.locals N` (hoặc `.registers M`), mọi `pK` đều tăng chỉ số thực lên tương ứng. Phải tính lại `so_locals + K` **sau khi** đổi `.locals`.
3. **Không chèn code giữa `invoke-*` và `move-result*`:** Hai lệnh này phải nằm kề nhau tuyệt đối.
4. **Kiểu rộng 64-bit (`J` = `long`, `D` = `double`):** Chiếm **2 thanh ghi liên tiếp** (`vN, vN+1` hoặc `pN, pN+1`) và phải truyền đủ cả cặp vào `invoke-*`.

---

### Phần A: Nhập Payload `classes.dex` vào `framework.jar`

1. Giải nén hoặc liệt kê tất cả `classes*.dex` đang có trong `framework.jar` stock (ví dụ `classes.dex` .. `classes5.dex`).
2. Đảm bảo `framework.jar` stock chưa chứa bất kỳ class `android.security.kaorios.*` hoặc `com.kousei.framework.*` nào và không trùng tên class với `dist/classes.dex`.
3. Đặt `dist/classes.dex` thành `classesN.dex` kế tiếp (ví dụ `classes6.dex`), không được nhảy cóc số thứ tự.

---

### Phần B: Các Hook Trong `framework.jar` (F1–F7)

Chỉ disassemble đúng các file `classesK.dex` chứa từng class đích dưới đây bằng `baksmali disassemble`.

#### F1 — Khởi tạo Context Ứng Dụng, PIF & GameProps (`android/app/Instrumentation.smali`)

- **Class:** `Landroid/app/Instrumentation;`
- **Hàm đích (cần hook CẢ HAI overload):**
  1. `.method public newApplication(Ljava/lang/ClassLoader;Ljava/lang/String;Landroid/content/Context;)Landroid/app/Application;` (`Context` là `p3`)
  2. `.method public static newApplication(Ljava/lang/Class;Landroid/content/Context;)Landroid/app/Application;` (`Context` là `p1`)
- **Vị trí:** Ngay trước mọi lệnh `return-object vRet` (tuyệt đối không ghi đè `vRet`).
- **Smali chèn vào:**
  ```smali
  # Overload 3 tham số (p3 = Context). Nếu hiệu số của p3 <= 15:
  invoke-static {p3}, Landroid/security/kaorios/KaoriosHook;->initContext(Landroid/content/Context;)V

  # Nếu hiệu số của p3 > 15 (chọn vTmp = v0 nếu vRet != v0, ngược lại v1; .locals >= 2):
  move-object/from16 v0, p3
  invoke-static {v0}, Landroid/security/kaorios/KaoriosHook;->initContext(Landroid/content/Context;)V
  ```
  Với overload static 2 tham số, dùng `p1` (hoặc `move-object/from16` nếu `so_locals + 1 > 15`).

#### F2 — Khởi tạo PIF/GameProps Sớm Lúc `handleBindApplication` (`android/app/ActivityThread.smali`)

- **Class:** `Landroid/app/ActivityThread;`
- **Hàm đích:** `.method private handleBindApplication(Landroid/app/ActivityThread$AppBindData;)V` (`p1` là `AppBindData`)
- **Vị trí:** Ngay đầu hàm (sau `.locals`/`.registers`/`.param`/`.annotation`).
- **Smali chèn vào:**
  ```smali
  # Nếu so_locals + 1 <= 15:
  invoke-static {p1}, Landroid/security/kaorios/KaoriosHook;->initActivityThread(Ljava/lang/Object;)V

  # Nếu so_locals + 1 > 15 (.locals >= 1):
  move-object/from16 v0, p1
  invoke-static {v0}, Landroid/security/kaorios/KaoriosHook;->initActivityThread(Ljava/lang/Object;)V
  ```

#### F3 — Spoof `SystemProperties` Tầng Java (`android/os/SystemProperties.smali`)

- **Class:** `Landroid/os/SystemProperties;`
- **Hàm đích:**
  - `.method public static get(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;` (`p0` = tên prop)
  - Hook thêm `.method public static get(Ljava/lang/String;)Ljava/lang/String;` **chỉ khi** thân hàm đó không gọi gián tiếp sang `SystemProperties;->get(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;`.
- **Vị trí:** Ngay trước mọi lệnh `return-object vRet`.
- **Smali chèn vào:**
  ```smali
  # Nếu p0 và vRet đều <= v15:
  invoke-static {p0, vRet}, Landroid/security/kaorios/KaoriosHook;->getSpoofedProperty(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
  move-result-object vRet
  return-object vRet
  ```
  Nếu thanh ghi nào vượt quá `v15`, giữ `.locals >= 3`, chép `p0 -> v0` và `vRet -> v1` bằng `move-object/from16`, gọi `invoke-static {v0, v1}`, `move-result-object v0`, rồi `return-object v0`.

#### F4 — Ẩn Hardware Attestation Features (`android/app/ApplicationPackageManager.smali`)

- **Class:** `Landroid/app/ApplicationPackageManager;`
- **Hàm đích:** `.method public hasSystemFeature(Ljava/lang/String;I)Z` (`p1` = feature name, `p2` = version)
- **Vị trí:** Đầu hàm (đảm bảo `.locals >= 2`).
- **Smali chèn vào:**
  ```smali
  # Chuyển p1->v0, p2->v1 bằng move*/from16 nếu so_locals + 2 > 15
  invoke-static {p1, p2}, Landroid/security/kaorios/KaoriosHook;->hasSystemFeature(Ljava/lang/String;I)Ljava/lang/Boolean;
  move-result-object v0
  if-eqz v0, :kaorios_hsf_passthrough_0
  invoke-virtual {v0}, Ljava/lang/Boolean;->booleanValue()Z
  move-result v0
  return v0
  :kaorios_hsf_passthrough_0
  ```

#### F5 — Sinh KeyPair Phần Mềm Cho Chế Độ `GENERATE` (`AndroidKeyStoreKeyPairGeneratorSpi.smali`)

- **Class:** `Landroid/security/keystore2/AndroidKeyStoreKeyPairGeneratorSpi;`
- **Hàm đích:** `.method public generateKeyPair()Ljava/security/KeyPair;` (`p0` = SPI instance)
- **Vị trí:** Đầu hàm (đảm bảo `.locals >= 1`).
- **Smali chèn vào:**
  ```smali
  # Nếu so_locals > 15: move-object/from16 v0, p0 và truyền v0
  invoke-static {p0}, Landroid/security/kaorios/KaoriosHook;->initGenerateSoftwareKeyPair(Ljava/lang/Object;)Ljava/security/KeyPair;
  move-result-object v0
  if-eqz v0, :kaorios_gen_passthrough_0
  return-object v0
  :kaorios_gen_passthrough_0
  ```

#### F6 — Viết Lại Chuỗi Chứng Chỉ + Lưu SELF Persistence (`AndroidKeyStoreSpi.smali`)

- **Class:** `Landroid/security/keystore2/AndroidKeyStoreSpi;`
- **Hàm đích:** `.method public engineGetCertificateChain(Ljava/lang/String;)[Ljava/security/cert/Certificate;` (`p0` = SPI, `p1` = alias)
- **Vị trí:** Ngay trước mọi `return-object vChain`.
- **Smali chèn vào:**
  ```smali
  # Luôn dùng overload 3 tham số (hạ p0, p1, vChain về v0, v1, v2 nếu có thanh ghi > v15):
  invoke-static {p0, p1, vChain}, Landroid/security/kaorios/KaoriosHook;->CertificateChainIfNeeded(Ljava/lang/Object;Ljava/lang/String;[Ljava/security/cert/Certificate;)[Ljava/security/cert/Certificate;
  move-result-object vChain
  return-object vChain
  ```

#### F7 — Ẩn Developer Options, ADB & Accessibility (`Settings$NameValueCache.smali`)

- **Class:** `Landroid/provider/Settings$NameValueCache;`
- **Hàm đích:** `.method public getStringForUser(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;` (`p1` = `ContentResolver`, `p2` = tên key, `p3` = `userId`)
- **Vị trí:** Đầu hàm (đảm bảo `.locals >= 3`).
- **Smali chèn vào:**
  ```smali
  # Chuyển p1, p2, p3 -> v0, v1, v2 bằng move*/from16 nếu so_locals + 3 > 15
  invoke-static {p1, p2, p3}, Landroid/security/kaorios/KaoriosHook;->shouldHideDevStatusFromNameValueCache(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;
  move-result-object v0
  if-eqz v0, :kaorios_nvc_passthrough_0
  return-object v0
  :kaorios_nvc_passthrough_0
  ```

---

### Phần C: Các Hook Cốt Lõi Trong `services.jar` (S1–S4)

#### S1 — Khởi Động Trong `system_server` (`com/android/server/SystemServer.smali`)

- **Class:** `Lcom/android/server/SystemServer;`
- **Hàm đích:** `.method private startOtherServices(Lcom/android/server/utils/TimingsTraceAndSlog;)V` (hoặc `startOtherServices()V` trên bản cũ)
- **Vị trí:** Đầu hàm.
- **Smali chèn vào:**
  ```smali
  invoke-static {}, Landroid/security/kaorios/KaoriosHook;->initSystemServer()V
  ```

#### S2 — Ẩn Danh Sách App / Custom ROM / HMA (`ComputerEngine.smali` hoặc `AppsFilterBase.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;` (dự phòng `Lcom/android/server/pm/AppsFilterBase;` nếu ROM không đặt hàm lọc tại `ComputerEngine`)
- **Hàm đích:**
  - `shouldFilterApplicationIncludingUninstalled(Lcom/android/server/pm/pkg/PackageStateInternal;II)Z` (`p1` = target `PackageStateInternal`, `p2` = `callingUid`, `p3` = `userId`)
  - Hoặc `shouldFilterApplication(Lcom/android/server/pm/pkg/PackageStateInternal;II)Z` / `(PackageStateInternal, I, ComponentName, I, I)Z`
  - Hoặc tại `AppsFilterBase`: `shouldFilterApplication(PackageDataSnapshot, I, Object, PackageStateInternal, I)Z` (`p2` = `callingUid`, `p4` = target `PackageStateInternal`, `p5` = `userId`)
- **Vị trí:** Đầu hàm (đảm bảo `.locals >= 3`; chuyển các tham số `> v15` về `v0..v2`).
- **Smali chèn vào (ví dụ cho `p1, p2, p3 <= v15`):**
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

#### S3 — Giả Mạo Nguồn Cài Đặt HMA (`ComputerEngine.smali` hoặc `IPackageManagerBase.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;` (dự phòng `Lcom/android/server/pm/IPackageManagerBase;`)
- **Hàm đích:** `getInstallerPackageName(Ljava/lang/String;I)Ljava/lang/String;` (hoặc `(Ljava/lang/String;)Ljava/lang/String;`)
- **Vị trí:** Ngay trước **mọi** lệnh `return-object vRet` (không bỏ qua nhánh trả `null`, vì chế độ `INSTALL_SOURCE_USER` có thể đổi `null` thành `"com.android.vending"`).
- **Smali chèn vào (đảm bảo `.locals >= 5`; chép `p1 -> v3` và `vRet -> v4` trước khi ghi `v0..v2`):**
  ```smali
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

#### S4 — FakeGApps / Chữ Ký microG (`ComputerEngine.smali`)

- **Class:** `Lcom/android/server/pm/ComputerEngine;`
- **Hàm đích:** `.method public generatePackageInfo(Lcom/android/server/pm/pkg/PackageStateInternal;JI)Landroid/content/pm/PackageInfo;` (`p1` = state, `p2, p3` = `long flags`, `p4` = `userId`)
- **Vị trí:** Trước mọi lệnh `return-object vPi`.
- **Smali chèn vào:**
  ```smali
  # Khi vPi <= v15 và p3 <= v15:
  invoke-static {vPi, p2, p3}, Landroid/security/kaorios/KaoriosHook;->spoofFakeGAppsPackageInfo(Landroid/content/pm/PackageInfo;J)Landroid/content/pm/PackageInfo;
  move-result-object vPi
  return-object vPi

  # Khi p3 > v15 (.locals >= 3):
  move-object/from16 v0, vPi
  move-wide/from16 v1, p2
  invoke-static {v0, v1, v2}, Landroid/security/kaorios/KaoriosHook;->spoofFakeGAppsPackageInfo(Landroid/content/pm/PackageInfo;J)Landroid/content/pm/PackageInfo;
  move-result-object v0
  return-object v0
  ```
  *(Với ROM cũ truyền flags 32-bit kiểu `I`: chép cờ vào `v1`, chuyển `int-to-long v1, v1` rồi gọi `{v0, v1, v2}`.)*

### Phần D: Các Hướng Dẫn Tuỳ Chọn Khác
- **Tắt `FLAG_SECURE` (S5):** [`Disable_Secure_Flag_VI.md`](Disable_Secure_Flag_VI.md) ([English](Disable_Secure_Flag.md))
- **CorePatch Bỏ Kiểm Tra Chữ Ký & Hạ Cấp (S6):** [`CorePatch_VI.md`](CorePatch_VI.md) ([English](CorePatch.md))

---

## 4. Tuỳ Chọn: `SettingsProvider.apk` + SELinux Android 17 (Thay Thế / Ẩn Settings Theo App)

Chỉ cần thực hiện nếu bạn dùng HMA `settingsTemplates` / `settingsPresets` hoặc bật công tắc **Tính năng nâng cao** (`kaorios_advanced_features`).

### 4.1 Patch `SettingsProvider.apk`

- **Class:** `Lcom/android/providers/settings/SettingsProvider;`
- **Hàm đích:** `.method public call(Ljava/lang/String;Ljava/lang/String;Landroid/os/Bundle;)Landroid/os/Bundle;`
- **Vị trí:** Đầu hàm (đảm bảo `.locals >= 2`, dùng `move-object/from16` nếu `so_locals + 2 > 15`):
  ```smali
  invoke-static {p1, p2}, Landroid/security/kaorios/settings/AdvancedPolicyService;->filterSettingsCall(Ljava/lang/String;Ljava/lang/String;)Landroid/os/Bundle;
  move-result-object v0
  if-eqz v0, :kaorios_adv_settings_passthrough_0
  return-object v0
  :kaorios_adv_settings_passthrough_0
  ```
- Giữ `classes*.dex` không nén (`ZIP_STORED`), chạy `zipalign` 4-byte và ký lại bằng khóa hệ thống nếu ROM kiểm tra shared UID `android.uid.system`.

### 4.2 Triển Khai SELinux Android 17 (`src/deployment/android17-sepolicy/`)

Kiểm tra domain thực tế của `com.android.providers.settings` trên ROM của bạn:
```sh
adb shell ps -AZ | grep com.android.providers.settings
```
Mặc định AOSP chạy dưới domain `system_app` (một số ROM custom dùng `settings_provider` hoặc `platform_app`). Thay đúng domain nếu khác.

1. **`service_contexts` (`src/deployment/android17-sepolicy/service_contexts.fragment`):**
   ```
   kaorios_advanced_policy u:object_r:kaorios_advanced_policy_service:s0
   ```
2. **File TE (`kaorios_advanced_policy.te`):**
   ```te
   type kaorios_advanced_policy_service, service_manager_type, system_server_service;

   allow system_server kaorios_advanced_policy_service:service_manager { add find };

   # Thay system_app bằng domain đo được từ ps -AZ nếu khác
   allow system_app kaorios_advanced_policy_service:service_manager find;
   binder_call(system_app, system_server)

   neverallow untrusted_app_all kaorios_advanced_policy_service:service_manager { add find };
   ```
   Hoặc dạng CIL tương ứng tại `src/deployment/android17-sepolicy/kaorios_advanced_policy.cil`:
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
3. Kiểm tra policy trên máy tính:
   ```bash
   python3 script/kaorios_patcher.py check-sepolicy \
     --service-contexts src/deployment/android17-sepolicy/service_contexts.fragment \
     --policy src/deployment/android17-sepolicy/kaorios_advanced_policy.te \
     --settings-domain system_app
   ```

---

## 5. Tuỳ Chọn: Thư Viện Native (`libkaoripif.so` & `libkaoripif_diagnostic.so`)

- **`libkaoripif.so`** (`arm64-v8a` -> `/system_ext/lib64/` hoặc `/system/lib64/`, `armeabi-v7a` -> `/system_ext/lib/` hoặc `/system/lib/`):
  - Chỉ hoạt động trong `com.google.android.gms.unstable` và `com.android.vending`, UID `>= 10000`, `BootClassLoader`.
  - Công tắc tắt khẩn cấp: `setprop persist.sys.projectryu.pif_native 0` để lùi về spoof tầng Java (`KaoriosHook.getSpoofedProperty`).
- **`libkaoripif_diagnostic.so`** (`arm64-v8a` -> `/system/lib64/`, `armeabi-v7a` -> `/system/lib/`):
  - Quyền `0644`, `0:0`, `u:object_r:system_file:s0`. Thuần chỉ-đọc, chỉ kích hoạt khi gọi `PifNative.initialize()`.

---

## 6. Triển Khai & Xoá Cache ART / Dexopt Cũ

Sau khi chép `framework.jar`, `services.jar` vào ROM (quyền `0644`, `0:0`, `u:object_r:system_file:s0`), **bắt buộc xoá cache cũ** trước khi khởi động lại:
- `/system/framework/oat/`
- `/system/framework/arm*/boot-framework*`
- `/system/framework/oat/*/services.*`
- `/data/dalvik-cache/*`

---

## 7. Ranh Giới Kiểm Tra Trên Máy Tính vs Thiết Bị Thật

- **Trên máy tính (`kaorios_patcher.py verify`):** Chứng minh DEX payload có đủ mọi class/method R8-keep không trùng lắp, mọi hàm đích đều gọi đúng chữ ký `KaoriosHook`/`AdvancedPolicyService` và không còn tham chiếu cấm (`KaoriosHooks`, stub rỗng), đồng thời bytecode biên dịch sạch qua `smali`.
- **Trên thiết bị thật (Android):**
  ```sh
  adb shell settings get global kaorios_time
  adb shell settings get global kaorios_secure_flag_work
  adb shell service check kaorios_advanced_policy
  adb shell settings get global kaorios_advanced_probe_0123456789abcdef0123456789abcdef
  adb shell settings get global kaorios_hide_dev_work
  adb shell settings put global kaorios_debug 1
  ```

> [!NOTE]
> Phản hồi probe (`kaorios-advanced-v1:...`) hoặc `PifNativeStatus.State.READY` chỉ xác nhận tầng chẩn đoán tương ứng hoạt động. Kết quả Play Integrity / Keystore thực tế phải kiểm tra trực tiếp trên thiết bị đích.
