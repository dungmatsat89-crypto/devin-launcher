package com.devin.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.text.Normalizer
import kotlin.math.abs

/**
 * Danh sách ứng dụng: số cột, số hàng và cỡ icon chỉnh được ("Hiển thị").
 * Tab "Đã ghim" dùng cùng danh sách với thanh điều hướng. Có tìm kiếm không dấu và bàn phím riêng.
 */
class AppsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private var apps: List<ResolveInfo> = emptyList()
    private var tab = 0
    private var page = 0
    private var query = ""
    private val pageViews = mutableListOf<LinearLayout>()
    private lateinit var pagesHost: FrameLayout
    private lateinit var pips: LinearLayout
    private lateinit var tabAll: TextView
    private lateinit var tabPinned: TextView
    private lateinit var search: EditText
    private lateinit var keyboard: OnScreenKeyboard
    private lateinit var navHost: FrameLayout

    private val matchP = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrapC = ViewGroup.LayoutParams.WRAP_CONTENT
    private val dark: Boolean get() = UI.isDark(prefs)
    private val leftNav: Boolean get() = Screen.isLeft(this, prefs)
    private fun dp(v: Int) = UI.dp(this, v)
    /** Bố cục lưới (cột × hàng) người dùng chọn. */
    private val layoutChoices = listOf(5 to 6, 5 to 8, 4 to 6, 4 to 8, 8 to 8)
    private val layoutIdx: Int get() = prefs.getInt("gridLayout", 0).coerceIn(0, layoutChoices.size - 1)
    private val cols: Int get() = layoutChoices[layoutIdx].first
    private val rows: Int get() = layoutChoices[layoutIdx].second
    /** Cỡ icon theo chiều cao khả dụng để lưới vừa màn hình. */
    private val iconDp: Int get() {
        val usablePx = resources.displayMetrics.heightPixels - UI.dp(this, 330)
        val rowPx = usablePx / rows.coerceAtLeast(1)
        return ((rowPx * 0.46f) / resources.displayMetrics.density).toInt().coerceIn(40, 110)
    }
    private val labelSp: Float get() = (iconDp * 0.27f).coerceIn(12f, 24f)
    private val leftPad: Int get() = if (leftNav) dp(104) + dp(28) else dp(40)

    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                if (abs(vx) > abs(vy) * 1.5f && abs(vx) > 500f) {
                    goTo(if (vx < 0) page + 1 else page - 1)
                    return true
                }
                return false
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("devin", MODE_PRIVATE)

        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(Color.parseColor("#131A24"), Color.parseColor("#080B10"))
                else intArrayOf(Color.parseColor("#F8FAFD"), Color.parseColor("#E4EBF5")))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(leftPad, dp(28), dp(40), if (leftNav) dp(40) else dp(104))
        }
        col.addView(buildHeader(), LinearLayout.LayoutParams(matchP, wrapC))

        pagesHost = FrameLayout(this).apply { clipChildren = true }
        col.addView(pagesHost, LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(16) })

        keyboard = OnScreenKeyboard(
            this, dark, keyboardWidth(),
            onText = { search.append(it) },
            onBackspace = {
                val t = search.text.toString()
                if (t.isNotEmpty()) search.setText(t.dropLast(1))
                search.setSelection(search.text.length)
            },
            onClear = { search.setText("") },
            onDone = { showKeyboard(false); search.clearFocus() }
        )
        keyboard.visibility = View.GONE
        val kbWrap = FrameLayout(this)
        kbWrap.addView(keyboard, FrameLayout.LayoutParams(keyboardWidth(), wrapC, Gravity.CENTER_HORIZONTAL))
        col.addView(kbWrap, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(12) })

        pips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        col.addView(pips, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(12) })
        root.addView(col, FrameLayout.LayoutParams(matchP, matchP))

        navHost = FrameLayout(this)
        root.addView(navHost, if (leftNav) FrameLayout.LayoutParams(dp(104), matchP, Gravity.START)
        else FrameLayout.LayoutParams(matchP, dp(88), Gravity.BOTTOM))
        setContentView(root)

        apps = UI.loadApps(this)
        refreshNav()
        select(0)
    }

    override fun onResume() {
        super.onResume()
        val fresh = UI.loadApps(this)
        if (fresh.map { UI.key(it) } != apps.map { UI.key(it) }) {
            apps = fresh
            build()
            refreshNav()
        }
    }

    private fun buildHeader(): LinearLayout {
        val h = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        h.addView(Button(this).apply {
            text = "‹ Quay lại"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(UI.textColor(dark))
            minimumHeight = dp(60)
            background = pill(22, 40)
            setOnClickListener { finish() }
            UI.pressable(this)
        }, LinearLayout.LayoutParams(wrapC, wrapC).apply { rightMargin = dp(16) })
        tabAll = tabView("Tất cả ứng dụng") { select(0) }
        tabPinned = tabView("Đã ghim") { select(1) }
        h.addView(tabAll, LinearLayout.LayoutParams(wrapC, wrapC).apply { rightMargin = dp(8) })
        h.addView(tabPinned, LinearLayout.LayoutParams(wrapC, wrapC))
        h.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        h.addView(Button(this).apply {
            text = "Hiển thị"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(UI.textColor(dark))
            minimumHeight = dp(60)
            background = pill(22, 40)
            setOnClickListener { showDensity() }
            UI.pressable(this)
        }, LinearLayout.LayoutParams(wrapC, wrapC).apply { rightMargin = dp(12) })
        search = EditText(this).apply {
            hint = "Tìm ứng dụng"
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(UI.textColor(dark))
            setHintTextColor(UI.mutedColor(dark))
            setPadding(dp(22), dp(12), dp(22), dp(12))
            background = pill(30, 40)
            setShowSoftInputOnFocus(false)
            setOnClickListener { showKeyboard(true) }
            setOnFocusChangeListener { _, has -> showKeyboard(has) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = normalize(s?.toString()?.trim() ?: "")
                    page = 0
                    build()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        h.addView(search, LinearLayout.LayoutParams(dp(300), wrapC))
        return h
    }

    private fun showDensity() {
        val labels = Array<CharSequence>(layoutChoices.size) { i -> "${layoutChoices[i].first} × ${layoutChoices[i].second}" }
        AlertDialog.Builder(this)
            .setTitle("Hiển thị ứng dụng (cột × hàng)")
            .setSingleChoiceItems(labels, layoutIdx) { dialog, which ->
                prefs.edit().putInt("gridLayout", which).apply()
                page = 0
                build()
                dialog.dismiss()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun densityLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(UI.textColor(dark))
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun listen(sb: SeekBar, action: (Int) -> Unit) {
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) action(p) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    private fun refreshNav() {
        navHost.removeAllViews()
        navHost.addView(NavBar.build(
            this, prefs, { apps }, leftNav,
            onBack = { finish() },
            onHome = { goHome() },
            onAllApps = { select(0) },
            onChanged = { build(); refreshNav() }
        ), FrameLayout.LayoutParams(matchP, matchP))
    }

    private fun keyboardWidth(): Int {
        val screen = resources.displayMetrics.widthPixels
        val navW = if (leftNav) dp(104) else 0
        val avail = screen - navW - leftPad - dp(40)
        return minOf(avail, dp(1040)).coerceAtLeast(dp(480))
    }

    private fun showKeyboard(show: Boolean) {
        if (!::keyboard.isInitialized) return
        keyboard.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun normalize(s: String): String {
        val d = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return d.replace('đ', 'd').replace('Đ', 'D').lowercase()
    }

    private fun pill(radius: Int, alpha: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(Color.argb(alpha, 120, 135, 155))
    }

    private fun tabView(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        setOnClickListener { action() }
    }

    private fun styleTabs() {
        for ((i, t) in listOf(tabAll, tabPinned).withIndex()) {
            val on = i == tab
            t.setTextColor(if (on) UI.textColor(dark) else UI.mutedColor(dark))
            t.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            t.background = if (on) GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(50, 37, 99, 255))
            } else null
        }
    }

    private fun select(t: Int) {
        tab = t
        page = 0
        styleTabs()
        build()
    }

    private fun build() {
        val base = if (tab == 0) apps else UI.pinnedInfos(prefs, apps)
        val list = if (query.isEmpty()) base
        else base.filter { normalize(it.loadLabel(packageManager).toString()).contains(query) }
        pagesHost.removeAllViews()
        pageViews.clear()

        if (list.isEmpty()) {
            pagesHost.addView(TextView(this).apply {
                text = if (query.isNotEmpty()) "Không có ứng dụng phù hợp" else "Chưa có ứng dụng ghim nào"
                setTextColor(UI.mutedColor(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(matchP, matchP))
            pips.removeAllViews()
            return
        }

        val perPage = cols * rows
        val count = (list.size + perPage - 1) / perPage
        for (p in 0 until count) {
            val pv = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val slice = list.drop(p * perPage).take(perPage)
            for (r in 0 until rows) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until cols) {
                    val info = slice.getOrNull(r * cols + c)
                    if (info != null) {
                        row.addView(
                            UI.tile(this, info, labelSp, iconDp, dark,
                                onTap = { UI.launch(this, it) },
                                onLong = { i, v -> UI.showMenu(this, v, i, prefs, apps) { build(); refreshNav() } }
                            ),
                            LinearLayout.LayoutParams(0, matchP, 1f)
                        )
                    } else {
                        row.addView(View(this), LinearLayout.LayoutParams(0, matchP, 1f))
                    }
                }
                pv.addView(row, LinearLayout.LayoutParams(matchP, 0, 1f))
            }
            pagesHost.addView(pv, FrameLayout.LayoutParams(matchP, matchP))
            pageViews.add(pv)
        }
        buildPips(count)
        page = page.coerceIn(0, count - 1)
        pagesHost.post { positionPages(animate = false) }
    }

    private fun buildPips(count: Int) {
        pips.removeAllViews()
        if (count <= 1) return
        for (i in 0 until count) {
            pips.addView(View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
                setOnClickListener { goTo(i) }
            }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { leftMargin = dp(6); rightMargin = dp(6) })
        }
        stylePips()
    }

    private fun stylePips() {
        for (i in 0 until pips.childCount) {
            val on = i == page
            val dot = pips.getChildAt(i)
            dot.layoutParams = LinearLayout.LayoutParams(if (on) dp(26) else dp(10), dp(10)).apply {
                leftMargin = dp(6); rightMargin = dp(6)
            }
            (dot.background as GradientDrawable).setColor(if (on) UI.GREEN else Color.argb(90, 120, 135, 155))
            dot.requestLayout()
        }
    }

    private fun positionPages(animate: Boolean) {
        val w = pagesHost.width.toFloat()
        pageViews.forEachIndexed { i, v ->
            val target = (i - page) * w
            if (animate) v.animate().translationX(target).setDuration(480).setInterpolator(DecelerateInterpolator(1.6f)).start()
            else v.translationX = target
        }
    }

    private fun goTo(p: Int) {
        if (pageViews.isEmpty()) return
        page = p.coerceIn(0, pageViews.size - 1)
        positionPages(animate = true)
        stylePips()
    }

    private fun goHome() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
