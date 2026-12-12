@echo off
chcp 65001 >nul
title DEVIN - cai dat dau xe (khong can root)
set PKG=com.devin.launcher
set STOCK=com.syu.launcher_v3

echo.
echo [1/5] Kiem tra ket noi ADB. Phai thay dong "device" ben duoi.
adb devices
echo.
pause

echo [2/5] Kiem tra DEVIN da duoc cai chua (phai hien duong dan APK).
adb shell pm path %PKG%
echo.
pause

echo [3/5] Tam an launcher goc de DEVIN thanh man hinh chinh (khoi phuc bang restore_stock.bat).
adb shell pm disable-user --user 0 %STOCK%
echo.

echo [4/5] Cap quyen sua cai dat he thong (do sang).
adb shell appops set %PKG% WRITE_SETTINGS allow
echo.

echo [5/5] Cap quyen vi tri.
adb shell pm grant %PKG% android.permission.ACCESS_FINE_LOCATION
adb shell pm grant %PKG% android.permission.ACCESS_COARSE_LOCATION
echo.

echo Kiem tra man hinh chinh hien tai (phai hien com.devin.launcher):
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
echo.
echo Xong. Bam nut Home tren dau xe de kiem tra.
pause
