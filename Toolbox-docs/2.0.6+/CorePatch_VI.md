# Hướng Dẫn CorePatch — Tuỳ Chọn Bỏ Kiểm Tra Chữ Ký & Hạ Cấp APK (ROM Stock Sạch)

Các bản vá smali tuỳ chọn cho **`framework.jar` và `services.jar` stock sạch** (Android 13–17) nhằm cho phép cài hạ cấp phiên bản và bỏ qua so khớp chữ ký APK. Các bản vá này thuần smali, không phụ thuộc class trong `classes.dex` của Kaorios.

> [!WARNING]
> Bỏ kiểm tra chữ ký và chống hạ cấp làm suy yếu cơ chế bảo vệ toàn vẹn gói ứng dụng của Android. **Chỉ bật khi thực sự cần thiết và hiểu rõ rủi ro.**

---

## Cách 1: Patcher Tự Động (`--enable-corepatch`)

```bash
python3 script/kaorios_patcher.py patch-framework \
  --input stock/framework.jar \
  --payload dist/classes.dex \
  --output out/framework.jar \
  --enable-corepatch

python3 script/kaorios_patcher.py patch-services \
  --input stock/services.jar \
  --output out/services.jar \
  --enable-corepatch

python3 script/kaorios_patcher.py verify \
  --framework out/framework.jar \
  --services out/services.jar \
  --payload dist/classes.dex \
  --expect-corepatch
```

---

## Cách 2: Sửa Smali Thủ Công

### Phần A: `framework.jar`

1. **`android/content/pm/SigningDetails.smali`** — Thay thân các hàm sau thành trả `true` (`0x1`):
   - `checkCapability(Landroid/content/pm/SigningDetails;I)Z`
   - `checkCapability(Ljava/lang/String;I)Z`
   - `hasAncestorOrSelf(Landroid/content/pm/SigningDetails;)Z`
   ```smali
   .locals 1
   const/4 v0, 0x1
   return v0
   ```

2. **`android/util/apk/ApkSignatureVerifier.smali`** — Thay thân `getMinimumSignatureSchemeVersionForTargetSdk(I)I`:
   ```smali
   .locals 1
   const/4 v0, 0x1
   return v0
   ```

### Phần B: `services.jar`

3. **`com/android/server/pm/PackageManagerServiceUtils.smali`**:
   - Thay thân mọi overload `checkDowngrade(...)V`:
     ```smali
     .locals 0
     return-void
     ```
   - Thay thân `compareSignatures([Landroid/content/pm/Signature;[Landroid/content/pm/Signature;)I` thành `0` (`SIGNATURE_MATCH`):
     ```smali
     .locals 1
     const/4 v0, 0x0
     return v0
     ```
