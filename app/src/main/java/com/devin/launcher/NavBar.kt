package com.devin.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

/**
 * Thanh điều hướng: Quay lại · Màn hình chính · Đa nhiệm · ô ghim nhanh (dấu + để thêm) ·
 * kiểu trang · Tất cả ứng dụng · Âm lượng · đồng hồ.
 * vertical = true: thanh dọc bên trái (màn 12.3"); false: thanh ngang phía dưới.
 */
object NavBar {

    const val MAX_SLOTS = 6

    /** Danh sách ghim nhanh; lần đầu lấy 4 ứng dụng mặc định nếu máy có. */
    fun slotKeys(prefs: SharedPreferences, apps: List<ResolveInfo>): MutableList<String> {
        val saved = prefs.getString("navpins", null)
        if (saved != null) return saved.split(",").filter { it.isNotEmpty() }.toMutableList()
        val defaults = UI.DEFAULT_PINS
            .mapNotNull { pkg -> apps.firstOrNull { it.activityInfo.packageName == pkg } }
            .take(4).map { UI.key(it) }.toMutableList()
        prefs.edit().putString("navpins", defaults.joinToString(",")).apply()
        return defaults
    }

    private fun saveSlots(prefs: SharedPreferences, keys: List<String>) {
        prefs.edit().putString("navpins", keys.joinToString(",")).apply()
    }

    fun build(
        activity: Activity,
        prefs: SharedPreferences,
        apps: () -> List<ResolveInfo>,
        vertical: Boolean,
        onBack: () -> Unit,
        onHome: () -> Unit,
        onAllApps: () -> Unit,
        onChanged: () -> Unit
    ): LinearLayout {
        val ctx = activity
        val dark = UI.isDark(prefs)
        val bar = LinearLayout(ctx).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (vertical) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
            val side = UI.dp(ctx, 16)
            val tb = UI.dp(ctx, 14)
            setPadding(if (vertical) 0 else side, if (vertical) tb else 0, if (vertical) 0 else side, if (vertical) tb else 0)
            background = edgeBg(ctx, dark, vertical)
            elevation = UI.dp(ctx, 10).toFloat()
        }
        val btn = if (vertical) 72 else 66

        bar.addView(navButton(ctx, dark, btn, R.drawable.ic_nav_back, "Quay lại", onBack))
        bar.addView(navButton(ctx, dark, btn, R.drawable.ic_nav_home, "Màn hình chính", onHome))
        bar.addView(navButton(ctx, dark, btn, R.drawable.ic_nav_recents, "Đa nhiệm") { recents(ctx) })
        bar.addView(divider(ctx, dark, vertical))

        // ô ghim nhanh: icon thật hoặc dấu + để thêm ứng dụng
        val slots = LinearLayout(ctx).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val all = apps()
        val keys = slotKeys(prefs, all)
        val infos = keys.mapNotNull { k -> all.firstOrNull { UI.key(it) == k } }
        infos.forEachIndexed { idx, info ->
            slots.addView(slotIcon(ctx, info, vertical, idx, keys, prefs, all, onChanged), slotParams(ctx, vertical))
        }
        for (n in infos.size until MAX_SLOTS) {
            slots.addView(addSlot(ctx, dark, vertical, prefs, all, onChanged), slotParams(ctx, vertical))
        }
        if (vertical) bar.addView(slots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f))
        else bar.addView(slots, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        bar.addView(navButton(ctx, dark, btn, R.drawable.ic_nav_settings, "Thiết lập") { ctx.startActivity(Intent(ctx, SettingsActivity::class.java)) })
        bar.addView(navButton(ctx, dark, btn, R.drawable.ic_nav_all, "Tất cả ứng dụng", onAllApps))
        bar.addView(divider(ctx, dark, vertical))

        bar.addView(volumeGroup(ctx, dark, vertical, btn),
            if (vertical) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            else LinearLayout.LayoutParams(UI.dp(ctx, 380), ViewGroup.LayoutParams.WRAP_CONTENT))

        if (vertical) bar.addView(View(ctx), LinearLayout.LayoutParams(0, 0, 0.5f))
        bar.addView(StatusCluster.build(ctx, dark, vertical),
            if (vertical) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UI.dp(ctx, 8) }
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = UI.dp(ctx, 8) })
        bar.addView(clock(ctx, dark, vertical),
            if (vertical) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = UI.dp(ctx, 8) }
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = UI.dp(ctx, 8) })
        return bar
    }

    private fun slotParams(ctx: Context, vertical: Boolean): LinearLayout.LayoutParams {
        val s = UI.dp(ctx, 58)
        return LinearLayout.LayoutParams(s, s).apply {
            if (vertical) { topMargin = UI.dp(ctx, 4); bottomMargin = UI.dp(ctx, 4) }
            else { leftMargin = UI.dp(ctx, 4); rightMargin = UI.dp(ctx, 4) }
        }
    }

    /** Icon ghim: chạm để mở; nhấn giữ để đổi hoặc bỏ. */
    private fun slotIcon(
        ctx: Context, info: ResolveInfo, vertical: Boolean, idx: Int, keys: MutableList<String>,
        prefs: SharedPreferences, all: List<ResolveInfo>, onChanged: () -> Unit
    ): ImageView = ImageView(ctx).apply {
        setImageDrawable(info.loadIcon(ctx.packageManager))
        setOnClickListener { UI.launch(ctx, info) }
        setOnLongClickListener {
            AlertDialog.Builder(ctx)
                .setTitle(info.loadLabel(ctx.packageManager))
                .setItems(arrayOf<CharSequence>("Đổi ứng dụng", "Bỏ khỏi thanh")) { _, which ->
                    if (which == 0) {
                        AppPicker.show(ctx, all, "Chọn ứng dụng thay thế") { picked ->
                            val k = UI.key(picked)
                            if (keys.contains(k)) Toast.makeText(ctx, "Ứng dụng đã có trên thanh", Toast.LENGTH_SHORT).show()
                            else { keys[idx] = k; saveSlots(prefs, keys); onChanged() }
                        }
                    } else {
                        keys.removeAt(idx); saveSlots(prefs, keys); onChanged()
                    }
                }
                .show()
            true
        }
        UI.pressable(this)
    }

    /** Ô trống hiện dấu +: chạm để chọn ứng dụng ghim vào thanh. */
    private fun addSlot(
        ctx: Context, dark: Boolean, vertical: Boolean, prefs: SharedPreferences,
        all: List<ResolveInfo>, onChanged: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = "+"
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        setTextColor(UI.mutedColor(dark))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke(UI.dp(ctx, 2), UI.mutedColor(dark), UI.dp(ctx, 8).toFloat(), UI.dp(ctx, 6).toFloat())
            setColor(Color.TRANSPARENT)
        }
        setOnClickListener {
            val keys = slotKeys(prefs, all)
            AppPicker.show(ctx, all, "Ghim ứng dụng vào thanh") { picked ->
                val k = UI.key(picked)
                if (keys.contains(k)) Toast.makeText(ctx, "Ứng dụng đã có trên thanh", Toast.LENGTH_SHORT).show()
                else if (keys.size >= MAX_SLOTS) Toast.makeText(ctx, "Thanh chỉ ghim tối đa $MAX_SLOTS ứng dụng", Toast.LENGTH_SHORT).show()
                else { keys.add(k); saveSlots(prefs, keys); onChanged() }
            }
        }
        UI.pressable(this)
    }

    private fun edgeBg(ctx: Context, dark: Boolean, vertical: Boolean): GradientDrawable {
        val r = UI.dp(ctx, 28).toFloat()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = if (vertical) floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f) else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            orientation = GradientDrawable.Orientation.TL_BR
            colors = if (dark) intArrayOf(Color.argb(245, 30, 42, 62), Color.argb(235, 12, 18, 28))
            else intArrayOf(Color.argb(250, 255, 255, 255), Color.argb(232, 228, 238, 255))
        }
    }

    private fun navButtonAnchor(ctx: Context, dark: Boolean, dpSize: Int, res: Int, desc: String, action: (View) -> Unit): ImageButton =
        ImageButton(ctx).apply {
            setImageResource(res)
            contentDescription = desc
            background = UI.ripple(ctx, 22)
            setColorFilter(UI.textColor(dark))
            val p = UI.dp(ctx, 15)
            setPadding(p, p, p, p)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { action(it) }
            UI.pressable(this)
            layoutParams = LinearLayout.LayoutParams(UI.dp(ctx, dpSize), UI.dp(ctx, dpSize))
        }

    private fun navButton(ctx: Context, dark: Boolean, dpSize: Int, res: Int, desc: String, action: () -> Unit): ImageButton =
        navButtonAnchor(ctx, dark, dpSize, res, desc) { _ -> action() }

    private fun divider(ctx: Context, dark: Boolean, vertical: Boolean): View = View(ctx).apply {
        setBackgroundColor(if (dark) Color.argb(40, 255, 255, 255) else Color.argb(40, 20, 30, 50))
        layoutParams = if (vertical) {
            LinearLayout.LayoutParams(UI.dp(ctx, 44), UI.dp(ctx, 2)).apply { topMargin = UI.dp(ctx, 8); bottomMargin = UI.dp(ctx, 8) }
        } else {
            LinearLayout.LayoutParams(UI.dp(ctx, 2), UI.dp(ctx, 44)).apply { leftMargin = UI.dp(ctx, 8); rightMargin = UI.dp(ctx, 8) }
        }
    }

    /** Đặt âm lượng; báo lỗi nếu thiếu quyền thay vì im lặng. */
    private fun safeSet(ctx: Context, am: AudioManager, stream: Int, v: Int) {
        try {
            am.setStreamVolume(stream, v, 0)
        } catch (e: SecurityException) {
            Toast.makeText(ctx, "Thiếu quyền chỉnh âm lượng (MODIFY_AUDIO_SETTINGS)", Toast.LENGTH_LONG).show()
        }
    }

    private fun volumeGroup(ctx: Context, dark: Boolean, vertical: Boolean, btn: Int): LinearLayout {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val maxVol = am.getStreamMaxVolume(stream)
        val box = LinearLayout(ctx).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val label = TextView(ctx).apply {
            text = am.getStreamVolume(stream).toString()
            setTextColor(UI.textColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
        }
        val seek: SeekBar? = if (vertical) null else SeekBar(ctx)
        seek?.max = maxVol
        seek?.progress = am.getStreamVolume(stream)
        seek?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) { safeSet(ctx, am, stream, p); label.text = p.toString() }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        fun sync() {
            val v = am.getStreamVolume(stream)
            label.text = v.toString()
            seek?.progress = v
        }
        fun setVol(v: Int) { safeSet(ctx, am, stream, v.coerceIn(0, maxVol)); sync() }

        val up = navButton(ctx, dark, btn, R.drawable.ic_nav_vol_up, "Tăng âm lượng") { setVol(am.getStreamVolume(stream) + 1) }
        val down = navButton(ctx, dark, btn, R.drawable.ic_nav_vol_down, "Giảm âm lượng") { setVol(am.getStreamVolume(stream) - 1) }
        val mute = navButton(ctx, dark, btn, R.drawable.ic_nav_volume, "Tắt tiếng") {}
        mute.setOnClickListener {
            am.adjustStreamVolume(stream, AudioManager.ADJUST_TOGGLE_MUTE, 0)
            mute.setImageResource(if (am.isStreamMute(stream)) R.drawable.ic_nav_mute else R.drawable.ic_nav_volume)
            sync()
        }

        if (vertical) {
            box.addView(up); box.addView(label); box.addView(down); box.addView(mute)
        } else {
            box.addView(down, LinearLayout.LayoutParams(UI.dp(ctx, btn), UI.dp(ctx, btn)))
            box.addView(seek!!, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UI.dp(ctx, 6); rightMargin = UI.dp(ctx, 6)
            })
            box.addView(up)
            box.addView(mute)
            label.setSingleLine(true)
            label.minWidth = UI.dp(ctx, 40)
            box.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = UI.dp(ctx, 4) })
        }
        return box
    }

    private fun clock(ctx: Context, dark: Boolean, vertical: Boolean): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        addView(TextClock(ctx).apply {
            format12Hour = "HH:mm"; format24Hour = "HH:mm"
            setTextColor(UI.textColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (vertical) 20f else 26f)
            gravity = Gravity.CENTER
        })
        addView(TextClock(ctx).apply {
            format12Hour = "EEEE, dd/MM/yyyy"; format24Hour = "EEEE, dd/MM/yyyy"
            setTextColor(UI.mutedColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (vertical) 11f else 13f)
            gravity = Gravity.CENTER
        })
    }

    /** Đa nhiệm cần dịch vụ Trợ năng; nếu chưa bật thì báo cho người dùng biết cách bật. */
    private fun recents(ctx: Context) {
        val svc = DevinAccessibility.instance
        if (svc != null) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        else Toast.makeText(ctx, "Bật DEVIN trong Cài đặt > Trợ năng để dùng Đa nhiệm", Toast.LENGTH_LONG).show()
    }
}
