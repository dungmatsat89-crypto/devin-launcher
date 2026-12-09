package com.devin.launcher

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import android.view.animation.LayoutAnimationController
import android.view.animation.OvershootInterpolator
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import android.content.pm.ResolveInfo

class MainActivity : Activity() {

    private val maxPins = 6
    private val defaultPins = listOf(
        "com.syu.camera360", "com.syu.carlink", "com.syu.bt", "com.syu.carradio",
        "com.syu.eq", "com.syu.filemanager", "com.google.android.apps.maps",
        "com.autonavi.amapauto", "com.android.settings"
    )

    private val accent = Color.parseColor("#00D1FF")
    private val muted = Color.parseColor("#9FB3C8")

    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var apps: List<ResolveInfo> = emptyList()

    private lateinit var grid: GridView
    private lateinit var dock: LinearLayout
    private lateinit var mediaArt: ImageView
    private lateinit var mediaTitle: TextView
    private lateinit var mediaArtist: TextView
    private lateinit var mediaHint: Button
    private lateinit var playButton: ImageButton
    private lateinit var road: RoadView
    private var controller: MediaController? = null
    private var lastFixTime = 0L

    private val locationManager by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            road.hasFix = true
            road.accuracyM = if (location.hasAccuracy()) location.accuracy else 0f
            val kmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            road.speedKmh = if (kmh < 2f) 0f else kmh
            if (location.hasBearing() && kmh >= 2f) road.headingDeg = location.bearing
            lastFixTime = SystemClock.elapsedRealtime()
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private var textSp: Float
        get() = prefs.getFloat("textSp", 20f)
        set(v) { prefs.edit().putFloat("textSp", v).apply() }
    private var iconDp: Int
        get() = prefs.getInt("iconDp", 72)
        set(v) { prefs.edit().putInt("iconDp", v).apply() }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun key(i: ResolveInfo) = i.activityInfo.packageName + "/" + i.activityInfo.name

    // ============================================================ vòng đời

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("devin", Context.MODE_PRIVATE)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#06090D")) }

        // quầng sáng chuyển động phía sau
        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(360).toFloat()
                colors = intArrayOf(Color.argb(60, 0, 209, 255), Color.argb(0, 0, 209, 255))
            }
        }
        root.addView(glow, FrameLayout.LayoutParams(dp(720), dp(720), Gravity.TOP or Gravity.START).apply {
            leftMargin = -dp(200); topMargin = -dp(220)
        })
        ObjectAnimator.ofFloat(glow, View.TRANSLATION_X, 0f, dp(420).toFloat()).apply {
            duration = 16000; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = DecelerateInterpolator(); start()
        }
        ObjectAnimator.ofFloat(glow, View.TRANSLATION_Y, 0f, dp(240).toFloat()).apply {
            duration = 22000; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = DecelerateInterpolator(); start()
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        row.addView(buildLeftPanel(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3f))
        row.addView(buildRightPanel(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 7f).apply {
            leftMargin = dp(18)
        })
        root.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // lưới app xuất hiện lần lượt từng ô
        grid.layoutAnimation = LayoutAnimationController(
            AnimationUtils.loadAnimation(this, android.R.anim.fade_in).apply { duration = 320 }, 0.05f
        )

        loadApps()
        refreshUi()

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        if (loadApps()) refreshUi()
        handler.post(ticker)
        startLocation()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        stopLocation()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        startLocation()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (::grid.isInitialized) grid.smoothScrollToPosition(0)
    }

    @Deprecated("Giữ launcher ở màn hình chính")
    override fun onBackPressed() {}

    private val ticker = object : Runnable {
        override fun run() {
            refreshMedia()
            if (::road.isInitialized && road.hasFix && SystemClock.elapsedRealtime() - lastFixTime > 4000L) {
                road.hasFix = false
                road.speedKmh = 0f
                road.headingDeg = -1f
            }
            handler.postDelayed(this, 1000)
        }
    }

    // ============================================================ kiểu dáng dùng chung

    private fun glass(radius: Int = 24) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(Color.argb(46, 255, 255, 255))
        setStroke(dp(1), Color.argb(38, 255, 255, 255))
    }

    private fun glassCard(radius: Int = 24) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(radius)
        setPadding(dp(20), dp(18), dp(20), dp(18))
    }

    private fun pill(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(40).toFloat()
        setColor(Color.argb(60, 0, 209, 255))
    }

    private fun ripple(radius: Int = 0) = RippleDrawable(
        ColorStateList.valueOf(Color.argb(90, 0, 209, 255)), null,
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(Color.WHITE)
        }
    )

    // nhỏ lại khi chạm, nảy nhẹ khi thả
    private fun pressable(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(80).start()
                MotionEvent.ACTION_UP ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(OvershootInterpolator(2.2f)).start()
                MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            false
        }
    }

    private fun spacer(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(h))
    }

    // ============================================================ cột trái

    private fun buildLeftPanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val header = glassCard(28).apply { setPadding(dp(22), dp(16), dp(22), dp(16)) }
        header.addView(TextClock(this).apply {
            format12Hour = "HH:mm"; format24Hour = "HH:mm"
            setTextColor(Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 66f)
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        })
        header.addView(TextClock(this).apply {
            format12Hour = "EEEE, dd/MM/yyyy"; format24Hour = "EEEE, dd/MM/yyyy"
            setTextColor(muted)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f)
        })
        col.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // thẻ nhạc
        val music = glassCard(28).apply { setPadding(dp(18), dp(16), dp(18), dp(16)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        mediaArt = ImageView(this).apply {
            background = glass(16)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
        }
        top.addView(mediaArt, LinearLayout.LayoutParams(dp(74), dp(74)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        mediaTitle = TextView(this).apply {
            text = "Chưa phát nhạc"
            setTextColor(Color.WHITE); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19f)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        mediaArtist = TextView(this).apply {
            setTextColor(muted); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(mediaTitle); texts.addView(mediaArtist)
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        music.addView(top)

        mediaHint = Button(this).apply {
            text = "Cấp quyền đọc nhạc"
            visibility = View.GONE
            background = pill()
            setTextColor(Color.WHITE)
            setOnClickListener { openListenerSettings() }
            pressable(this)
        }
        music.addView(mediaHint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        controls.addView(mediaButton(android.R.drawable.ic_media_previous, 56) { controller?.transportControls?.skipToPrevious() })
        playButton = mediaButton(android.R.drawable.ic_media_play, 72) { togglePlay() }
        controls.addView(playButton)
        controls.addView(mediaButton(android.R.drawable.ic_media_next, 56) { controller?.transportControls?.skipToNext() })
        music.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        col.addView(music, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })

        // khung đường ADAS
        road = RoadView(this).apply {
            setOnClickListener { demo = !demo }
            pressable(this)
        }
        val roadCard = FrameLayout(this).apply { background = glass(28); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        roadCard.addView(road, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(roadCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(18); bottomMargin = dp(14)
        })

        // chỉnh cỡ chữ và icon
        col.addView(stepper("Cỡ chữ",
            { textSp = (textSp - 2f).coerceAtLeast(12f); refreshUi() },
            { textSp = (textSp + 2f).coerceAtMost(36f); refreshUi() }))
        col.addView(spacer(8))
        col.addView(stepper("Cỡ icon",
            { iconDp = (iconDp - 8).coerceAtLeast(48); refreshUi() },
            { iconDp = (iconDp + 8).coerceAtMost(128); refreshUi() }))
        return col
    }

    private fun mediaButton(res: Int, size: Int, action: () -> Unit): ImageButton = ImageButton(this).apply {
        setImageResource(res)
        background = ripple(size / 2)
        setPadding(dp(14), dp(14), dp(14), dp(14))
        setColorFilter(Color.WHITE)
        setOnClickListener { action() }
        pressable(this)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply {
            leftMargin = dp(8); rightMargin = dp(8)
        }
    }

    private fun stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(10), 0)
            background = glass(20)
        }
        row.addView(TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(stepButton("-", onMinus), LinearLayout.LayoutParams(dp(60), dp(50)))
        row.addView(stepButton("+", onPlus), LinearLayout.LayoutParams(dp(60), dp(50)).apply { leftMargin = dp(8) })
        return row
    }

    private fun stepButton(t: String, action: () -> Unit): Button = Button(this).apply {
        text = t
        setTextColor(Color.WHITE)
        background = pill()
        setOnClickListener { action() }
        pressable(this)
    }

    // ============================================================ cột phải

    private fun buildRightPanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val dockCard = glassCard(28)
        dock = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        dockCard.addView(dock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(dockCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(6)
            horizontalSpacing = dp(6)
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val gridCard = glassCard(28).apply { setPadding(dp(12), dp(12), dp(12), 0) }
        gridCard.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(gridCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(18) })
        return col
    }

    private fun tile(info: ResolveInfo, textSize: Float, iconSize: Int): LinearLayout {
        val icon = ImageView(this).apply { setImageDrawable(info.loadIcon(packageManager)) }
        val label = TextView(this).apply {
            text = info.loadLabel(packageManager)
            setTextColor(Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, textSize)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(10), dp(6), dp(10))
            background = ripple(22)
            addView(icon, LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)))
            addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            pressable(this)
            setOnClickListener { launch(info) }
            setOnLongClickListener { togglePin(info); true }
        }
    }

    inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View =
            tile(apps[position], textSp, iconDp).apply {
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
    }

    private fun refreshUi() {
        refreshDock()
        grid.columnWidth = dp(iconDp + 64)
        grid.adapter = AppAdapter()
    }

    private fun refreshDock() {
        dock.removeAllViews()
        val pinned = loadPins().mapNotNull { k -> apps.firstOrNull { key(it) == k } }
        if (pinned.isEmpty()) {
            dock.addView(TextView(this).apply {
                text = "Nhấn giữ một ứng dụng bên dưới để ghim lên đây"
                setTextColor(muted)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f)
                setPadding(dp(8), dp(22), dp(8), dp(22))
            })
            return
        }
        for (info in pinned) {
            dock.addView(tile(info, textSp, iconDp),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // ============================================================ ứng dụng

    private fun loadApps(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        val changed = list.map { key(it) } != apps.map { key(it) }
        apps = list
        return changed
    }

    private fun launch(info: ResolveInfo) {
        try {
            startActivity(Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        } catch (e: Exception) {
            Toast.makeText(this, "Không mở được ứng dụng", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadPins(): MutableList<String> {
        val saved = prefs.getString("pins", null)
        if (saved != null) return saved.split(",").filter { it.isNotEmpty() }.toMutableList()
        val defaults = defaultPins
            .mapNotNull { pkg -> apps.firstOrNull { it.activityInfo.packageName == pkg } }
            .take(maxPins).map { key(it) }.toMutableList()
        if (apps.isNotEmpty()) savePins(defaults)
        return defaults
    }

    private fun savePins(pins: List<String>) {
        prefs.edit().putString("pins", pins.joinToString(",")).apply()
    }

    private fun togglePin(info: ResolveInfo) {
        val k = key(info)
        val name = info.loadLabel(packageManager).toString()
        val pins = loadPins()
        if (pins.contains(k)) {
            pins.remove(k)
            Toast.makeText(this, "Đã bỏ ghim $name", Toast.LENGTH_SHORT).show()
        } else {
            if (pins.size >= maxPins) {
                Toast.makeText(this, "Chỉ ghim tối đa $maxPins ứng dụng", Toast.LENGTH_SHORT).show()
                return
            }
            pins.add(k)
            Toast.makeText(this, "Đã ghim $name", Toast.LENGTH_SHORT).show()
        }
        savePins(pins)
        refreshUi()
    }

    // ============================================================ vị trí và nhạc

    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, locationListener)
        } catch (e: Exception) {}
    }

    private fun stopLocation() {
        try { locationManager.removeUpdates(locationListener) } catch (e: Exception) {}
    }

    private fun refreshMedia() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val c = msm.getActiveSessions(ComponentName(this, DevinListener::class.java)).firstOrNull()
            controller = c
            val md = c?.metadata
            mediaTitle.text = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Chưa phát nhạc"
            mediaArtist.text = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
            val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            mediaArt.setImageBitmap(art)
            if (art == null) mediaArt.setImageResource(android.R.drawable.ic_media_play)
            val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
            playButton.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            mediaHint.visibility = View.GONE
        } catch (e: SecurityException) {
            controller = null
            mediaTitle.text = "Chưa có quyền đọc nhạc"
            mediaArtist.text = ""
            mediaHint.visibility = View.VISIBLE
        } catch (e: Exception) {}
    }

    private fun togglePlay() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    private fun openListenerSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: Exception) {
            Toast.makeText(this, "Máy không có màn hình cấp quyền này", Toast.LENGTH_LONG).show()
        }
    }
}
