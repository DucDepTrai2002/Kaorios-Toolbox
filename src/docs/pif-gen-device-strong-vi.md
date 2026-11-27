# Báo cáo Thực nghiệm: Cơ chế Native PIF và Điều kiện Đạt Chứng nhận DEVICE / STRONG trên Android 17

## 1. Tổng quan Thực nghiệm và Phạm vi Hệ thống

Báo cáo kỹ thuật này ghi nhận các phát hiện thực nghiệm, ma trận thử nghiệm A/B và phân tích nguyên nhân gốc rễ liên quan đến việc vượt qua các cấp độ kiểm tra Play Integrity API (**MEETS_BASIC_INTEGRITY**, **MEETS_DEVICE_INTEGRITY**, **MEETS_STRONG_INTEGRITY**) trên nền tảng Android 17 (API 37 / SDK 37).

### Môi trường và Đối tượng Thử nghiệm
- **Thiết bị thử nghiệm**: OnePlus Ace 3V (PJF110 / `PJF110`).
- **Nền tảng hệ điều hành**: ROM port ColorOS 17, Android 17, nhân Linux 6.1 aarch64.
- **Ngày ghi nhận thực nghiệm**: 27/10/2026.
- **Mục tiêu then chốt**: Phân lập chính xác các yếu tố chuyển dịch kết quả đánh giá tính toàn vẹn từ BASIC lên DEVICE và STRONG mà không phụ thuộc vào các module can thiệp runtime bên thứ ba (như AlwaysStrong).

> **Lưu ý ranh giới lịch sử**: Báo cáo này ghi lại kết quả thử nghiệm thực tế tại thời điểm ngày 27/10/2026. Tại commit `71185bc`, toàn bộ các can thiệp ký lại chứng chỉ (leaf certificate hacking) trong nhánh GEN/AUTO đã được gỡ bỏ khỏi mã nguồn sản xuất để chuyển sang cơ chế chuyển tiếp phần cứng gốc (**Stock Keystore Passthrough**).

---

## 2. Nguyên nhân Gốc rễ: Giới hạn của Cầu nối Native qua Lớp Ứng dụng

Trong các phiên bản trước đây, Kaorios Framework triển khai cơ chế làm giả nhận diện hệ thống theo mô hình hai lớp phân lập:
1. **Lớp Java Framework**: Ghi đè các trường tĩnh `Build` và `Build.VERSION` trong tiến trình mục tiêu thông qua Reflection và `sun.misc.Unsafe`.
2. **Lớp Native Memory Boundary**: Xử lý các truy vấn thuộc tính hệ thống được đọc trực tiếp từ vùng nhớ chia sẻ Bionic property (`/dev/__properties__`) bởi thư viện native của DroidGuard (`com.google.android.gms.unstable`).

### Cơ chế Cũ (Thông qua ClassLoader của APK)
Ở bản cũ, framework nạp mã của APK KaoriosToolbox, sử dụng class loader của ứng dụng để nạp lớp `NativePropsRuntime` rồi kích hoạt JNI native. Mặc dù logcat ghi nhận 13 trường `Build` và 8 giá trị ghi đè native đã được áp dụng, kết quả kiểm tra trên thiết bị vẫn bị chặn ở mức **BASIC**.

**Kết luận thực nghiệm**: Sự hiện diện của các giá trị thuộc tính đúng trong giao diện Play Store hoặc biến Java không chứng minh được rằng các lệnh gọi syscall native hoặc ánh xạ Bionic đã bị can thiệp thành công trong không gian bộ nhớ DroidGuard.

---

## 3. Thay đổi Quyết định: Nạp Thư viện PIF Native Trực tiếp từ Phân vùng ROM

Thực nghiệm chứng minh rằng chuyển đổi đường nạp thư viện native từ không gian APK sang thư viện hệ thống trực thuộc ROM là yếu tố quyết định giúp hệ thống đạt cấp chứng nhận **DEVICE**.

| Tiêu chí So sánh | Đường nạp Cũ (Qua APK) | Đường nạp Mới (Trực tiếp từ ROM) |
|---|---|---|
| **Lớp cầu nối Framework** | `com.kousei.kaorios.pif.NativePropsRuntime` (APK) | `android.security.kaorios.PifNative` (Framework) |
| **Đường dẫn Thư viện Native** | Tải động qua Application Context của APK | `/system/lib64/libkaoripif.so` (64-bit) / `/system/lib/libkaoripif.so` (32-bit) |
| **Mã APK trong DroidGuard** | Bắt buộc nạp DEX và code cache của APK | Hoàn toàn sạch, không nạp mã APK vào tiến trình DroidGuard |
| **Nguồn Cấu hình Dữ liệu** | `Settings.Global` thông qua KaoriosToolbox | `Settings.Global` thông qua KaoriosToolbox |
| **Kết quả Thực nghiệm (Keybox ban đầu)** | **MEETS_BASIC_INTEGRITY** | **MEETS_DEVICE_INTEGRITY** |

### Các Bằng chứng Thu thập trên Thiết bị Thử nghiệm:
1. Nhật ký hệ thống xác nhận: `DroidGuard native properties from ROM: active`.
2. Bảng ánh xạ bộ nhớ (`/proc/<pid>/maps` của DroidGuard) xác nhận ánh xạ hợp lệ của `/system/lib64/libkaoripif.so`.
3. Bộ nhớ tiến trình DroidGuard không còn dấu vết nạp của tệp APK KaoriosToolbox.
4. Tắt hoàn toàn module AlwaysStrong và khởi động lại thiết bị: kết quả duy trì vững chắc ở mức **DEVICE**.

---

## 4. Khởi tạo Sớm Nhận diện Thiết bị (`PifEarlyInit`)

Nhằm khắc phục tình trạng DroidGuard đọc và lưu vết (cache) các trường nhận diện phần cứng trước khi Framework kịp can thiệp:
- Bổ sung `PifEarlyInit.init(Context)` vào cả hai overload của `Instrumentation.newApplication()`, thực thi ngay trước khi đối tượng `Application` được khởi tạo.
- Điểm can thiệp `KaoriosHook.initContext` ở giai đoạn sau vẫn được bảo toàn cho các tính năng hệ thống khác.
- Phạm vi can thiệp được giới hạn nghiêm ngặt trong các tiến trình mục tiêu (`com.google.android.gms.unstable` và `com.android.vending`).

*Đánh giá thực nghiệm*: Khởi tạo sớm đóng vai trò ngăn chặn điều kiện chạy đua (race condition), nhưng khi thử nghiệm riêng rẽ trên đường nạp native cũ qua APK thì kết quả vẫn bị giới hạn ở mức **BASIC**. Do đó, khởi tạo sớm là điều kiện cần nhưng không phải điều kiện đủ.

---

## 5. Hiệu chỉnh Động cơ Chứng thực Phần mềm (GEN Engine)

Tại thời điểm thực nghiệm ngày 27/10/2026, ba khiếm khuyết trong nhánh tạo chứng thư phần mềm (GEN) đã được khắc phục:

1. **Bộ ký Tương thích Platform BouncyCastle**:
   - `JcaContentSignerBuilder` của BouncyCastle chuẩn bị lỗi trên Android do thiếu dịch vụ ký ECDSA trong provider nội bộ của hệ điều hành.
   - Chuyển sang sử dụng bộ ký nhẹ (lightweight BC signer) và `javax.crypto.Mac` ("HmacSHA256") chuẩn RFC 6979, loại bỏ phụ thuộc vào JCA provider bên ngoài.
2. **Khớp Thuật toán Ký theo Khóa Issuer Thay thế**:
   - Nhánh AUTO/LEAF cũ lấy thuật toán từ chứng thư gốc, dẫn đến xung đột OID khi khóa thay thế khác loại với khóa phát hành gốc.
   - Mã mới xác định thuật toán và OID trực tiếp từ khóa riêng của issuer thay thế.
3. **Đồng bộ Định dạng Đường cong EC (P-256 vs P-224)**:
   - Khắc phục lỗi SPI trả về tên đường cong hợp lệ nhưng trường số `ecCurve` bằng 0, khiến khóa P-256 bị nhận diện sai thành P-224 trong ASN.1 extension.

Bộ kiểm tra mật mã xác nhận **18/18** trường hợp kiểm thử vượt qua thành công trên các nhánh TEE/StrongBox (SKIP, AUTO, GENERATE).

---

## 6. Ma trận Bằng chứng A/B Tách biệt PIF và Chứng thư

Bảng ma trận dưới đây tổng hợp chuỗi thực nghiệm A/B trên cùng một thiết bị phần cứng, giữ cố định hồ sơ Pixel 6a và nhãn thời gian bảo mật (Security Patch Level):

| Lượt thử | Động cơ Chứng thực (Keystore) | Phân hệ Xử lý Nhận diện (PIF) | Kết quả Đo lường Thực tế |
|---|---|---|---|
| **#1** | Kaorios GEN (Đã sửa bộ ký) | Cầu nối PIF native cũ qua APK | **BASIC** |
| **#2** | AlwaysStrong Module | PIF tích hợp trong module | **DEVICE** |
| **#3** | AlwaysStrong Module | Kaorios PIF (Đường native qua APK) | **BASIC** |
| **#4** | AlwaysStrong Module | Kaorios PIF (Khởi tạo sớm + Native APK) | **BASIC** |
| **#5** | AlwaysStrong Module | Native props của module + Java fields của Kaorios | **DEVICE** |
| **#6** | AlwaysStrong Module | Native props từ ROM + Java fields của Kaorios | **DEVICE** |
| **#7** | Kaorios GEN (AlwaysStrong đã tắt hoàn toàn) | PIF native từ ROM + Java fields của Kaorios | **DEVICE** |
| **#8** | Kaorios GEN (AlwaysStrong tắt) + **Keybox hợp lệ** | PIF native từ ROM + Java fields của Kaorios | **DEVICE + STRONG** |

### Kết luận Rút ra từ Ma trận:
1. Sửa đổi động cơ chứng thư phần mềm đơn thuần không thể giúp thiết bị đạt **DEVICE** nếu đường nạp PIF native chưa đạt chuẩn.
2. Nhánh PIF native trực thuộc ROM là mắt xích quyết định để đạt nhãn **DEVICE**.
3. Sau khi đường nạp ROM native hoạt động, Kaorios hoàn toàn độc lập và không cần đến module AlwaysStrong.
4. Cấp chứng nhận **STRONG** chỉ đạt được khi kết hợp đường nạp native ROM chuẩn với một Keybox hợp lệ chưa bị Google thu hồi.

---

## 7. Đồng bộ Nhãn Thời gian Bảo mật (Security Patch Level)

Hệ thống bổ sung luồng đồng bộ hai chiều giá trị `SECURITY_PATCH`:
- Trích xuất giá trị ngày vá từ trường `SECURITY_PATCH` trong cấu hình PIF và đồng bộ sang `Settings.Global.kaorios_security_patch`.
- Không tự ý lấy tháng hiện tại; không can thiệp vào phân vùng firmware hoặc bản vá phần cứng thực tế của hệ thống.
- Kích hoạt cơ chế dừng tiến trình (`forceStopPackage`) đối với GMS và Play Store để buộc các tiến trình này nạp lại cấu hình mới đồng bộ.

---

## 8. Kết luận Kiến trúc

Mô hình phân tách trách nhiệm tối ưu đã được thiết lập:
- **ROM Phân vùng Hệ thống**: Lưu trữ và thực thi các thư viện native tối ưu (`/system/lib64/libkaoripif.so`), cung cấp các điểm can thiệp bytecode chuẩn tại `framework.jar`.
- **Ứng dụng Quản trị (KaoriosToolbox)**: Đóng vai trò cấu hình giao diện người dùng, xác thực dữ liệu và quản lý trạng thái động qua `Settings.Global`.

Mô hình này loại bỏ hoàn toàn việc nhúng mã ứng dụng vào tiến trình hệ thống nhạy cảm, đảm bảo tính ổn định và bảo mật lâu dài.
