# Cài DEVIN làm màn hình chính (không cần root)

Dùng khi đầu xe cho phép ADB nhưng chưa có quyền root.

## Chuẩn bị
1. Trên đầu xe: bật **Tùy chọn nhà phát triển** (Cài đặt > Giới thiệu, bấm số build 7 lần) rồi bật **Gỡ lỗi USB**.
2. Cắm cáp USB từ đầu xe vào máy tính Windows.
3. Cài DEVIN (APK từ GitHub Actions) trước đó.
4. Đảm bảo `adb` chạy được. Nếu chưa có, dùng thư mục `platform-tools` của Android Studio, ví dụ
   `D:\Android\Sdk\platform-tools`, và thêm vào PATH.

## Các bước
1. Chạy `setup_head_unit.bat`. Làm theo từng bước, mỗi bước có lúc dừng để bạn xem kết quả.
2. Bước "Kiểm tra màn hình chính" phải in ra `com.devin.launcher`. Nếu in ra `com.syu.launcher_v3` thì
   launcher gốc vẫn đang là màn hình chính, cần báo lại mình kèm ảnh màn hình.
3. Bấm nút Home trên đầu xe. DEVIN phải hiện ra.

## Khôi phục launcher gốc
Chạy `restore_stock.bat`.

## Lưu ý
- Ẩn launcher gốc có thể làm mất một số tính năng của hãng nằm trong giao diện gốc. Khôi phục bằng script.
- Sau khi khởi động lại, firmware có thể bật lại launcher gốc. Khi đó chạy lại `setup_head_unit.bat`.
- Quyền độ sáng `WRITE_SETTINGS` là quyền đặc biệt. Script đã cấp bằng `appops`, không cần chạm màn hình.
- Âm lượng do bộ chỉnh âm của hãng quản lý. Script này không thay đổi được điều đó.
