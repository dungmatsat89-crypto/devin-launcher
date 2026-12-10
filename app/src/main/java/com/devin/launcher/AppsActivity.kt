package com.devin.launcher

import android.app.Activity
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
import android.widget.TextView
import java.text.Normalizer
import kotlin.math.abs

/**
 * Danh sách ứng dụng riêng: tìm kiếm không dấu, bàn phím riêng vừa khung làm việc,
 * hai tab, trang 5 × 2, chấm chỉ trang màu xanh lá. Thanh điều hướng đặt theo kích thước màn hình.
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
        val left = leftNav
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lpad = if (left) dp(104) + dp(28) else dp(96)
            setPadding(lpad, dp(40), dp(96), if (left) dp(40) else dp(104))
        }

        // hàng trên: quay lại · hai tab · ô tìm kiếm
        val top = FrameLayout(this)
        top.addView(Button(this).apply {
            text = "‹ Quay lại"
            setTextColor(UI.textColor(dark))
            background = pill(22, 40)
            setOnClickListener { finish() }
            UI.pressable(this)
        }, FrameLayout.LayoutParams(dp(200), dp(60), Gravity.START or Gravity.CENTER_VERTICAL))

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        tabAll = tabView("Tất cả ứng dụng") { select(0) }
        tabPinned = tabView("Đã ghim") { select(1) }
        tabs.addView(tabAll, LinearLayout.LayoutParams(wrapC, wrapC).apply { rightMargin = dp(30) })
        tabs.addView(tabPinned, LinearLayout.LayoutParams(wrapC, wrapC))
        top.addView(tabs, FrameLayout.LayoutParams(wrapC, wrapC, Gravity.CENTER))

        search = EditText(this).apply {
            hint = "Tìm ứng dụng"
            maxLines = 1
            setTextColor(UI.textColor(dark))
            setHintTextColor(UI.mutedColor(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(22), 0, dp(22), 0)
            background = pill(30, 40)
            setShowSoftInputOnFocus(false)   // không mở bàn phím hệ thống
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
        top.addView(search, FrameLayout.LayoutParams(dp(320), dp(60), Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(top, LinearLayout.LayoutParams(matchP, dp(64)))

        pagesHost = FrameLayout(this).apply { clipChildren = true }
        col.addView(pagesHost, LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(20) })

        // bàn phím riêng: chiều rộng không vượt khung làm việc, nằm trong cột nội dung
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
        col.addView(pips, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(16) })

        root.addView(col, FrameLayout.LayoutParams(matchP, matchP))
        navHost = FrameLayout(this)
        root.addView(navHost, if (left) FrameLayout.LayoutParams(dp(104), matchP, Gravity.START)
        else FrameLayout.LayoutParams(matchP, dp(88), Gravity.BOTTOM))
        refreshNav()
        setContentView(root)

        apps = UI.loadApps(this)
        select(0)
    }

    override fun onResume() {
        super.onResume()
        val fresh = UI.loadApps(this)
        if (fresh.map { UI.key(it) } != apps.map { UI.key(it) }) {
            apps = fresh
            build()
        }
    }

    /** Chiều rộng bàn phím: không vượt phần màn hình còn lại sau thanh điều hướng và lề. */
    private fun keyboardWidth(): Int {
        val screen = resources.displayMetrics.widthPixels
        val navW = if (leftNav) dp(104) else 0
        val lpad = if (leftNav) dp(104) + dp(28) else dp(96)
        val avail = screen - navW - lpad - dp(96)
        return minOf(avail, dp(1040)).coerceAtLeast(dp(480))
    }

    private fun refreshNav() {
        navHost.removeAllViews()
        navHost.addView(NavBar.build(
            this, prefs, { apps }, leftNav,
            onBack = { finish() },
            onHome = { goHome() },
            onAllApps = { select(0) },
            onChanged = { refreshNav() }
        ), FrameLayout.LayoutParams(matchP, matchP))
    }

    private fun showKeyboard(show: Boolean) {
        if (!::keyboard.isInitialized) return
        keyboard.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** Bỏ dấu tiếng Việt để tìm "cai dat" ra "Cài đặt". */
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
        setPadding(dp(16), dp(10), dp(16), dp(10))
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

    private fun currentList(): List<ResolveInfo> {
        val base = if (tab == 0) apps else UI.pinnedInfos(prefs, apps)
        if (query.isEmpty()) return base
        return base.filter { normalize(it.loadLabel(packageManager).toString()).contains(query) }
    }

    private fun build() {
        val list = currentList()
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

        val count = (list.size + 9) / 10
        for (p in 0 until count) {
            val pv = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val slice = list.drop(p * 10).take(10)
            for (r in 0 until 2) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until 5) {
                    val info = slice.getOrNull(r * 5 + c)
                    if (info != null) {
                        row.addView(
                            UI.tile(this, info, prefs.getFloat("textSp", 24f), prefs.getInt("iconDp", 90), dark,
                                onTap = { UI.launch(this, it) },
                                onLong = { i, v -> UI.showMenu(this, v, i, prefs, apps) { build() } }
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
