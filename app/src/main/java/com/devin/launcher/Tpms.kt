package com.devin.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock

/**
 * Áp suất lốp (TPMS) từ ứng dụng thứ ba. Xem TPMS_CONNECT.md để biết cách gửi dữ liệu.
 * Giá trị <= 0 hoặc thiếu nghĩa là chưa có cảm biến cho bánh đó.
 */
object Tpms {
    const val ACTION = "com.devin.launcher.action.TPMS"

    /** Nguồn đã chọn: "broadcast" (ứng dụng thứ ba) hoặc "vendor" (ứng dụng nhà sản xuất). */
    fun source(prefs: SharedPreferences): String = prefs.getString("tpmsSource", "broadcast") ?: "broadcast"

    /** Ứng dụng có khả năng là của nhà sản xuất: gói com.syu, "Thông tin xe", hoặc tên liên quan đến lốp. */
    fun vendorCandidates(apps: List<android.content.pm.ResolveInfo>, pm: android.content.pm.PackageManager): List<android.content.pm.ResolveInfo> =
        apps.filter { r ->
            val pkg = r.activityInfo.packageName
            val label = r.loadLabel(pm).toString().lowercase()
            pkg.startsWith("com.syu") || label.contains("thông tin xe") ||
                label.contains("tire") || label.contains("tpms") || label.contains("lốp")
        }

    @Volatile var fl = -1f
    @Volatile var fr = -1f
    @Volatile var rl = -1f
    @Volatile var rr = -1f
    @Volatile var updatedAt = 0L

    /** Số giây kể từ lần nhận dữ liệu cuối; -1 nếu chưa từng nhận. */
    fun ageSec(): Long = if (updatedAt == 0L) -1L else (SystemClock.elapsedRealtime() - updatedAt) / 1000

    /** Đọc extras: fl, fr, rl, rr (bar hoặc psi tùy extra "unit"). */
    fun update(i: Intent) {
        val psi = i.getStringExtra("unit")?.equals("psi", ignoreCase = true) == true
        fun v(k: String): Float {
            if (!i.hasExtra(k)) return -1f
            val x = i.getFloatExtra(k, -1f)
            return when {
                x <= 0f -> -1f
                psi -> x / 14.5038f
                else -> x
            }
        }
        fl = v("fl"); fr = v("fr"); rl = v("rl"); rr = v("rr")
        updatedAt = SystemClock.elapsedRealtime()
    }
}

class TpmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Tpms.ACTION) Tpms.update(intent)
    }
}
