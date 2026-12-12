# Đưa DEVIN vào firmware (factory) — chỉ làm khi đã có root

Đây là bước cuối, làm được khi:
- đầu xe cho phép `adb root` và `adb remount` (thường là máy đã được root hoặc bản userdebug), và
- bạn có bản sao lưu firmware gốc để khôi phục nếu lỗi.

## Hai điều kiện không thể bỏ qua
1. **Chữ ký platform.** Quyền đặc quyền chỉ được cấp khi firmware bật kiểm soát quyền priv-app
   (`ro.control_privapp_permissions`). Có những quyền chỉ được cấp khi APK ký bằng khóa platform của hãng.
   Mình không có khóa này. Xem từng quyền trong manifest để biết cái nào cần khóa platform.
2. **Sao lưu.** Trước khi ghi đè, kéo sao lưu phân vùng hệ thống. Sai file có thể làm đầu xe không khởi động.

## Cách chạy (khuyến nghị): dùng script
Trên máy Windows có Git Bash, hoặc trên Linux/WSL:
```
cd factory
./install_factory.sh ../app-debug.apk /đường/dẫn/apk/launcher/gốc/trên/máy
```
Lấy đường dẫn launcher gốc bằng: `adb shell pm path com.syu.launcher_v3` (bỏ tiền tố `package:`).
Script dừng ngay nếu không remount được hoặc sao lưu rỗng, và in lệnh khôi phục ở cuối.

## Các bước thủ công (tương đương script)
```
adb root
adb remount
adb shell mkdir -p /system/priv-app/DEVIN
adb push DEVIN.apk /system/priv-app/DEVIN/DEVIN.apk
adb shell chmod 644 /system/priv-app/DEVIN/DEVIN.apk
adb push factory/etc/permissions/privapp-permissions-com.devin.launcher.xml /system/etc/permissions/
adb shell chmod 644 /system/etc/permissions/privapp-permissions-com.devin.launcher.xml
adb reboot
```
Sau khi khởi động, chạy `setup_head_unit.bat` để ẩn launcher gốc nếu firmware vẫn ưu tiên launcher gốc.

## Khi gặp lỗi
- `adb remount` báo lỗi: cần tắt xác minh phân vùng (dm-verity/AVB) theo firmware. Cần thông tin firmware cụ thể.
- Máy không lên sau khi reboot: giữ nguyên bản sao lưu, khôi phục phân vùng hệ thống.
