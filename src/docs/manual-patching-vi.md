# Kaorios Toolbox 2.0.6.2 — Hướng dẫn patch

## Hướng dẫn chuẩn

Dùng [Patch Guide tiếng Việt trong repo public](https://github.com/hzzmonetvn/Kaorios-Toolbox/blob/832f399afcd57ce723c8175e174031f8fd4ea6e8/Toolbox-docs/2.0.6%2B/Patch_Guide_2.0.6.2_VI.md), hoặc [bản English](https://github.com/hzzmonetvn/Kaorios-Toolbox/blob/832f399afcd57ce723c8175e174031f8fd4ea6e8/Toolbox-docs/2.0.6%2B/Patch_Guide_2.0.6.2.md).

Hai link được pin tại commit `832f399afcd57ce723c8175e174031f8fd4ea6e8` ngày 2026-11-14 trên nhánh `fix/manual-patch-guide`; chưa merge vào `main`. Dùng đúng revision này khi tái hiện. Khi dùng checkout public cạnh repo này, mở `../public/Toolbox-docs/2.0.6+/Patch_Guide_2.0.6.2_VI.md` và chạy lệnh từ gốc repo public.

Bản chi tiết chỉ được duy trì tại repo public. Không dùng lại snippet trong lịch sử file private này: chúng từng có hướng dẫn mơ hồ hoặc lệch contract của patcher. Việc giữ một bản chuẩn giúp test kiểm tra đúng đoạn người dùng sẽ sao chép. Ngoại lệ duy nhất là phụ lục ở cuối file, chỉ dành cho các mục tuỳ chọn mà guide chuẩn không bao phủ.

## Các điểm đã sửa

- **Instrumentation:** overload Class static dùng Context `p1`, instance dùng `p2`; overload ClassLoader instance dùng `p3`. Chèn trước mọi return thành công sau stock attach, không chỉ return cuối.
- **Register:** tính register vật lý, giữ alias tham số cũ khi tăng local, dùng range/copy đúng độ rộng. Ví dụ register cao phải biến đổi cả toán hạng stock, không chỉ dán block đầu method.
- **NameValueCache legacy:** hook cũ trả boolean `Z` được báo riêng, kể cả khi dùng `--update`; đầu vào được giữ nguyên. Tạo work tree mới từ `framework.jar` stock đúng ROM, import payload hiện tại và patch lại mọi caller bắt buộc, không chỉ đổi descriptor/lệnh nhận kết quả.
- **filterAppAccess tùy chọn:** phân biệt đúng `filterAppAccess(Ljava/lang/String;II)Z` và `filterAppAccess(Ljava/lang/String;IIZ)Z`; giữ nguyên `p4` boolean và fallback stock của dạng mới. Không dán đoạn nhận String sang overload `(II)Z` hay `AndroidPackage`, không dùng mục này thay hook `shouldFilterApplication` bắt buộc.
- **Payload:** import toàn bộ descriptor cần thiết, thay đúng descriptor trùng và giữ class OEM. Không thay nguyên DEX trộn hoặc xóa cả namespace. `classes.dex` framework Toolbox khác DEX HMA của module KaoriosHelper.
- **Certificate chain:** giữ đúng overload ba tham số, cùng register mảng ở đầu vào/kết quả/return và giữ nhánh null stock. Thiếu overload là lệch ABI, không phải lý do bỏ hook rồi coi là hoàn tất.
- **Installer:** verifier hiện yêu cầu đúng một method của mỗi API `getInstallerPackageName` / `getInstallSourceInfo`, hoặc không có cả hai. Chỉ một API hay nhiều overload là layout chưa hỗ trợ. Ví dụ String-only có frame riêng, không đọc `p2` không tồn tại.
- **Công cụ:** smali 3.0.8 dùng jcommander 1.64 và đầy đủ dependency. `--api` metadata ROM khác `--smali-api` opcode; API 34 chỉ là ví dụ cho đầu vào tương thích DEX 040, không phải quy tắc chung cho mọi ROM mới.
- **Đầu ra:** trích xuất lại JAR đã đóng gói; chạy đủ verifier framework, services, SystemServer và ABI với payload trong framework đầu ra. Không dùng caller-only hoặc tree chỉnh sửa làm nghiệm thu cuối.

## Mức kiểm chứng

`script/test_guide_hook_contract.py` trong repo public trích trực tiếp 18 đoạn smali tương ứng từ hai bản ngôn ngữ. Test bao gồm Context static/instance, overload visibility, hai chữ ký String của `filterAppAccess` với boolean stock được giữ nguyên, một frame register cao, hai dạng installer, assemble/disassemble thật khi có toolchain và verifier cấu trúc. Test còn chạy nguyên block Bash rebuild/trích xuất lại/verification trên JAR fixture, kiểm tra ABI của facade đã đóng gói, đầu ra multi-DEX và entry ZIP không liên quan. Cú pháp các block Bash cũng được kiểm tra; đây chưa phải thử import ROM thật.

Host PASS không chứng minh ART trên ROM cụ thể, boot hoặc hiệu ứng phần cứng. Giữ bản stock và checksum ngoài tree chỉnh sửa; rollback bằng đúng JAR gốc cùng ROM. Khi báo lỗi, ghi revision guide/patcher, ROM/API, descriptor, allocation, tool version, lệnh, exit status và lỗi đã che dữ liệu riêng. Không đưa keybox, khóa, cấu hình riêng hoặc attestation thô vào báo cáo.

## Phụ lục: các mục tuỳ chọn

Ba mục dưới đây không nằm trong 6 hook core mà guide chuẩn yêu cầu. Chúng được giữ lại từ bản guide cũ của file này để tham khảo; đối chiếu đúng ROM trước khi dùng, và ưu tiên guide canonical ở trên khi hai bên khác nhau.

### CorePatch (tuỳ chọn)

Không nằm trong 6 hook core. Các register/offset dưới đây chỉ là mẫu; phải đối chiếu đúng ROM và tự verify. Không dùng `verify-framework-a17-hooks.py` để xác nhận CorePatch.

#### Framework.jar

| File smali | Class | Method / anchor | Sửa |
|---|---|---|---|
| `PackageParser.smali` | `Landroid/content/pm/PackageParser;` | `unsafeGetCertsWithoutVerification` | `const/4 v1, 0x1` ngay trên call |
| `PackageParser.smali` | `Landroid/content/pm/PackageParser;` | nhánh `sharedUserId` | ép điều kiện bằng `const/4` trước nhánh |
| `PackageParser$PackageParserException.smali` | `Landroid/content/pm/PackageParser$PackageParserException;` | constructor gán `error:I` | `const/4 p1, 0x0` ngay trên `iput` |
| `PackageParser$SigningDetails.smali` | `Landroid/content/pm/PackageParser$SigningDetails;` | các `checkCapability(...)Z` | trả `1` |
| `SigningDetails.smali` | `Landroid/content/pm/SigningDetails;` | `checkCapability(...)Z`, `hasAncestorOrSelf(...)Z` | trả `1` |
| `ApkSignatureSchemeV2Verifier.smali` | `Landroid/util/apk/ApkSignatureSchemeV2Verifier;` | digest `MessageDigest.isEqual` | thay `move-result v0` bằng `const/4 v0, 0x1` |
| `ApkSignatureSchemeV3Verifier.smali` | `Landroid/util/apk/ApkSignatureSchemeV3Verifier;` | digest `MessageDigest.isEqual` | thay `move-result v11` bằng `const/4 v11, 0x1` |
| `ApkSignatureVerifier.smali` | `Landroid/util/apk/ApkSignatureVerifier;` | `getMinimumSignatureSchemeVersionForTargetSdk(I)I` | trả `0` |
| `ApkSignatureVerifier.smali` | `Landroid/util/apk/ApkSignatureVerifier;` | `verifyV1Signature` | `const/4 p3, 0x0` ngay trên call |
| `ApkSigningBlockUtils.smali` | `Landroid/util/apk/ApkSigningBlockUtils;` | digest `isEqual` | thay `move-result v7` bằng `const/4 v7, 0x1` |
| `StrictJarVerifier.smali` | `Landroid/util/jar/StrictJarVerifier;` | `verifyMessageDigest([B[B)Z` | trả `1` |
| `StrictJarFile.smali` | `Landroid/util/jar/StrictJarFile;` | `findEntry` + nhánh reject | bỏ nhánh reject đã xác minh |
| `ParsingPackageUtils.smali` | `Lcom/android/internal/pm/pkg/parsing/ParsingPackageUtils;` | nhánh `sharedUserId` | ép điều kiện bằng `const/4` trước nhánh |

Ví dụ V2:

```smali
invoke-static {v8, v4}, Ljava/security/MessageDigest;->isEqual([B[B)Z
const/4 v0, 0x1
```

Ví dụ V3:

```smali
invoke-static {v9, v3}, Ljava/security/MessageDigest;->isEqual([B[B)Z
const/4 v11, 0x1
```

#### Services.jar

| File smali | Class | Method | Sửa |
|---|---|---|---|
| `PackageManagerServiceUtils.smali` | `Lcom/android/server/pm/PackageManagerServiceUtils;` | `checkDowngrade` | `return-void` |
| `PackageManagerServiceUtils.smali` | `Lcom/android/server/pm/PackageManagerServiceUtils;` | `verifySignatures` | trả `0` |
| `PackageManagerServiceUtils.smali` | `Lcom/android/server/pm/PackageManagerServiceUtils;` | `compareSignatures` | trả `0` |
| `PackageManagerServiceUtils.smali` | `Lcom/android/server/pm/PackageManagerServiceUtils;` | `matchSignaturesCompat` | trả `1` |
| `KeySetManagerService.smali` | `Lcom/android/server/pm/KeySetManagerService;` | `shouldCheckUpgradeKeySetLocked` | trả `0` |
| `InstallPackageHelper.smali` | `Lcom/android/server/pm/InstallPackageHelper;` | nhánh `isLeavingSharedUser` | ép nhánh bằng register trống |
| `ReconcilePackageUtils.smali` | `Lcom/android/server/pm/ReconcilePackageUtils;` | `<clinit>` boolean | `const/4 v0, 0x1` |

#### miui-services.jar (Xiaomi/HyperOS)

Nếu ROM có `miui-services.jar`, patch thêm:

```text
verifyIsolationViolation -> return-void
canBeUpdate              -> return-void
```

Đây là patch vendor, không có trong source Frameowrk.

---

### Secure Flag (tuỳ chọn)

Source 2.0.6.2 có `KaoriosHook.isSecureFlag()`, nhưng **không có call site trong pipeline core**. `kaorios_secure_flag_work` sẽ không tự được set; chỉ dùng các recipe dưới đây khi tự chấp nhận patch ngoài core và đã verify.

#### 1) DevicePolicyCacheImpl

**Class:**

```smali
Lcom/android/server/devicepolicy/DevicePolicyCacheImpl;
```

**Method:**

```smali
isScreenCaptureAllowed(I)Z
```

Before line

```smali
instruction stock đầu tiên sau metadata
```

Add

```smali
invoke-static {}, Landroid/security/kaorios/KaoriosHook;->isSecureFlag()Z
move-result v0

if-eqz v0, :cond_kaorios_secure_capture
const/4 v0, 0x1
return v0

:cond_kaorios_secure_capture
```

#### 2) WindowState / WindowStateAnimator

**Class:**

```smali
Lcom/android/server/wm/WindowState;
```

hoặc

```smali
Lcom/android/server/wm/WindowStateAnimator;
```

**Method:**

```smali
isSecureLocked()Z
```

Before line

```smali
instruction stock đầu tiên sau metadata
```

Add

```smali
invoke-static {}, Landroid/security/kaorios/KaoriosHook;->isSecureFlag()Z
move-result v0

if-eqz v0, :cond_kaorios_secure_window
const/4 v0, 0x0
return v0

:cond_kaorios_secure_window
```

**Method:**

```smali
setSecureLocked(Z)V
```

Before line

```smali
instruction stock đầu tiên sau metadata
```

Add

```smali
invoke-static {}, Landroid/security/kaorios/KaoriosHook;->isSecureFlag()Z
move-result v0

if-eqz v0, :cond_kaorios_secure_set
return-void

:cond_kaorios_secure_set
```

Không patch `WindowManagerService.captureDisplay` theo công thức đoán; chỉ làm khi đã xác minh đúng ROM.

---

### Native PIF + SELinux (tuỳ chọn)

#### Native PIF

`KaoriosPifInstaller` load theo thứ tự:

```text
/system_ext/lib64/libkaoripif.so
/system/lib64/libkaoripif.so
System.loadLibrary("kaoripif")
```

32-bit:

```text
/system_ext/lib/libkaoripif.so
/system/lib/libkaoripif.so
System.loadLibrary("kaoripif")
```

Deploy:

```bash
adb root
adb remount

adb push libkaoripif-arm64-v8a.so /system_ext/lib64/libkaoripif.so
adb push libkaoripif-armeabi-v7a.so /system_ext/lib/libkaoripif.so

adb shell chown root:root /system_ext/lib64/libkaoripif.so /system_ext/lib/libkaoripif.so
adb shell chmod 0644 /system_ext/lib64/libkaoripif.so /system_ext/lib/libkaoripif.so
adb shell restorecon -v /system_ext/lib64/libkaoripif.so /system_ext/lib/libkaoripif.so
```

- Đúng ABI: arm64 vào `lib64`, arm vào `lib`.
- Thiếu library không mất toàn bộ PIF; có Java fallback nhưng native prop spoof không chạy.
- Kill switch: `adb shell setprop persist.sys.projectryu.pif_native 0`.
- Diagnostic (tuỳ chọn): `libkaoripif_diagnostic-*.so` → `/system/lib64/libkaoripif_diagnostic.so` hoặc `/system/lib/libkaoripif_diagnostic.so`.

#### SELinux cho `kaorios_advanced_policy`

Chỉ cần nếu dùng Advanced Policy/HMA trên ROM enforce SELinux.

`service_contexts`:

```text
kaorios_advanced_policy    u:object_r:kaorios_advanced_policy_service:s0
```

CIL tối thiểu:

```text
(type kaorios_advanced_policy_service)
(roletype object_r kaorios_advanced_policy_service)
(typeattributeset service_manager_type (kaorios_advanced_policy_service))
(typeattributeset system_server_service (kaorios_advanced_policy_service))
(allow system_server kaorios_advanced_policy_service (service_manager (add find)))
(allow system_app kaorios_advanced_policy_service (service_manager (find)))
(allow system_app system_server (binder (call transfer)))
(allow system_server system_app (binder (call transfer)))
```

Thay `system_app` bằng domain thật của SettingsProvider:

```bash
adb shell ps -AZ | grep com.android.providers.settings
```

Verify:

```bash
adb shell getenforce
adb shell service check kaorios_advanced_policy
adb shell dmesg | grep -i 'avc:.*kaorios'
```

Không tắt SELinux toàn hệ thống để “fix”.
