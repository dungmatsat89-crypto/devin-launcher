package com.devin.launcher

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.animation.ValueAnimator
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Cụm trạng thái dạng lưới gọn: Wi-Fi, Bluetooth, mạng di động, tốc độ mạng, điện áp.
 * Điện áp hiển thị số V theo thời gian thực từ BatteryManager (điện áp pin của máy).
 * Chạm: xem số liệu chi tiết. Giữ ~0,7 giây: mở cài đặt mạng.
 */
object StatusCluster {

    /** Điện áp (V) mới nhất; màn Thiết lập đọc để chẩn đoán. */
    @Volatile var lastVoltageV: Double = -1.0

    fun build(ctx: Context, dark: Boolean, vertical: Boolean): LinearLayout {
        val grid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val p = UI.dp(ctx, 6)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = UI.dp(ctx, 18).toFloat()
                setColor(if (dark) Color.argb(40, 255, 255, 255) else Color.argb(30, 20, 30, 50))
            }
        }
        val wifi = icon(ctx, R.drawable.ic_st_wifi, dark)
        val bt = icon(ctx, R.drawable.ic_st_bt, dark)
        val cell = icon(ctx, R.drawable.ic_st_cell, dark)
        val net = icon(ctx, R.drawable.ic_st_net, dark)
        val netLabel = label(ctx, dark, "--")
        val volt = icon(ctx, R.drawable.ic_st_volt, dark)
        val voltLabel = label(ctx, dark, "--")

        val rowA = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val rowB = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf(wifi, bt, cell).forEach { rowA.addView(it, cellParams(ctx)) }
        rowB.addView(stacked(ctx, net, netLabel), cellParams(ctx))
        rowB.addView(stacked(ctx, volt, voltLabel), cellParams(ctx))
        grid.addView(rowA)
        grid.addView(rowB)

        var speedText = "--"
        var voltText = "--"
        var downAt = 0L
        var holdFired = false
        val hold = ValueAnimator.ofInt(0, 90).apply {
            duration = 700
            addUpdateListener { (grid.background as GradientDrawable).setColor(Color.argb(it.animatedValue as Int, 37, 99, 255)) }
        }
        hold.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: android.animation.Animator) {
                holdFired = true
                try { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Exception) { Toast.makeText(ctx, "Máy không mở được cài đặt mạng", Toast.LENGTH_SHORT).show() }
            }
        })
        grid.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downAt = SystemClock.elapsedRealtime(); holdFired = false; hold.start(); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasHolding = hold.isRunning
                    hold.cancel()
                    (grid.background as GradientDrawable).setColor(if (dark) Color.argb(40, 255, 255, 255) else Color.argb(30, 20, 30, 50))
                    if (ev.actionMasked == MotionEvent.ACTION_UP && !holdFired && wasHolding &&
                        SystemClock.elapsedRealtime() - downAt < 600) {
                        Toast.makeText(ctx, "Tốc độ mạng: $speedText · Điện áp máy: $voltText", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> true
            }
        }

        val handler = Handler(Looper.getMainLooper())
        var lastBytes = totalBytes()
        var lastTime = SystemClock.elapsedRealtime()
        val tick = object : Runnable {
            override fun run() {
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val caps: NetworkCapabilities? = try { cm.getNetworkCapabilities(cm.activeNetwork) } catch (e: Exception) { null }
                tint(wifi, caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true, dark)
                tint(cell, caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true, dark)
                tint(bt, try { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true } catch (e: SecurityException) { false }, dark)
                val now = SystemClock.elapsedRealtime()
                val bytes = totalBytes()
                if (bytes >= 0 && lastBytes >= 0 && now > lastTime) {
                    val bps = (bytes - lastBytes) * 1000.0 / (now - lastTime).coerceAtLeast(1L)
                    speedText = formatRate(bps)
                    netLabel.text = compactRate(bps)
                    tint(net, true, dark)
                } else { netLabel.text = "--"; tint(net, false, dark) }
                lastBytes = bytes
                lastTime = now
                handler.postDelayed(this, 1000)
            }
        }

        // điện áp: nhận ngay khi hệ thống phát thay đổi pin, không chờ chu kỳ 1 giây
        val voltReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { showVoltage(intent) }
            private fun showVoltage(intent: Intent) {
                val mv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
                if (mv > 0) {
                    lastVoltageV = mv / 1000.0
                    voltText = String.format(java.util.Locale.US, "%.1f V", lastVoltageV)
                    voltLabel.text = String.format(java.util.Locale.US, "%.1fV", lastVoltageV)
                    tint(volt, true, dark)
                } else {
                    voltLabel.text = "--"
                    tint(volt, false, dark)
                }
            }
        }
        grid.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                handler.post(tick)
                ctx.registerReceiver(voltReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { sticky ->
                    voltReceiver.onReceive(ctx, sticky)
                }
            }
            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(tick)
                try { ctx.unregisterReceiver(voltReceiver) } catch (e: Exception) {}
            }
        })
        return grid
    }

    private fun cellParams(ctx: Context) = LinearLayout.LayoutParams(UI.dp(ctx, 46), UI.dp(ctx, 46)).apply {
        setMargins(UI.dp(ctx, 2), UI.dp(ctx, 2), UI.dp(ctx, 2), UI.dp(ctx, 2))
    }

    private fun stacked(ctx: Context, icon: ImageView, text: TextView): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        addView(icon, LinearLayout.LayoutParams(UI.dp(ctx, 30), UI.dp(ctx, 30)))
        addView(text)
    }

    private fun icon(ctx: Context, res: Int, dark: Boolean): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        val p = UI.dp(ctx, 4)
        setPadding(p, p, p, p)
        setColorFilter(UI.mutedColor(dark))
        scaleType = ImageView.ScaleType.FIT_CENTER
    }

    private fun label(ctx: Context, dark: Boolean, text: String): TextView = TextView(ctx).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(UI.mutedColor(dark))
        gravity = Gravity.CENTER
        setSingleLine(true)
    }

    private fun tint(v: ImageView, on: Boolean, dark: Boolean) {
        v.setColorFilter(if (on) UI.textColor(dark) else UI.mutedColor(dark))
    }

    private fun totalBytes(): Long {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        return if (rx < 0 || tx < 0) -1L else rx + tx
    }

    private fun formatRate(bps: Double): String = when {
        bps >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB/s", bps / 1_000_000)
        bps >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB/s", bps / 1_000)
        else -> String.format(java.util.Locale.US, "%.0f B/s", bps)
    }

    private fun compactRate(bps: Double): String = when {
        bps >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", bps / 1_000_000)
        bps >= 1_000 -> String.format(java.util.Locale.US, "%.0fK", bps / 1_000)
        else -> String.format(java.util.Locale.US, "%.0fB", bps)
    }
}
