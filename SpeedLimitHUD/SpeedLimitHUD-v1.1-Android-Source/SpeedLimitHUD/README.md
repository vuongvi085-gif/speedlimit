# SpeedLimit HUD (Android / Kotlin)

Ứng dụng Android hỗ trợ người đi xe máy tại Việt Nam nhận biết **tốc độ tối đa cho phép** ngay trên màn hình dẫn đường **Google Maps** thông qua cửa sổ nổi (`SYSTEM_ALERT_WINDOW`), không cần thoát khỏi Google Maps.

## 1. Kiến trúc & Công nghệ
- **Ngôn ngữ**: Kotlin 2.0.21, Coroutines, ViewBinding
- **Min SDK**: Android 8.0 (API 26) | **Target / Compile SDK**: Android 15 (API 35)
- **Kiến trúc**: Clean Architecture + MVVM (`StateFlow`)
- **Định vị**: Google Play Services `FusedLocationProviderClient` + `GpsSpeedFilter` (lọc nhiễu, chống nhảy số, tự giảm tần suất GPS khi dừng xe)
- **Bản đồ & dữ liệu tốc độ**: OpenStreetMap Overpass API (`overpass-api.de` + mirror `overpass.kumi.systems`), không cần Google Maps API Key
- **Lưu trữ ngoại tuyến**: Room Database (`road_segments`, `verified_signs`, `community_reports`)
- **Chạy nền & HUD**: Foreground Service (`location`) + `WindowManager` (`TYPE_APPLICATION_OVERLAY`)

## 2. Thứ tự ưu tiên xác định tốc độ giới hạn
1. **Biển báo đã xác minh** (`verified_signs` trong Room DB / dữ liệu đã kiểm duyệt).
2. **Dữ liệu OSM có cấu trúc** đúng loại xe & chiều đường (`maxspeed:motorcycle`, `maxspeed:moped`, `maxspeed:conditional`, `maxspeed:forward`/`backward`, `maxspeed`).
3. **Quy định pháp luật Việt Nam (Thông tư 38/2024/TT-BGTVT, hiệu lực 01/01/2025)** — chỉ áp dụng khi xác định rõ loại đường và khu dân cư (`urban`/`rural`):
   - **Xe mô tô**: Trong KDC `60/50 km/h`; Ngoài KDC `70/60 km/h` (đường đôi hoặc 1 chiều ≥2 làn / đường 2 chiều).
   - **Xe gắn máy (<50cc / điện ≤4kW)**: Tối đa `40 km/h` (trừ cao tốc).
   - **Ô tô con**: Trong KDC `60/50 km/h`; Ngoài KDC `90/80 km/h`.
4. **Chưa xác định (`?`)**: Không tự suy đoán hay lấy tốc độ ô tô gán cho xe máy khi thiếu dữ liệu.

## 3. Cách biên dịch file APK
> Lưu ý: Môi trường tạo mã nguồn không có Android SDK/Gradle để biên dịch trực tiếp, nhưng dự án đã kèm cấu hình Gradle đầy đủ và workflow GitHub Actions.

### Cách 1: Android Studio (Khuyên dùng)
1. Giải nén file `SpeedLimitHUD-Android-Source.zip`.
2. Mở **Android Studio** → **Open** → chọn thư mục `SpeedLimitHUD`.
3. Chờ Gradle đồng bộ (cần kết nối Internet lần đầu).
4. Vào **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. File APK nằm tại: `app/build/outputs/apk/debug/app-debug.apk`.

### Cách 2: GitHub Actions (Không cần cài Android Studio)
1. Tạo repository trên GitHub và đẩy toàn bộ mã nguồn lên nhánh `main`.
2. Vào tab **Actions → Build SpeedLimit HUD APK**.
3. Sau khi chạy xong, tải artifact **`SpeedLimitHUD-debug-apk`** về điện thoại để cài đặt.

## 4. Hướng dẫn cài đặt & cấp quyền trên điện thoại
1. Bật **Cho phép cài đặt ứng dụng từ nguồn không xác định** cho trình quản lý file.
2. Cài file `app-debug.apk` và mở **SpeedLimit HUD**.
3. Cấp lần lượt các quyền:
   - **Vị trí chính xác** (Android 8–15).
   - **Hiển thị trên ứng dụng khác** (`SYSTEM_ALERT_WINDOW`) để HUD nổi trên Google Maps.
   - **Thông báo** (Android 13+).
   - **Vị trí khi chạy nền** (*Cho phép mọi lúc*, Android 10+) để HUD không dừng khi chuyển sang Google Maps.
   - **Bỏ qua tối ưu pin** (khuyên dùng trên Xiaomi/Oppo/Samsung để hệ thống không tự đóng dịch vụ nền).
4. Nhấn **BẬT HUD**, sau đó nhấn **MỞ GOOGLE MAPS**.

## 5. Giới hạn đã biết & Lưu ý an toàn
- Dữ liệu OpenStreetMap tại Việt Nam **chưa đầy đủ 100%** ở mọi tuyến đường; ứng dụng sẽ hiển thị `?` (màu xám) thay vì bịa tốc độ.
- Chức năng **Báo cáo biển báo cộng đồng** hiện lưu cục bộ vào Room ở trạng thái `PENDING_REVIEW` (chờ kết nối API máy chủ kiểm duyệt).
- Luôn ưu tiên **biển báo giao thông thực tế** và hiệu lệnh của lực lượng chức năng.
