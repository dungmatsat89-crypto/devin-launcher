package com.devin.launcher

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Cụm trạng thái trên thanh điều hướng: Wi-Fi, Bluetooth, mạng di động, tốc độ mạng và điện áp máy.
 * Điện áp đọc từ pin của máy (BatteryManager); điện áp ắc quy xe cần dữ liệu của hãng nên không hiện ở đây.
 */
object StatusCluster {

    fun build(ctx: Context, dark: Boolean, vertical: Boolean): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val wifi = pill(ctx, dark, "Wi-Fi")
        val bt = pill(ctx, dark, "BT")
        val cell = pill(ctx, dark, "Di động")
        val speed = pill(ctx, dark, "↓ --")
        val volt = pill(ctx, dark, "-- V")
        listOf(wifi, bt, cell, speed, volt).forEach { box.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            if (vertical) topMargin = UI.dp(ctx, 4) else leftMargin = UI.dp(ctx, 6)
        }) }

        val handler = Handler(Looper.getMainLooper())
        var lastBytes = totalBytes()
        var lastTime = SystemClock.elapsedRealtime()
        val tick = object : Runnable {
            override fun run() {
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val caps: NetworkCapabilities? = try { cm.getNetworkCapabilities(cm.activeNetwork) } catch (e: Exception) { null }
                setOn(wifi, caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true, dark)
                setOn(cell, caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true, dark)
                setOn(bt, try { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true } catch (e: SecurityException) { false }, dark)

                val now = SystemClock.elapsedRealtime()
                val bytes = totalBytes()
                if (bytes >= 0 && lastBytes >= 0 && now > lastTime) {
                    val bps = (bytes - lastBytes) * 1000.0 / (now - lastTime)
                    speed.text = "↓ " + formatRate(bps)
                } else speed.text = "↓ --"
                lastBytes = bytes
                lastTime = now

                val battery = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val mv = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                volt.text = if (mv > 0) String.format(java.util.Locale.US, "%.1f V", mv / 1000.0) else "-- V"

                handler.postDelayed(this, 1000)
            }
        }
        box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { handler.post(tick) }
            override fun onViewDetachedFromWindow(v: View) { handler.removeCallbacks(tick) }
        })
        return box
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

    private fun setOn(v: TextView, on: Boolean, dark: Boolean) {
        v.setTextColor(if (on) UI.textColor(dark) else UI.mutedColor(dark))
    }

    private fun pill(ctx: Context, dark: Boolean, label: String): TextView = TextView(ctx).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(UI.mutedColor(dark))
        setPadding(UI.dp(ctx, 10), UI.dp(ctx, 6), UI.dp(ctx, 10), UI.dp(ctx, 6))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = UI.dp(ctx, 14).toFloat()
            setColor(if (dark) Color.argb(40, 255, 255, 255) else Color.argb(30, 20, 30, 50))
        }
    }
}
