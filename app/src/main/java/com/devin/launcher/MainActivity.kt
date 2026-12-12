package com.devin.launcher

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.abs

/**
 * Màn hình chính gồm ba ô (pip) ngang hàng: tốc độ, âm nhạc, bản đồ, hoặc một ứng dụng.
 * Mỗi ô có nút ⋯ để đổi ứng dụng, đổi kiểu hiển thị, chuyển trái/phải; kéo tiêu đề để đổi chỗ.
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_BIND = 9101
        private const val REQ_CONFIG = 9102
    }

    private val matchP = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrapC = ViewGroup.LayoutParams.WRAP_CONTENT
    private val defaults = listOf("speed", "music", "map")

    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var slotHost: LinearLayout
    private lateinit var navHost: FrameLayout
    private lateinit var quickPanel: LinearLayout
    private lateinit var scrim: View
    private lateinit var blackout: View

    private var speedText: TextView? = null
    private var tpmsView: TpmsView? = null
    private var mapPip: MapPipView? = null
    private lateinit var expandLayer: FrameLayout
    private var pendingSlot = -1
    private var pendingWidgetId = -1
    private var pendingProvider: AppWidgetProviderInfo? = null
    private var tyreFoot: TextView? = null
    private var gpsSpeed = 0f
    private var gpsFix = false
    private val tpmsReceiver = TpmsReceiver()
    private var tripTime: TextView? = null
    private var tripDist: TextView? = null
    private var mediaTitle: TextView? = null
    private var mediaArtist: TextView? = null
    private var mediaArt: ImageView? = null
    private var playButton: ImageButton? = null
    private var seekBar: SeekBar? = null
    private var timeText: TextView? = null
    private var seeking = false
    private var panelOpen = false

    private val handler = Handler(Looper.getMainLooper())
    private var apps: List<ResolveInfo> = emptyList()
    private var controller: MediaController? = null
    private var lastFixTime = 0L
    private var tripSec = 0.0
    private var tripKm = 0.0
    private val glowAnimators = mutableListOf<ValueAnimator>()

    private val locationManager by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            gpsFix = true
            val kmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            gpsSpeed = if (kmh < 2f) 0f else kmh
            lastFixTime = SystemClock.elapsedRealtime()
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val start = e1 ?: return false
                val vertical = abs(vy) > abs(vx) * 1.2f
                if (vertical && vy > 600f && start.y < dp(70)) { openPanel(); return true }
                if (vertical && vy < -600f && panelOpen) { closePanel(); return true }
                return false
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestures.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private val dark: Boolean get() = UI.isDark(prefs)
    private val tc: Int get() = UI.textColor(dark)
    private val mc: Int get() = UI.mutedColor(dark)
    private val fx: Boolean get() = prefs.getBoolean("fx", true)
    private val leftNav: Boolean get() = Screen.isLeft(this, prefs)
    private fun dp(v: Int) = UI.dp(this, v)
    private fun padL(): Int = dp(12)

    private fun card(radius: Int, sc: Float): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = UI.card(this@MainActivity, radius, dark)
        val p = (16 * sc).toInt()
        setPadding(dp(p), dp(44), dp(p), dp((p * 0.7f).toInt()))
    }

    // ============================================================ vòng đời

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("devin", MODE_PRIVATE)

        root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(Color.parseColor("#131A24"), Color.parseColor("#080B10"))
                else intArrayOf(Color.parseColor("#F8FAFD"), Color.parseColor("#E4EBF5")))
        }
        if (fx) root.addView(buildGlow(), FrameLayout.LayoutParams(dp(720), dp(720), Gravity.TOP or Gravity.START).apply {
            leftMargin = -dp(200); topMargin = -dp(220)
        })

        slotHost = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(slotHost, FrameLayout.LayoutParams(matchP, matchP).apply {
            if (leftNav) leftMargin = dp(104) else bottomMargin = dp(88)
        })

        navHost = FrameLayout(this)
        root.addView(navHost, if (leftNav) FrameLayout.LayoutParams(dp(104), matchP, Gravity.START)
        else FrameLayout.LayoutParams(matchP, dp(88), Gravity.BOTTOM))

        scrim = View(this).apply {
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { closePanel() }
        }
        root.addView(scrim, FrameLayout.LayoutParams(matchP, matchP))
        quickPanel = buildQuickPanel()
        root.addView(quickPanel, FrameLayout.LayoutParams(matchP, dp(460), Gravity.TOP))
        quickPanel.translationY = -dp(460).toFloat()
        blackout = View(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnClickListener { wake() }
        }
        root.addView(blackout, FrameLayout.LayoutParams(matchP, matchP))
        expandLayer = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { hideExpand() }
        }
        root.addView(expandLayer, FrameLayout.LayoutParams(matchP, matchP))

        setContentView(root)
        applyBrightness()
        apps = UI.loadApps(this)
        buildSlots()
        refreshNav()

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        val fresh = UI.loadApps(this)
        val changed = fresh.map { UI.key(it) } != apps.map { UI.key(it) }
        apps = fresh
        if (changed) { buildSlots(); refreshNav() }
        handler.post(ticker)
        startLocation()
        registerReceiver(tpmsReceiver, IntentFilter(Tpms.ACTION))
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        stopLocation()
        try { unregisterReceiver(tpmsReceiver) } catch (e: Exception) {}
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        startLocation()
    }

    override fun onStart() {
        super.onStart()
        WidgetHost.start(this)
    }

    override fun onStop() {
        super.onStop()
        WidgetHost.stop(this)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val slot = pendingSlot
        val id = pendingWidgetId
        val info = pendingProvider
        if (slot < 0 || id < 0 || info == null) return
        when (requestCode) {
            REQ_BIND -> if (resultCode == RESULT_OK) finishBind(slot, id, info) else { WidgetHost.release(this, id); clearPending() }
            REQ_CONFIG -> { setSlot(slot, "widget:$id"); clearPending() }
        }
    }

    private fun clearPending() {
        pendingSlot = -1; pendingWidgetId = -1; pendingProvider = null
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closePanel()
    }

    @Deprecated("Giữ launcher ở màn hình chính")
    override fun onBackPressed() {
        if (panelOpen) closePanel()
    }

    private val ticker = object : Runnable {
        override fun run() {
            refreshMedia()
            if (gpsFix && SystemClock.elapsedRealtime() - lastFixTime > 4000L) { gpsFix = false; gpsSpeed = 0f }
            if (gpsSpeed > 0.5f) { tripSec += 1.0; tripKm += gpsSpeed / 3600.0 }
            speedText?.text = gpsSpeed.toInt().toString()
            tripTime?.text = fmtTime(tripSec)
            tripDist?.text = String.format(Locale.US, "%.2f km", tripKm)
            tpmsView?.speedKmh = gpsSpeed
            mapPip?.speedKmh = gpsSpeed
            refreshTyres()
            handler.postDelayed(this, 1000)
        }
    }

    private fun buildGlow(): View {
        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(360).toFloat()
                colors = intArrayOf(Color.argb(34, 54, 115, 255), Color.argb(0, 54, 115, 255))
            }
        }
        glowAnimators += ObjectAnimator.ofFloat(glow, View.TRANSLATION_X, 0f, dp(420).toFloat()).apply {
            duration = 16000; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = DecelerateInterpolator(); start()
        }
        glowAnimators += ObjectAnimator.ofFloat(glow, View.TRANSLATION_Y, 0f, dp(240).toFloat()).apply {
            duration = 22000; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = DecelerateInterpolator(); start()
        }
        return glow
    }

    private fun fmtTime(sec: Double): String {
        val total = sec.toInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    // ============================================================ ba ô (pip)

    private fun slotValues(): MutableList<String> =
        (0..2).map { prefs.getString("slot_$it", defaults[it]) ?: defaults[it] }.toMutableList()

    private fun saveSlotValues(list: List<String>) {
        val e = prefs.edit()
        list.forEachIndexed { i, v -> e.putString("slot_$i", v) }
        e.apply()
    }

    private fun swapSlots(a: Int, b: Int) {
        if (a !in 0..2 || b !in 0..2 || a == b) return
        val list = slotValues()
        val ca = prefs.getBoolean("slotc_$a", false)
        val cb = prefs.getBoolean("slotc_$b", false)
        val t = list[a]; list[a] = list[b]; list[b] = t
        prefs.edit().putBoolean("slotc_$a", cb).putBoolean("slotc_$b", ca).apply()
        saveSlotValues(list)
        buildSlots()
    }

    /** Đặt nội dung cho ô i. Nếu mô-đun đã nằm ở ô khác thì đổi chỗ hai ô để không trùng. */
    private fun setSlot(i: Int, value: String) {
        val list = slotValues()
        val j = if (!value.startsWith("app:")) list.indexOf(value) else -1
        if (j >= 0 && j != i) list[j] = list[i]
        list[i] = value
        saveSlotValues(list)
        buildSlots()
    }

    private fun buildSlots() {
        slotHost.removeAllViews()
        tripTime = null; tripDist = null
        mediaTitle = null; mediaArtist = null; mediaArt = null; playButton = null; seekBar = null; timeText = null
        slotHost.setPadding(padL(), dp(6), dp(6), dp(4))
        val values = slotValues()
        val weights = slotWeights(values.size)
        val cells = ArrayList<FrameLayout>()
        values.forEachIndexed { i, v ->
            if (i > 0) slotHost.addView(seamView(i - 1, weights, cells), LinearLayout.LayoutParams(dp(16), matchP))
            val compact = prefs.getBoolean("slotc_$i", false)
            val sc = if (compact) 0.78f else 1f
            val content = when {
                v == "speed" -> buildSpeed(sc)
                v == "music" -> buildMusic(sc)
                v == "map" -> buildMap(sc)
                v.startsWith("app:") -> buildAppCard(v.removePrefix("app:"), sc)
                v.startsWith("widget:") -> buildWidgetSlot(i, v.removePrefix("widget:").toIntOrNull() ?: -1, sc)
                else -> buildSpeed(sc)
            }
            val cell = FrameLayout(this)
            cell.addView(content, FrameLayout.LayoutParams(matchP, matchP))
            cell.addView(moreButton(i), FrameLayout.LayoutParams(dp(64), dp(40), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(6)
            })
            cells.add(cell)
            slotHost.addView(cell, LinearLayout.LayoutParams(0, matchP, weights[i]))
        }
    }

    /** Độ rộng từng pip (trọng số), lưu lại sau khi kéo. */
    private fun slotWeights(n: Int): FloatArray {
        val saved = prefs.getString("slotw", null)?.split(",")?.map { it.toFloatOrNull() ?: 1f }
        return FloatArray(n) { i -> saved?.getOrNull(i)?.coerceIn(0.4f, 3f) ?: 1f }
    }

    private fun saveWeights(weights: FloatArray) {
        prefs.edit().putString("slotw", weights.joinToString(",")).apply()
    }

    /** Thanh kéo nằm ở tiếp giáp giữa pip [left] và pip [left+1]: kéo để đổi độ rộng hai pip. */
    private fun seamView(left: Int, weights: FloatArray, cells: List<FrameLayout>): View {
        val wrap = FrameLayout(this)
        wrap.addView(View(this).apply { background = pillBg(4, 90) },
            FrameLayout.LayoutParams(dp(6), matchP, Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(24); bottomMargin = dp(24) })
        var startX = 0f
        var startW = 0f
        wrap.setOnTouchListener { _, ev ->
            val right = left + 1
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = ev.rawX; startW = weights[left]; true }
                MotionEvent.ACTION_MOVE -> {
                    if (right < cells.size) {
                        val pairTotal = weights[left] + weights[right]
                        val pairPx = (cells[left].width + cells[right].width).toFloat()
                        if (pairPx > 0f && pairTotal > 0f) {
                            val pxPerW = pairPx / pairTotal
                            val newLeft = (startW + (ev.rawX - startX) / pxPerW).coerceIn(0.4f, pairTotal - 0.4f)
                            weights[left] = newLeft
                            weights[right] = pairTotal - newLeft
                            val lpLeft = cells[left].layoutParams as LinearLayout.LayoutParams
                            lpLeft.weight = weights[left]
                            val lpRight = cells[right].layoutParams as LinearLayout.LayoutParams
                            lpRight.weight = weights[right]
                            slotHost.requestLayout()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { saveWeights(weights); true }
                else -> true
            }
        }
        return wrap
    }

    /** Nút ⋯ nằm giữa đầu ô, bên trong khung hiển thị của ô. */
    private fun moreButton(i: Int): View = TextView(this).apply {
        text = "⋯"
        setTextColor(mc)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        gravity = Gravity.CENTER
        background = pillBg(20, 60)
        setOnClickListener { showSlotMenu(i, it) }
        UI.pressable(this)
    }

    private fun showSlotMenu(i: Int, anchor: View) {
        val popup = PopupMenu(this, anchor)
        val m = popup.menu
        m.add(0, 1, 0, "Thay bằng ứng dụng…")
        m.add(0, 8, 7, "Thay bằng widget…")
        m.add(0, 2, 1, "Tốc độ")
        m.add(0, 3, 2, "Âm nhạc")
        m.add(0, 4, 3, "Bản đồ")
        val compact = prefs.getBoolean("slotc_$i", false)
        m.add(0, 5, 4, if (compact) "Kiểu hiển thị: đầy đủ" else "Kiểu hiển thị: gọn")
        if (i > 0) m.add(0, 6, 5, "Chuyển sang trái")
        if (i < 2) m.add(0, 7, 6, "Chuyển sang phải")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> AppPicker.show(this, apps, "Chọn ứng dụng cho ô này") { info -> pickAppWindow(i, info.activityInfo.packageName) }
                8 -> openWidgetPicker(i)
                2 -> setSlot(i, "speed")
                3 -> setSlot(i, "music")
                4 -> setSlot(i, "map")
                5 -> { prefs.edit().putBoolean("slotc_$i", !compact).apply(); buildSlots() }
                6 -> swapSlots(i, i - 1)
                7 -> swapSlots(i, i + 1)
            }
            true
        }
        popup.show()
    }

    // ----- nội dung từng ô

    private fun buildSpeed(sc: Float): View {
        val c = card(32, sc)
        c.addView(TextClock(this).apply {
            format12Hour = "HH:mm"; format24Hour = "HH:mm"
            setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f * sc)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
        c.addView(TextClock(this).apply {
            format12Hour = "EEEE, dd/MM/yyyy"; format24Hour = "EEEE, dd/MM/yyyy"
            setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * sc)
        })
        val sp = TextView(this).apply {
            text = gpsSpeed.toInt().toString()
            setTextColor(UI.ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 72f * sc)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        speedText = sp
        c.addView(sp, LinearLayout.LayoutParams(wrapC, wrapC).apply { topMargin = dp(4) })
        c.addView(TextView(this).apply {
            text = "km/h"; setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * sc)
        })
        c.addView(buildTyreGrid(sc), LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(8) })
        val trip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(10), dp(4), 0) }
        val tt = TextView(this).apply { text = fmtTime(tripSec); setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f * sc) }
        val td = TextView(this).apply { text = String.format(Locale.US, "%.2f km", tripKm); setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f * sc) }
        tripTime = tt; tripDist = td
        trip.addView(labelled("Thời gian", tt), LinearLayout.LayoutParams(0, wrapC, 1f))
        trip.addView(labelled("Quãng đường", td), LinearLayout.LayoutParams(0, wrapC, 1f))
        c.addView(trip, LinearLayout.LayoutParams(matchP, wrapC))
        return c
    }

    /** Áp suất 4 bánh: mô hình xe ở giữa, chân ô ghi nguồn kết nối và thời điểm cập nhật. */
    private fun buildTyreGrid(sc: Float): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val view = TpmsView(this, dark)
        tpmsView = view
        wrap.addView(view, LinearLayout.LayoutParams(matchP, 0, 1f))
        val foot = TextView(this).apply {
            setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * sc)
            gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0)
        }
        tyreFoot = foot
        wrap.addView(foot, LinearLayout.LayoutParams(matchP, wrapC))
        refreshTyres()
        return wrap
    }

    private fun refreshTyres() {
        val src = if (Tpms.source(prefs) == "vendor") "Nhà sản xuất" else "Ứng dụng thứ ba"
        val age = Tpms.ageSec()
        tyreFoot?.text = when {
            age < 0 -> "Nguồn: $src · chưa có dữ liệu áp suất"
            age > 30 -> "Nguồn: $src · dữ liệu cũ, cập nhật $age giây trước"
            else -> "Nguồn: $src · cập nhật $age giây trước"
        }
        tpmsView?.invalidate()
    }

    /** Ô pip là cửa sổ widget đang cập nhật. Chạm để mở rộng ra toàn màn hình hình. */
    private fun buildWidgetSlot(i: Int, id: Int, sc: Float): View {
        val frame = FrameLayout(this).apply {
            background = pillBg(32, 30)
            clipToOutline = true
        }
        val info = WidgetHost.providerFor(this, id)
        if (info == null) {
            frame.addView(TextView(this).apply {
                text = "Cửa sổ ứng dụng chưa được gắn hoặc đã bị gỡ.\nChạm ⋯ để chọn lại."
                setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * sc)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(matchP, matchP))
            return frame
        }
        frame.addView(WidgetHost.createView(this, id, info), FrameLayout.LayoutParams(matchP, matchP))
        frame.addView(View(this).apply { setOnClickListener { showExpand(id, info) } },
            FrameLayout.LayoutParams(matchP, matchP))
        return frame
    }

    private fun showExpand(id: Int, info: AppWidgetProviderInfo) {
        expandLayer.removeAllViews()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UI.card(this@MainActivity, 32, dark)
            setPadding(dp(20), dp(16), dp(20), dp(20))
            isClickable = true
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = info.loadLabel(packageManager)
            setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f); typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, wrapC, 1f))
        head.addView(Button(this).apply {
            text = "Mở ứng dụng"; setTextColor(Color.WHITE); background = UI.navBig(this@MainActivity)
            setOnClickListener { launchProvider(info) }
            UI.pressable(this)
        }, LinearLayout.LayoutParams(wrapC, dp(56)))
        head.addView(Button(this).apply {
            text = "Đóng"; setTextColor(tc); background = pillBg(28, 50)
            setOnClickListener { hideExpand() }
            UI.pressable(this)
        }, LinearLayout.LayoutParams(wrapC, dp(56)).apply { leftMargin = dp(10) })
        card.addView(head)
        card.addView(WidgetHost.createView(this, id, info), LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(12) })
        expandLayer.addView(card, FrameLayout.LayoutParams(dp(1100), dp(680), Gravity.CENTER))
        expandLayer.visibility = View.VISIBLE
    }

    private fun hideExpand() {
        expandLayer.visibility = View.GONE
        expandLayer.removeAllViews()
    }

    private fun launchProvider(info: AppWidgetProviderInfo) {
        val launch = packageManager.getLaunchIntentForPackage(info.provider.packageName)
        if (launch != null) startActivity(launch)
        else Toast.makeText(this, "Không mở được ứng dụng", Toast.LENGTH_SHORT).show()
    }

    private fun openWidgetPicker(i: Int) {
        val providers = WidgetHost.providers(this)
        if (providers.isEmpty()) {
            Toast.makeText(this, "Máy chưa có ứng dụng nào có cửa sổ (widget)", Toast.LENGTH_LONG).show()
            return
        }
        val labels = Array<CharSequence>(providers.size) { providers[it].loadLabel(packageManager).toString() + "  ·  " + providers[it].provider.packageName }
        AlertDialog.Builder(this)
            .setTitle("Chọn cửa sổ cho ô này")
            .setItems(labels) { _, which -> bindWidget(i, providers[which]) }
            .setNegativeButton("Hủy", null)
            .show()
    }

    /** Chọn ứng dụng: chỉ nhận khi ứng dụng có cửa sổ (widget). */
    private fun pickAppWindow(i: Int, pkg: String) {
        val list = WidgetHost.providersOf(this, pkg)
        when {
            list.isEmpty() -> Toast.makeText(this,
                "Ứng dụng này chưa có cửa sổ (widget) nên không hiển thị được như cửa sổ. Chọn ứng dụng khác.",
                Toast.LENGTH_LONG).show()
            list.size == 1 -> bindWidget(i, list[0])
            else -> {
                val labels = Array<CharSequence>(list.size) { list[it].loadLabel(packageManager).toString() + "  ·  " + list[it].provider.packageName }
                AlertDialog.Builder(this).setTitle("Chọn cửa sổ")
                    .setItems(labels) { _, which -> bindWidget(i, list[which]) }
                    .setNegativeButton("Hủy", null).show()
            }
        }
    }

    private fun bindWidget(i: Int, info: AppWidgetProviderInfo) {
        val id = WidgetHost.newId(this)
        if (WidgetHost.tryBind(this, id, info)) {
            finishBind(i, id, info)
            return
        }
        pendingSlot = i; pendingWidgetId = id; pendingProvider = info
        startActivityForResult(WidgetHost.bindIntent(id, info), REQ_BIND)
    }

    private fun finishBind(i: Int, id: Int, info: AppWidgetProviderInfo) {
        val cfg = WidgetHost.configIntent(info, id)
        if (cfg != null) {
            pendingSlot = i; pendingWidgetId = id; pendingProvider = info
            startActivityForResult(cfg, REQ_CONFIG)
            return
        }
        setSlot(i, "widget:$id")
        clearPending()
    }

    private fun buildMusic(sc: Float): View {
        val c = card(32, sc)
        val art = ImageView(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FFB36B"), Color.parseColor("#7A4FD1"), Color.parseColor("#1F3D8A"))).apply {
                cornerRadius = dp(26).toFloat()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
        }
        mediaArt = art
        c.addView(art, LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(8); bottomMargin = dp(14) })
        val mt = TextView(this).apply {
            text = "Chưa phát nhạc"; setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * sc)
            typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        val ma = TextView(this).apply {
            text = "Kết nối nguồn nhạc để bắt đầu"; setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * sc)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        mediaTitle = mt; mediaArtist = ma
        c.addView(mt, LinearLayout.LayoutParams(matchP, wrapC))
        c.addView(ma, LinearLayout.LayoutParams(matchP, wrapC))
        val sb = SeekBar(this)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(s: SeekBar?) { seeking = true }
            override fun onStopTrackingTouch(s: SeekBar?) {
                seeking = false
                controller?.transportControls?.seekTo(sb.progress.toLong())
            }
        })
        seekBar = sb
        val tx = TextView(this).apply {
            text = "00:00 / 00:00"; setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * sc); gravity = Gravity.CENTER
        }
        timeText = tx
        c.addView(sb, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(10) })
        c.addView(tx, LinearLayout.LayoutParams(matchP, wrapC))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        controls.addView(mediaButton(android.R.drawable.ic_media_previous, (56 * sc).toInt()) { controller?.transportControls?.skipToPrevious() })
        val pb = mediaButton(android.R.drawable.ic_media_play, (72 * sc).toInt()) { togglePlay() }
        playButton = pb
        controls.addView(pb)
        controls.addView(mediaButton(android.R.drawable.ic_media_next, (56 * sc).toInt()) { controller?.transportControls?.skipToNext() })
        c.addView(controls, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(6) })
        return c
    }

    private fun buildMap(sc: Float): View {
        val c = card(32, sc)
        val search = TextView(this).apply {
            text = "Tìm địa điểm"; setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * sc)
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), 0, dp(18), 0)
            background = pillBg(31, 40)
            setOnClickListener { openMaps(null) }
            UI.pressable(this)
        }
        c.addView(search, LinearLayout.LayoutParams(matchP, dp((58 * sc).toInt())))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        listOf("Nhà hàng", "Cà phê", "Trạm xăng").forEach { q ->
            chips.addView(TextView(this).apply {
                text = q; setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * sc); gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = pillBg(22, 40)
                setOnClickListener { openMaps(q) }
                UI.pressable(this)
            }, LinearLayout.LayoutParams(0, wrapC, 1f).apply { rightMargin = dp(8) })
        }
        c.addView(chips, LinearLayout.LayoutParams(matchP, wrapC))
        val mapBlock = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(Color.parseColor("#18232C"), Color.parseColor("#101820"))
                else intArrayOf(Color.parseColor("#E7F4EC"), Color.parseColor("#D6E8F2")))
            clipToOutline = true
        }
        val map = MapPipView(this, dark)
        mapPip = map
        mapBlock.addView(map, FrameLayout.LayoutParams(matchP, matchP))
        mapBlock.setOnClickListener { openMaps(null) }
        val go = Button(this).apply {
            text = "Dẫn đường"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * sc)
            background = UI.navBig(this@MainActivity)
            setOnClickListener { openMaps(null) }
            UI.pressable(this)
        }
        mapBlock.addView(go, FrameLayout.LayoutParams(dp(200), dp(60), Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(14); bottomMargin = dp(14)
        })
        c.addView(mapBlock, LinearLayout.LayoutParams(matchP, 0, 1f).apply { topMargin = dp(14) })
        return c
    }

    private fun buildAppCard(key: String, sc: Float): View {
        val info = apps.firstOrNull { UI.key(it) == key }
        val c = card(32, sc).apply { gravity = Gravity.CENTER }
        if (info == null) {
            c.addView(TextView(this).apply {
                text = "Ứng dụng đã bị gỡ. Chạm ⋯ để chọn lại."
                setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); gravity = Gravity.CENTER
            })
            return c
        }
        c.addView(ImageView(this).apply { setImageDrawable(info.loadIcon(packageManager)) },
            LinearLayout.LayoutParams(dp((190 * sc).toInt()), dp((190 * sc).toInt())))
        c.addView(TextView(this).apply {
            text = info.loadLabel(packageManager); setTextColor(tc)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f * sc); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(16) })
        c.addView(Button(this).apply {
            text = "Mở ứng dụng"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f * sc)
            background = UI.navBig(this@MainActivity)
            setOnClickListener { UI.launch(this@MainActivity, info) }
            UI.pressable(this)
        }.also { it.minimumHeight = dp(72) }, LinearLayout.LayoutParams(dp(260), wrapC).apply { topMargin = dp(22) })
        c.setOnClickListener { UI.launch(this, info) }
        return c
    }

    private fun labelled(label: String, value: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(this@MainActivity).apply { text = label; setTextColor(mc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) })
        addView(value)
    }

    private fun pillBg(radius: Int, alpha: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(Color.argb(alpha, 120, 135, 155))
    }

    private fun mediaButton(res: Int, size: Int, action: () -> Unit): ImageButton = ImageButton(this).apply {
        setImageResource(res)
        background = UI.ripple(this@MainActivity, size / 2)
        setColorFilter(tc)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setOnClickListener { action() }
        UI.pressable(this)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { leftMargin = dp(6); rightMargin = dp(6) }
    }

    // ============================================================ thanh điều hướng

    private fun refreshNav() {
        if (!::navHost.isInitialized) return
        navHost.removeAllViews()
        navHost.addView(NavBar.build(
            this, prefs, { apps }, leftNav,
            onBack = { if (panelOpen) closePanel() },
            onHome = { closePanel() },
            onAllApps = { startActivity(Intent(this, AppsActivity::class.java)) },
            onChanged = { buildSlots(); refreshNav() }
        ), FrameLayout.LayoutParams(matchP, matchP))
    }

    // ============================================================ bảng điều khiển nhanh

    private fun buildQuickPanel(): LinearLayout {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(30), dp(40), dp(24))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(36).toFloat(), dp(36).toFloat(), dp(36).toFloat(), dp(36).toFloat())
                orientation = GradientDrawable.Orientation.TL_BR
                colors = if (dark) intArrayOf(Color.argb(250, 30, 42, 62), Color.argb(245, 12, 18, 28))
                else intArrayOf(Color.argb(252, 255, 255, 255), Color.argb(246, 228, 238, 255))
            }
            elevation = dp(24).toFloat()
        }
        p.addView(TextView(this).apply {
            text = "Điều khiển nhanh"; setTextColor(tc); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); typeface = Typeface.DEFAULT_BOLD
        })
        p.addView(panelLabel("Độ sáng"), LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(14) })
        val bright = SeekBar(this).apply {
            max = 100
            progress = (currentBrightness() * 100).toInt().coerceIn(5, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) { if (fromUser) setBrightness(value / 100f) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        p.addView(bright, LinearLayout.LayoutParams(matchP, wrapC))
        p.addView(panelLabel("Chế độ hiển thị"), LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(14) })
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val curTheme = prefs.getString("themeMode", "auto")
        listOf("auto" to "Tự động", "day" to "Ngày", "night" to "Đêm").forEach { (key, label) ->
            modes.addView(pillButton(label, key == curTheme) {
                prefs.edit().putString("themeMode", key).apply()
                recreate()
            }, LinearLayout.LayoutParams(0, dp(56), 1f).apply { rightMargin = dp(10) })
        }
        p.addView(modes, LinearLayout.LayoutParams(matchP, wrapC))
        p.addView(panelLabel("Thao tác"), LinearLayout.LayoutParams(matchP, wrapC).apply { topMargin = dp(14) })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(pillButton("Tắt màn hình tạm thời", false) { showBlackout() }, LinearLayout.LayoutParams(0, dp(56), 1f).apply { rightMargin = dp(10) })
        actions.addView(pillButton("Khởi động lại", false) { confirmReboot() }, LinearLayout.LayoutParams(0, dp(56), 1f).apply { rightMargin = dp(10) })
        actions.addView(pillButton("Thiết lập DEVIN", false) {
            closePanel()
            startActivity(Intent(this, SettingsActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        p.addView(actions, LinearLayout.LayoutParams(matchP, wrapC))
        if (!Settings.System.canWrite(this)) {
            p.addView(pillButton("Cho phép điều chỉnh độ sáng hệ thống", false) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }, LinearLayout.LayoutParams(matchP, dp(52)).apply { topMargin = dp(14) })
        }
        return p
    }

    private fun panelLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(mc)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    }

    private fun pillButton(label: String, selected: Boolean, action: () -> Unit): Button = Button(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(if (selected) Color.WHITE else tc)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(if (selected) UI.ACCENT else Color.argb(50, 120, 135, 155))
        }
        setOnClickListener { action() }
        UI.pressable(this)
    }

    private fun openPanel() {
        if (panelOpen) return
        panelOpen = true
        scrim.visibility = View.VISIBLE
        scrim.animate().alpha(1f).setDuration(250).start()
        quickPanel.animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(1.5f)).start()
    }

    private fun closePanel() {
        if (!panelOpen) return
        panelOpen = false
        scrim.animate().alpha(0f).setDuration(250).withEndAction { scrim.visibility = View.GONE }.start()
        quickPanel.animate().translationY(-dp(460).toFloat()).setDuration(300).start()
    }

    private fun currentBrightness(): Float = prefs.getFloat("brightness", 0.6f)

    private fun applyBrightness() {
        val lp = window.attributes
        lp.screenBrightness = currentBrightness().coerceIn(0.05f, 1f)
        window.attributes = lp
    }

    /** Độ sáng cửa sổ DEVIN luôn đổi được; độ sáng hệ thống đổi khi đã cấp quyền ghi cài đặt. */
    private fun setBrightness(f: Float) {
        prefs.edit().putFloat("brightness", f.coerceIn(0.05f, 1f)).apply()
        applyBrightness()
        try {
            if (Settings.System.canWrite(this)) {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, (f * 255).toInt().coerceIn(1, 255))
            }
        } catch (e: Exception) {}
    }

    private fun showBlackout() {
        closePanel()
        blackout.visibility = View.VISIBLE
        val lp = window.attributes
        lp.screenBrightness = 0.01f
        window.attributes = lp
    }

    private fun wake() {
        blackout.visibility = View.GONE
        applyBrightness()
    }

    private fun confirmReboot() {
        AlertDialog.Builder(this)
            .setMessage("Khởi động lại thiết bị?")
            .setPositiveButton("Khởi động lại") { _, _ ->
                try {
                    (getSystemService(Context.POWER_SERVICE) as PowerManager).reboot(null)
                } catch (e: Exception) {
                    Toast.makeText(this, "Máy không cho ứng dụng này khởi động lại. Dùng nút nguồn của xe.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    // ============================================================ vị trí, nhạc, bản đồ

    private fun openMaps(query: String?) {
        val uri = if (query == null) Uri.parse("geo:0,0") else Uri.parse("geo:0,0?q=" + Uri.encode(query))
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, "Chưa cài ứng dụng bản đồ", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, locationListener)
        } catch (e: Exception) {}
    }

    private fun stopLocation() {
        try { locationManager.removeUpdates(locationListener) } catch (e: Exception) {}
    }

    private fun fmtMs(ms: Long): String {
        val total = (ms / 1000).toInt().coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    private fun refreshMedia() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val c = msm.getActiveSessions(ComponentName(this, DevinListener::class.java)).firstOrNull()
            controller = c
            val md = c?.metadata
            mediaTitle?.text = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Chưa phát nhạc"
            mediaArtist?.text = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "Kết nối nguồn nhạc để bắt đầu"
            val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            mediaArt?.let { if (art != null) it.setImageBitmap(art) else it.setImageDrawable(null) }
            val st = c?.playbackState
            val playing = st?.state == PlaybackState.STATE_PLAYING
            playButton?.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            var pos = st?.position ?: 0L
            if (st != null && playing) pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
            seekBar?.let { sb ->
                if (duration > 0L) sb.max = duration.toInt()
                if (!seeking) sb.progress = pos.coerceAtMost(sb.max.toLong()).toInt()
            }
            timeText?.text = fmtMs(pos) + " / " + fmtMs(duration)
        } catch (e: SecurityException) {
            controller = null
            mediaTitle?.text = "Chưa có quyền đọc nhạc"
            mediaArtist?.text = "Mở Thiết lập để cấp quyền"
        } catch (e: Exception) {}
    }

    private fun togglePlay() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }
}
