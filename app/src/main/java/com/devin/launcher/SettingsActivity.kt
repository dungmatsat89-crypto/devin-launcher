package com.devin.launcher

import android.app.Activity
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.app.AlertDialog
import android.app.role.RoleManager
import android.os.Build
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Thiết lập DEVIN: mở từ bảng điều khiển nhanh. Các tùy chọn giống bản cũ, tách khỏi màn hình chính. */
class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private val matchP = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrapC = ViewGroup.LayoutParams.WRAP_CONTENT
    private val dark: Boolean get() = UI.isDark(prefs)
    private fun dp(v: Int) = UI.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("devin", MODE_PRIVATE)
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(Color.parseColor("#131A24"), Color.parseColor("#080B10"))
                else intArrayOf(Color.parseColor("#F8FAFD"), Color.parseColor("#E4EBF5")))
        }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(96), dp(40), dp(96), dp(60))
        }

        col.addView(Button(this).apply {
            text = "‹  Quay lại"
            setTextColor(UI.textColor(dark))
            background = pill(22)
            setOnClickListener { finish() }
            UI.pressable(this)
        }, LinearLayout.LayoutParams(dp(200), dp(60)))
        col.addView(title("Thiết lập DEVIN"), LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(18); bottomMargin = dp(14) })

        col.addView(TextView(this).apply {
            val v = StatusCluster.lastVoltageV
            text = if (v > 0) String.format(java.util.Locale.US, "Điện áp máy đọc được: %.1f V (pin thiết bị)", v)
            else "Điện áp máy: chưa đọc được (máy không báo số đo pin)"
            setTextColor(UI.mutedColor(dark))
            textSize = 16f
        }, LinearLayout.LayoutParams(matchP, wrapC).apply { bottomMargin = dp(12) })
        col.addView(stepper("Cỡ chữ", { "${prefs.getFloat("textSp", 24f).toInt()} sp" },
            { prefs.edit().putFloat("textSp", (prefs.getFloat("textSp", 24f) - 2f).coerceAtLeast(14f)).apply() },
            { prefs.edit().putFloat("textSp", (prefs.getFloat("textSp", 24f) + 2f).coerceAtMost(36f)).apply() }), rowLp())
        col.addView(stepper("Cỡ icon", { "${prefs.getInt("iconDp", 90)} dp" },
            { prefs.edit().putInt("iconDp", (prefs.getInt("iconDp", 90) - 8).coerceAtLeast(48)).apply() },
            { prefs.edit().putInt("iconDp", (prefs.getInt("iconDp", 90) + 8).coerceAtMost(128)).apply() }), rowLp())

        col.addView(choice("Chế độ hiển thị",
            listOf("auto" to "Tự động", "day" to "Ngày", "night" to "Đêm"),
            { prefs.getString("themeMode", "auto") ?: "auto" }) { prefs.edit().putString("themeMode", it).apply() }, rowLp())

        col.addView(choice("Vị trí thanh điều hướng",
            listOf("auto" to "Tự động", "bottom" to "Dưới", "left" to "Trái"),
            { prefs.getString("navPos", "auto") ?: "auto" }) { prefs.edit().putString("navPos", it).apply() }, rowLp())

        col.addView(toggle("Hiệu ứng chuyển động", prefs.getBoolean("fx", true)) {
            prefs.edit().putBoolean("fx", it).apply()
        }, rowLp())

        col.addView(choice("Kết nối áp suất lốp",
            listOf("broadcast" to "Ứng dụng thứ ba", "vendor" to "Nhà sản xuất"),
            { Tpms.source(prefs) }) { prefs.edit().putString("tpmsSource", it).apply() }, rowLp())
        col.addView(action("Chọn ứng dụng của nhà sản xuất") {
            val all = UI.loadApps(this)
            val cands = Tpms.vendorCandidates(all, packageManager)
            if (cands.isEmpty()) {
                Toast.makeText(this, "Không tìm thấy ứng dụng của nhà sản xuất trên máy", Toast.LENGTH_LONG).show()
            } else {
                AppPicker.show(this, cands, "Ứng dụng nhà sản xuất") { info ->
                    prefs.edit().putString("tpmsVendor", info.activityInfo.packageName).apply()
                    Toast.makeText(this, "Đã chọn: " + info.loadLabel(packageManager), Toast.LENGTH_SHORT).show()
                }
            }
        }, rowLp())
        col.addView(action("Mở ứng dụng nhà sản xuất đã chọn") {
            val pkg = prefs.getString("tpmsVendor", null)
            val launch = pkg?.let { packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) startActivity(launch)
            else Toast.makeText(this, "Chưa chọn ứng dụng nhà sản xuất", Toast.LENGTH_SHORT).show()
        }, rowLp())
        col.addView(action("Đặt DEVIN làm màn hình chính") {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                when {
                    rm == null || !rm.isRoleAvailable(RoleManager.ROLE_HOME) ->
                        Toast.makeText(this, "Máy không cho chọn màn hình chính. Dùng ADB (xem TPMS_CONNECT.md)", Toast.LENGTH_LONG).show()
                    rm.isRoleHeld(RoleManager.ROLE_HOME) ->
                        Toast.makeText(this, "DEVIN đã là màn hình chính", Toast.LENGTH_SHORT).show()
                    else -> startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 77)
                }
            } else {
                Toast.makeText(this, "Cần Android 10 trở lên. Dùng ADB (xem TPMS_CONNECT.md)", Toast.LENGTH_LONG).show()
            }
        }, rowLp())
        col.addView(action("Chẩn đoán (để sao chép gửi người hỗ trợ)") {
            val text = Diagnostics.report(this, prefs)
            AlertDialog.Builder(this)
                .setTitle("Chẩn đoán DEVIN")
                .setMessage(text)
                .setPositiveButton("Sao chép") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("DEVIN", text))
                    Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Đóng", null)
                .show()
        }, rowLp())
        col.addView(action("Đặt lại ghim mặc định") {
            prefs.edit().remove("navpins").apply()
            UI.savePins(prefs, UI.defaultPinKeys(UI.loadApps(this)))
            Toast.makeText(this, "Đã đặt lại ghim mặc định", Toast.LENGTH_SHORT).show()
        }, rowLp())
        col.addView(action("Cho phép điều chỉnh độ sáng hệ thống") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }, rowLp())
        col.addView(action("Bật Quay lại & Đa nhiệm (Trợ năng)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, rowLp())
        col.addView(action("Cấp quyền đọc nhạc") {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            catch (e: Exception) { Toast.makeText(this, "Máy không có màn hình cấp quyền này", Toast.LENGTH_LONG).show() }
        }, rowLp())

        scroll.addView(col, LinearLayout.LayoutParams(matchP, wrapC))
        root.addView(scroll, FrameLayout.LayoutParams(matchP, matchP))
        setContentView(root)
    }

    private fun rowLp() = LinearLayout.LayoutParams(matchP, wrapC).apply { bottomMargin = dp(12) }

    private fun pill(radius: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(Color.argb(40, 120, 135, 155))
    }

    private fun title(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(UI.textColor(dark))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun rowBase(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(18), dp(12), dp(14), dp(12))
        background = pill(22)
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(UI.textColor(dark))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
    }

    private fun small(text: String, width: Int = 60, selected: Boolean = false, action: () -> Unit) = Button(this).apply {
        this.text = text
        setTextColor(if (selected) Color.WHITE else UI.textColor(dark))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(26).toFloat()
            setColor(if (selected) UI.ACCENT else Color.argb(50, 120, 135, 155))
        }
        setOnClickListener { action() }
        UI.pressable(this)
        layoutParams = LinearLayout.LayoutParams(dp(width), dp(52)).apply { leftMargin = dp(8) }
    }

    private fun stepper(name: String, value: () -> String, minus: () -> Unit, plus: () -> Unit): LinearLayout {
        val v = TextView(this).apply {
            text = value()
            setTextColor(UI.mutedColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(0, 0, dp(14), 0)
        }
        val row = rowBase()
        row.addView(label(name), LinearLayout.LayoutParams(0, wrapC, 1f))
        row.addView(v)
        row.addView(small("−") { minus(); v.text = value() })
        row.addView(small("+") { plus(); v.text = value() })
        return row
    }

    private fun choice(name: String, options: List<Pair<String, String>>, current: () -> String, pick: (String) -> Unit): LinearLayout {
        val row = rowBase()
        row.addView(label(name), LinearLayout.LayoutParams(0, wrapC, 1f))
        val buttons = mutableListOf<Pair<String, Button>>()
        options.forEach { (key, text) ->
            val b = small(text, 110, key == current()) {
                pick(key)
                buttons.forEach { (k, btn) ->
                    btn.setTextColor(if (k == key) Color.WHITE else UI.textColor(dark))
                    btn.background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(26).toFloat()
                        setColor(if (k == key) UI.ACCENT else Color.argb(50, 120, 135, 155))
                    }
                }
            }
            buttons.add(key to b)
            row.addView(b)
        }
        return row
    }

    private fun toggle(name: String, on: Boolean, change: (Boolean) -> Unit): LinearLayout {
        val row = rowBase()
        row.addView(label(name), LinearLayout.LayoutParams(0, wrapC, 1f))
        var state = on
        val b = small(if (on) "Bật" else "Tắt", 110, on) {}
        b.setOnClickListener {
            state = !state
            change(state)
            b.text = if (state) "Bật" else "Tắt"
        }
        row.addView(b)
        return row
    }

    private fun action(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        setTextColor(UI.textColor(dark))
        textSize = 18f
        background = pill(22)
        setOnClickListener { onClick() }
        UI.pressable(this)
    }
}
