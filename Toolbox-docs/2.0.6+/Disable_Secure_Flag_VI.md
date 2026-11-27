# Hướng Dẫn Tắt `FLAG_SECURE` (ROM Android 13–17 Stock Sạch)

Cho phép chụp ảnh màn hình và quay màn hình trong các ứng dụng gắn cờ `FLAG_SECURE` khi bật **Disable `FLAG_SECURE`** (`Settings.Global` key `kaorios_secure_flag = 1`) trên Kaorios Toolbox.

> [!NOTE]
> Cần đã nhập `classes.dex` vào `framework.jar` và hook `SystemServer.startOtherServices` (`S1`) theo [`Patch_Guide_2.0.6.2_VI.md`](Patch_Guide_2.0.6.2_VI.md). Luôn xuất phát từ `services.jar` **stock sạch**.

---

## Cách 1: Dùng Patcher Tự Động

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

## Cách 2: Sửa Smali Thủ Công Trong `services.jar`

### 1. Điểm Hook Chính — `com/android/server/wm/WindowState.smali`

- **Hàm đích:** `.method public isSecureLocked()Z`
- **Vị trí:** Ngay đầu hàm (đảm bảo `.locals >= 1`).
- **Smali chèn vào:**
  ```smali
  invoke-static {}, Landroid/security/kaorios/KaoriosHook;->isSecureFlag()Z
  move-result v0
  if-eqz v0, :kaorios_secflag_passthrough_0
  const/4 v0, 0x0
  return v0
  :kaorios_secflag_passthrough_0
  ```

### 2. Điểm Hook Phụ (Nếu Có) — `com/android/server/wm/WindowManagerService.smali`

Trên một số bản Android có hàm `.method isSecureLocked(Lcom/android/server/wm/WindowState;)Z` trong `WindowManagerService`:
- **Vị trí:** Ngay đầu hàm (đảm bảo `.locals >= 1`), chèn y hệt 6 dòng smali trên.

---

## Kiểm Tra Trên Thiết Bị

- `KaoriosHook.isSecureFlag()` đọc `kaorios_secure_flag` trong `Settings.Global` (`1` = tắt bảo vệ chụp màn hình) và tự ghi cờ `kaorios_secure_flag_work = 1` một lần trong `system_server`.
- Kiểm tra qua ADB sau khi khởi động lại ROM:
  ```sh
  adb shell settings get global kaorios_secure_flag_work   # Kỳ vọng: 1
  ```
