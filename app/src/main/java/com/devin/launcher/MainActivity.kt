package com.devin.launcher

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    // Số ứng dụng ghim tối đa trên thanh phía trên
    private val maxPins = 6

    // Ứng dụng ghim mặc định (nếu máy có). Có thể ghim/bỏ ghim bằng cách nhấn giữ.
    private val defaultPins = listOf(
        "com.syu.camera360",
        "com.syu.carlink",
        "com.syu.bt",
        "com.syu.carradio",
        "com.syu.eq",
        "com.syu.filemanager",
        "com.google.android.apps.maps",
        "com.autonavi.amapauto",
        "com.android.settings"
    )

    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var apps: List<ResolveInfo> = emptyList()

    private lateinit var grid: GridView
    private lateinit var dock: LinearLayout
    private lateinit var mediaTitle: TextView
    private lateinit var mediaArtist: TextView
    private lateinit var mediaHint: Button
    private lateinit var playButton: ImageButton
    private var controller: MediaController? = null

    private lateinit var road: RoadView
    private var lastFixTime = 0L
    private val locationManager by lazy {
        getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            road.hasFix = true
            road.accuracyM = if (location.hasAccuracy()) location.accuracy else 0f
            val kmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            // dưới 2 km/h coi như đứng yên để không nhảy số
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
        set(value) { prefs.edit().putFloat("textSp", value).apply() }

    private var iconDp: Int
        get() = prefs.getInt("iconDp", 72)
        set(value) { prefs.edit().putInt("iconDp", value).apply() }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun key(i: ResolveInfo): String = i.activityInfo.packageName + "/" + i.activityInfo.name

    // ---------------------------------------------------------------- vòng đời

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("devin", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#0B0F14"), Color.parseColor("#16222E"))
            )
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        root.addView(
            buildLeftPanel(),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3f)
        )
        root.addView(
            buildRightPanel(),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 7f).apply {
                leftMargin = dp(20)
            }
        )
        setContentView(root)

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

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        startLocation()
    }

    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 500L, 0f, locationListener
            )
        } catch (e: Exception) {
            // máy không có GPS hoặc chưa cấp quyền
        }
    }

    private fun stopLocation() {
        try {
            locationManager.removeUpdates(locationListener)
        } catch (e: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Bấm Home khi đang ở launcher: cuộn danh sách về đầu
        if (::grid.isInitialized) grid.smoothScrollToPosition(0)
    }

    @Deprecated("Giữ launcher ở màn hình chính")
    override fun onBackPressed() {
        // không làm gì
    }

    private val ticker = object : Runnable {
        override fun run() {
            refreshMedia()
            if (::road.isInitialized && road.hasFix &&
                SystemClock.elapsedRealtime() - lastFixTime > 4000L
            ) {
                road.hasFix = false
                road.speedKmh = 0f
                road.headingDeg = -1f
            }
            handler.postDelayed(this, 2000)
        }
    }

    // ---------------------------------------------------------------- giao diện

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1A222C"))
            cornerRadius = dp(20).toFloat()
        }
        setPadding(dp(20), dp(20), dp(20), dp(20))
    }

    private fun spacer(h: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(h))
    }

    private fun buildLeftPanel(): View {
        val panel = card()

        val clock = TextClock(this).apply {
            format12Hour = "HH:mm"
            format24Hour = "HH:mm"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE, dd/MM/yyyy"
            format24Hour = "EEEE, dd/MM/yyyy"
            setTextColor(Color.parseColor("#9FB3C8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        }
        panel.addView(clock)
        panel.addView(date)
        panel.addView(spacer(28))

        mediaTitle = TextView(this).apply {
            text = "Chưa phát nhạc"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaArtist = TextView(this).apply {
            setTextColor(Color.parseColor("#9FB3C8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaHint = Button(this).apply {
            text = "Cấp quyền đọc nhạc"
            visibility = View.GONE
            setOnClickListener { openListenerSettings() }
        }
        panel.addView(mediaTitle)
        panel.addView(mediaArtist)
        panel.addView(mediaHint)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val prev = mediaButton(android.R.drawable.ic_media_previous) {
            controller?.transportControls?.skipToPrevious()
        }
        playButton = mediaButton(android.R.drawable.ic_media_play) { togglePlay() }
        val next = mediaButton(android.R.drawable.ic_media_next) {
            controller?.transportControls?.skipToNext()
        }
        controls.addView(prev, LinearLayout.LayoutParams(dp(72), dp(72)))
        controls.addView(playButton, LinearLayout.LayoutParams(dp(72), dp(72)))
        controls.addView(next, LinearLayout.LayoutParams(dp(72), dp(72)))
        panel.addView(controls)

        // khung đường 3D kiểu ADAS (chạm để bật/tắt chế độ xem thử)
        road = RoadView(this).apply {
            setOnClickListener {
                demo = !demo
                invalidate()
            }
        }
        panel.addView(
            road,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        )

        panel.addView(stepper("Cỡ chữ",
            { textSp = (textSp - 2f).coerceAtLeast(12f); refreshUi() },
            { textSp = (textSp + 2f).coerceAtMost(36f); refreshUi() }
        ))
        panel.addView(spacer(8))
        panel.addView(stepper("Cỡ icon",
            { iconDp = (iconDp - 8).coerceAtLeast(48); refreshUi() },
            { iconDp = (iconDp + 8).coerceAtMost(128); refreshUi() }
        ))

        return panel
    }

    private fun buildRightPanel(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Thanh ứng dụng ghim
        val dockCard = card()
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        dockCard.addView(
            dock,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        col.addView(
            dockCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Lưới tất cả ứng dụng
        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(8)
            horizontalSpacing = dp(8)
            setOnItemClickListener { _, _, position, _ -> launch(apps[position]) }
            setOnItemLongClickListener { _, _, position, _ ->
                togglePin(apps[position])
                true
            }
        }
        val gridCard = card().apply { setPadding(dp(12), dp(12), dp(12), dp(0)) }
        gridCard.addView(
            grid,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        col.addView(
            gridCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(20)
            }
        )
        return col
    }

    private fun smallButton(t: String, action: () -> Unit): Button = Button(this).apply {
        text = t
        setOnClickListener { action() }
    }

    private fun stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(smallButton("-", onMinus), LinearLayout.LayoutParams(dp(64), dp(56)))
        row.addView(smallButton("+", onPlus), LinearLayout.LayoutParams(dp(64), dp(56)))
        return row
    }

    private fun mediaButton(res: Int, action: () -> Unit): ImageButton = ImageButton(this).apply {
        setImageResource(res)
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { action() }
    }

    private fun tile(info: ResolveInfo, interactive: Boolean): LinearLayout {
        val icon = ImageView(this).apply {
            setImageDrawable(info.loadIcon(packageManager))
        }
        val label = TextView(this).apply {
            text = info.loadLabel(packageManager)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(10), dp(6), dp(10))
            addView(icon, LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)))
            addView(
                label,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            if (interactive) {
                setOnClickListener { launch(info) }
                setOnLongClickListener {
                    togglePin(info)
                    true
                }
            }
        }
    }

    inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = tile(apps[position], false)
            view.layoutParams = AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            return view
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
                setTextColor(Color.parseColor("#9FB3C8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setPadding(dp(8), dp(24), dp(8), dp(24))
            })
            return
        }
        for (info in pinned) {
            dock.addView(
                tile(info, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
    }

    // ---------------------------------------------------------------- ứng dụng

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
            val i = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Không mở được ứng dụng", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadPins(): MutableList<String> {
        val saved = prefs.getString("pins", null)
        if (saved != null) {
            return saved.split(",").filter { it.isNotEmpty() }.toMutableList()
        }
        val defaults = defaultPins
            .mapNotNull { pkg -> apps.firstOrNull { it.activityInfo.packageName == pkg } }
            .take(maxPins)
            .map { key(it) }
            .toMutableList()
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

    // ---------------------------------------------------------------- nhạc

    private fun refreshMedia() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val listener = ComponentName(this, DevinListener::class.java)
            val c = msm.getActiveSessions(listener).firstOrNull()
            controller = c
            val md = c?.metadata
            mediaTitle.text = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Chưa phát nhạc"
            mediaArtist.text = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
            val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
            playButton.setImageResource(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            mediaHint.visibility = View.GONE
        } catch (e: SecurityException) {
            controller = null
            mediaTitle.text = "Chưa có quyền đọc nhạc"
            mediaArtist.text = ""
            mediaHint.visibility = View.VISIBLE
        } catch (e: Exception) {
            // bỏ qua lỗi tạm thời
        }
    }

    private fun togglePlay() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
            c.transportControls.pause()
        } else {
            c.transportControls.play()
        }
    }

    private fun openListenerSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: Exception) {
            Toast.makeText(this, "Máy không có màn hình cấp quyền này", Toast.LENGTH_LONG).show()
        }
    }
}
