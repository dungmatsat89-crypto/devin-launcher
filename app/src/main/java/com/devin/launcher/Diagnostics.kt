package com.devin.launcher

import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Tóm tắt trạng thái máy để sao chép gửi người hỗ trợ: quyền, màn hình chính, điện áp, TPMS, widget.
 */
object Diagnostics {

    fun report(ctx: Context, prefs: SharedPreferences): String {
        val sb = StringBuilder()
        val version = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        } catch (e: Exception) {
            "không đọc được"
        }
        sb.append("DEVIN ").append(version).append('\n')
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("Quyền chỉnh âm lượng: ").append(granted(ctx, "android.permission.MODIFY_AUDIO_SETTINGS")).append('\n')
        sb.append("Quyền độ sáng máy: ").append(if (Settings.System.canWrite(ctx)) "có" else "chưa có").append('\n')
        sb.append("Âm lượng luồng nhạc: ").append(NavBar.lastVolumeNote).append('\n')
        sb.append("Màn hình chính: ")
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = ctx.getSystemService(RoleManager::class.java)
            val held = rm != null && rm.isRoleHeld(RoleManager.ROLE_HOME)
            sb.append(if (held) "DEVIN" else "chưa phải DEVIN").append('\n')
        } else {
            sb.append("không kiểm tra được (Android dưới 10)\n")
        }
        val volt = StatusCluster.lastVoltageV
        sb.append("Điện áp máy: ")
        sb.append(if (volt > 0) String.format(java.util.Locale.US, "%.1f V", volt) else "chưa đọc được").append('\n')
        val age = Tpms.ageSec()
        sb.append("Áp suất lốp: ")
        sb.append(if (age < 0) "chưa nhận dữ liệu" else "nhận lần cuối $age giây trước").append('\n')
        sb.append("Nguồn áp suất lốp: ").append(Tpms.source(prefs)).append('\n')
        val providers = AppWidgetManager.getInstance(ctx).installedProviders
        val pkgs = providers.map { it.provider.packageName }.distinct()
        sb.append("Ứng dụng có widget: ").append(pkgs.size).append('\n')
        sb.append("Ghim thanh điều hướng: ").append(prefs.getString("navpins", "")).append('\n')
        return sb.toString()
    }

    private fun granted(ctx: Context, perm: String): String =
        if (ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) "có" else "chưa có"
}
