package com.devin.launcher

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.PopupMenu
import android.widget.Toast
import android.net.Uri
import android.provider.Settings

/** Màu, kích thước và thành phần giao diện dùng chung cho màn hình chính và danh sách ứng dụng. */
object UI {
    val ACCENT: Int = Color.parseColor("#2563FF")
    val ACCENT2: Int = Color.parseColor("#22D3EE")
    val GREEN: Int = Color.parseColor("#2ECC71")

    val DEFAULT_PINS = listOf(
        "com.syu.camera360", "com.syu.carlink", "com.syu.bt", "com.syu.carradio",
        "com.syu.eq", "com.syu.filemanager", "com.google.android.apps.maps",
        "com.autonavi.amapauto", "com.android.settings"
    )
    const val MAX_PINS = 6

    /** Kích thước tính theo chuẩn 1920 px chiều ngang, giữ đúng tỉ lệ trên mọi màn hình. */
    fun scale(ctx: Context): Float = ctx.resources.displayMetrics.widthPixels / 1920f
    fun dp(ctx: Context, v: Int): Int = (v * scale(ctx)).toInt()

    /** Chế độ ngày/đêm: đêm = tối, ngày = sáng, tự động = tối từ 19h đến 6h. */
    fun isDark(prefs: SharedPreferences): Boolean = when (prefs.getString("themeMode", "auto")) {
        "night" -> true
        "day" -> false
        else -> java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY).let { it >= 19 || it < 6 }
    }
    fun textColor(dark: Boolean): Int = if (dark) Color.parseColor("#EEF3F8") else Color.parseColor("#1C2431")
    fun mutedColor(dark: Boolean): Int = if (dark) Color.parseColor("#8FA0B5") else Color.parseColor("#6B7689")

    /** Thẻ bo góc, nền gradient nhẹ, đổi theo chủ đề sáng/tối. */
    fun card(ctx: Context, radius: Int, dark: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, radius).toFloat()
        orientation = GradientDrawable.Orientation.TL_BR
        colors = if (dark) intArrayOf(Color.argb(235, 30, 42, 62), Color.argb(225, 12, 18, 28))
        else intArrayOf(Color.argb(246, 255, 255, 255), Color.argb(222, 228, 238, 255))
    }

    /** Nút dẫn đường nổi bật: gradient xanh dương sang xanh ngọc. */
    fun navBig(ctx: Context): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(ctx, 30).toFloat()
        orientation = GradientDrawable.Orientation.TL_BR
        colors = intArrayOf(ACCENT, ACCENT2)
    }

    fun ripple(ctx: Context, radius: Int): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(Color.argb(80, 37, 99, 255)), null,
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radius).toFloat()
            setColor(Color.WHITE)
        }
    )

    /** Thu nhỏ khi chạm, nảy nhẹ khi thả. Không chặn sự kiện nhấn. */
    fun pressable(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                MotionEvent.ACTION_UP -> view.animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(OvershootInterpolator(2.2f)).start()
                MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            false
        }
    }

    fun key(i: ResolveInfo): String = i.activityInfo.packageName + "/" + i.activityInfo.name

    fun loadApps(ctx: Context): List<ResolveInfo> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
    }

    fun launch(ctx: Context, info: ResolveInfo) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        } catch (e: Exception) {
            Toast.makeText(ctx, "Không mở được ứng dụng", Toast.LENGTH_SHORT).show()
        }
    }

    fun pinnedKeys(prefs: SharedPreferences, apps: List<ResolveInfo>): MutableList<String> {
        val saved = prefs.getString("pins", null)
        if (saved != null) return saved.split(",").filter { it.isNotEmpty() }.toMutableList()
        val defaults = DEFAULT_PINS
            .mapNotNull { pkg -> apps.firstOrNull { it.activityInfo.packageName == pkg } }
            .take(MAX_PINS).map { key(it) }.toMutableList()
        if (apps.isNotEmpty()) savePins(prefs, defaults)
        return defaults
    }

    fun pinnedInfos(prefs: SharedPreferences, apps: List<ResolveInfo>): List<ResolveInfo> =
        pinnedKeys(prefs, apps).mapNotNull { k -> apps.firstOrNull { key(it) == k } }

    fun savePins(prefs: SharedPreferences, pins: List<String>) {
        prefs.edit().putString("pins", pins.joinToString(",")).apply()
    }

    fun togglePin(ctx: Context, prefs: SharedPreferences, apps: List<ResolveInfo>, info: ResolveInfo): Boolean {
        val k = key(info)
        val name = info.loadLabel(ctx.packageManager).toString()
        val pins = pinnedKeys(prefs, apps)
        if (pins.contains(k)) {
            pins.remove(k)
            Toast.makeText(ctx, "Đã bỏ ghim $name", Toast.LENGTH_SHORT).show()
        } else {
            if (pins.size >= MAX_PINS) {
                Toast.makeText(ctx, "Chỉ ghim tối đa $MAX_PINS ứng dụng", Toast.LENGTH_SHORT).show()
                return false
            }
            pins.add(k)
            Toast.makeText(ctx, "Đã ghim $name", Toast.LENGTH_SHORT).show()
        }
        savePins(prefs, pins)
        return true
    }

    /** Một ô ứng dụng: icon thật của app + tên, đổi màu chữ theo chủ đề. */
    fun tile(
        ctx: Context,
        info: ResolveInfo,
        textSp: Float,
        iconDp: Int,
        dark: Boolean,
        onTap: (ResolveInfo) -> Unit,
        onLong: (ResolveInfo, View) -> Unit
    ): LinearLayout {
        val icon = ImageView(ctx).apply { setImageDrawable(info.loadIcon(ctx.packageManager)) }
        val label = TextView(ctx).apply {
            text = info.loadLabel(ctx.packageManager)
            setTextColor(textColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 6), dp(ctx, 12), dp(ctx, 6), dp(ctx, 12))
            background = ripple(ctx, 26)
            addView(icon, LinearLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp)))
            addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(ctx, 10)
            })
            pressable(this)
            setOnClickListener { onTap(info) }
            setOnLongClickListener { onLong(info, this); true }
        }
    }

    fun defaultPinKeys(apps: List<ResolveInfo>): List<String> = DEFAULT_PINS
        .mapNotNull { pkg -> apps.firstOrNull { it.activityInfo.packageName == pkg } }
        .take(MAX_PINS).map { key(it) }

    /** Dời một ứng dụng ghim lên (delta = -1) hoặc xuống (delta = 1) trong thanh. */
    fun movePin(prefs: SharedPreferences, apps: List<ResolveInfo>, info: ResolveInfo, delta: Int) {
        val pins = pinnedKeys(prefs, apps)
        val from = pins.indexOf(key(info))
        if (from < 0) return
        val to = (from + delta).coerceIn(0, pins.size - 1)
        if (to == from) return
        val moved = pins.removeAt(from)
        pins.add(to, moved)
        savePins(prefs, pins)
    }

    /** Menu giữ-để-chọn: ghim/bỏ ghim, đưa lên/xuống, mở và xem thông tin ứng dụng. */
    fun showMenu(
        ctx: Context,
        anchor: View,
        info: ResolveInfo,
        prefs: SharedPreferences,
        apps: List<ResolveInfo>,
        onChanged: () -> Unit
    ) {
        val pinned = pinnedKeys(prefs, apps).contains(key(info))
        val popup = PopupMenu(ctx, anchor)
        val m = popup.menu
        m.add(0, 1, 0, if (pinned) "Bỏ ghim" else "Ghim vào thanh")
        if (pinned) {
            m.add(0, 2, 1, "Đưa lên trước")
            m.add(0, 3, 2, "Đưa xuống sau")
        }
        m.add(0, 4, 3, "Mở ứng dụng")
        m.add(0, 5, 4, "Thông tin ứng dụng")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> { togglePin(ctx, prefs, apps, info); onChanged() }
                2 -> { movePin(prefs, apps, info, -1); onChanged() }
                3 -> { movePin(prefs, apps, info, 1); onChanged() }
                4 -> launch(ctx, info)
                5 -> try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + info.activityInfo.packageName))
                    )
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Không mở được thông tin ứng dụng", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }
        popup.show()
    }
}
