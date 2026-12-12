# Kết nối áp suất lốp (TPMS) với DEVIN

DEVIN hiển thị áp suất 4 bánh từ một **broadcast** do ứng dụng khác gửi.
Không có dữ liệu thì ô hiển thị "--".

## Thông số

| Thành phần | Giá trị |
|---|---|
| Action | `com.devin.launcher.action.TPMS` |
| `fl` | áp suất bánh trước trái (số thực) |
| `fr` | áp suất bánh trước phải |
| `rl` | áp suất bánh sau trái |
| `rr` | áp suất bánh sau phải |
| `unit` | (tùy chọn) `bar` (mặc định) hoặc `psi` |

Giá trị `0` hoặc thiếu nghĩa là không có cảm biến cho bánh đó.

## Ví dụ gửi từ ứng dụng Android (Kotlin)

```kotlin
val i = Intent("com.devin.launcher.action.TPMS")
    .setPackage("com.devin.launcher")      // gửi đích danh (Android 8+ yêu cầu với receiver động)
    .putExtra("fl", 2.4f)
    .putExtra("fr", 2.3f)
    .putExtra("rl", 2.2f)
    .putExtra("rr", 2.5f)
    .putExtra("unit", "bar")
sendBroadcast(i)
```

Nên gửi lại khoảng 5–10 giây một lần. DEVIN coi dữ liệu cũ hơn 30 giây là "cũ".

## Kiểm thử bằng ADB (máy tính kết nối đầu xe)

```
adb shell am broadcast -a com.devin.launcher.action.TPMS -p com.devin.launcher \
  --ef fl 2.4 --ef fr 2.3 --ef rl 2.2 --ef rr 2.5 --es unit bar
```

## Màu cảnh báo

- Dưới 1,9 bar: đỏ (thấp)
- 2,0 – 3,2 bar: màu bình thường
- Trên 3,2 bar: hổ phách (cao)

## Lưu ý

- Broadcast không có xác thực: mọi ứng dụng gửi đúng action đều có thể cập nhật số liệu.
- DEVIN không đọc dữ liệu CAN của hãng. Nếu đầu xe có dịch vụ TPMS riêng, cần một ứng dụng trung gian đọc dịch vụ đó rồi gửi broadcast này.

## Đặt DEVIN làm màn hình chính

1. Trong DEVIN: **Thiết lập > Đặt DEVIN làm màn hình chính** (Android 10 trở lên). Hộp thoại hệ thống sẽ hỏi.
2. Nếu hộp thoại không hiện, dùng ADB (cần bật gỡ lỗi USB):

```
adb shell cmd package set-home-activity com.devin.launcher/.MainActivity
```

Firmware của một số đầu xe gắn cứng nút Home với launcher gốc, khi đó cần bước ADB.
