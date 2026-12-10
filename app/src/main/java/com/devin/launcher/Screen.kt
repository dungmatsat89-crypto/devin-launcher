package com.devin.launcher

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.sqrt

/**
 * Chọn vị trí thanh điều hướng theo kích thước màn hình.
 * Màn 12.3" đặt thanh bên trái; 9", 10", 11", 13", 15.7" đặt thanh phía dưới.
 * Đường chéo lấy từ mật độ điểm ảnh của máy; nếu máy báo sai, người dùng chỉnh trong Thiết lập.
 */
object Screen {

    fun diagonalInches(ctx: Context): Double {
        val dm = ctx.resources.displayMetrics
        if (dm.xdpi <= 0f || dm.ydpi <= 0f) return 0.0
        val w = dm.widthPixels / dm.xdpi.toDouble()
        val h = dm.heightPixels / dm.ydpi.toDouble()
        return sqrt(w * w + h * h)
    }

    fun isLeft(ctx: Context, prefs: SharedPreferences): Boolean = when (prefs.getString("navPos", "auto")) {
        "left" -> true
        "bottom" -> false
        else -> diagonalInches(ctx) in 11.9..12.7
    }
}
