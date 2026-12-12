#!/usr/bin/env bash
# Đưa DEVIN vào /system của đầu xe: đặt làm ứng dụng hệ thống (priv-app) và gỡ launcher gốc khỏi /system.
# Cần: đầu xe có root (adb root) và remount được /system. Luôn sao lưu trước khi ghi.
#
# Dùng:
#   ./install_factory.sh <APK_DEVIN> <ĐƯỜNG_DẪN_APK_LAUNCHER_GỐC_TRÊN_MÁY>
# Ví dụ:
#   ./install_factory.sh ../app-debug.apk /system/priv-app/Launcher/Launcher.apk
# (đường dẫn launcher gốc lấy bằng: adb shell pm path com.syu.launcher_v3)
set -euo pipefail

DEVIN_APK="${1:?Thiếu APK DEVIN}"
STOCK_APK="${2:?Thiếu đường dẫn APK launcher gốc trên máy}"
PERMS_XML="$(dirname "$0")/etc/permissions/privapp-permissions-com.devin.launcher.xml"
[ -f "$DEVIN_APK" ] || { echo "Không thấy file APK: $DEVIN_APK"; exit 1; }
[ -f "$PERMS_XML" ] || { echo "Không thấy file quyền: $PERMS_XML"; exit 1; }

BACKUP_DIR="backup_$(date +%Y%m%d_%H%M%S)"
mkdir -p "$BACKUP_DIR"

echo "[1/7] Kiểm tra kết nối ADB"
adb get-state >/dev/null

echo "[2/7] Bật root và remount /system"
adb root
adb wait-for-device
if ! adb remount; then
  echo "remount thất bại. Firmware này cần tắt xác minh phân vùng trước. Dừng, chưa ghi gì."
  exit 1
fi

echo "[3/7] Sao lưu launcher gốc vào $BACKUP_DIR"
adb pull "$STOCK_APK" "$BACKUP_DIR/"
if [ ! -s "$BACKUP_DIR/$(basename "$STOCK_APK")" ]; then
  echo "Sao lưu thất bại (file rỗng). Dừng, chưa ghi gì."
  exit 1
fi

echo "[4/7] Đặt DEVIN vào /system/priv-app/DEVIN"
adb shell mkdir -p /system/priv-app/DEVIN
adb push "$DEVIN_APK" /system/priv-app/DEVIN/DEVIN.apk
adb shell chmod 644 /system/priv-app/DEVIN/DEVIN.apk

echo "[5/7] Cài file quyền đặc quyền"
adb push "$PERMS_XML" /system/etc/permissions/privapp-permissions-com.devin.launcher.xml
adb shell chmod 644 /system/etc/permissions/privapp-permissions-com.devin.launcher.xml

echo "[6/7] Gỡ APK launcher gốc khỏi /system (bản sao đã có trong $BACKUP_DIR)"
adb shell rm "$STOCK_APK"

echo "[7/7] Khởi động lại và kiểm tra"
adb reboot
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
  sleep 2
done
echo "DEVIN đã cài trong /system:"
adb shell pm path com.devin.launcher
echo "Màn hình chính hiện tại:"
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
echo
echo "Hoàn tất bước ghi. Kiểm tra thủ công: bấm Home trên đầu xe."
echo "Khôi phục: adb root; adb remount; adb push $BACKUP_DIR/$(basename "$STOCK_APK") $STOCK_APK; adb reboot"
