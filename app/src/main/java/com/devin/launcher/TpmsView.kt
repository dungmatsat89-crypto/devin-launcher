package com.devin.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * Áp suất lốp trên xe nhìn từ trên xuống. Ảnh xe là mô hình 3D đã render sẵn (res/drawable-nodpi/car_topdown.png).
 * Mỗi bánh có vòng màu theo áp suất; vòng nhấp nháy khi bất thường. Nhãn nằm bên ngoài thân xe.
 * Đường kẻ phía sau chạy theo tốc độ GPS.
 */
class TpmsView(ctx: Context, private val dark: Boolean) : View(ctx) {

    var speedKmh = 0f
    private var scroll = 0f
    private var lastFrame = 0L

    private val density = resources.displayMetrics.density
    private fun d(v: Float) = v * density

    private val carBmp: Bitmap? by lazy {
        try {
            BitmapFactory.decodeResource(resources, R.drawable.car_topdown)
        } catch (e: Exception) {
            null
        }
    }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val rect = RectF()

    // tâm mỗi bánh, tính theo tỷ lệ của ảnh (đo từ mô hình đã render)
    private val fl = floatArrayOf(0.144f, 0.826f)
    private val fr = floatArrayOf(0.859f, 0.826f)
    private val rl = floatArrayOf(0.136f, 0.248f)
    private val rr = floatArrayOf(0.859f, 0.248f)

    private val cBlue = Color.parseColor("#2563FF")
    private val cRed = Color.parseColor("#FF3B3B")
    private val cAmber = Color.parseColor("#FFB020")
    private val cNone = Color.parseColor("#6B7689")

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)   // để bóng sáng của vòng cảnh báo hiển thị đúng
    }

    private fun statusColor(v: Float): Int = when {
        v <= 0f -> cNone
        v < 1.9f -> cRed
        v > 3.2f -> cAmber
        else -> cBlue
    }

    private fun isAlert(v: Float) = v > 0f && (v < 1.9f || v > 3.2f)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.elapsedRealtime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now
        scroll = (scroll + speedKmh * dt * 6f + dt * 20f) % 56f

        val cx = w / 2f
        val cy = h / 2f
        val bmp = carBmp
        val carH = h * 0.86f
        val carW = if (bmp != null) carH * bmp.width / bmp.height else carH * 0.5f
        val left = cx - carW / 2f
        val top = cy - carH / 2f

        // đường kẻ chạy phía sau, vẽ trước để xe nằm lên trên
        road.strokeWidth = d(2f)
        road.color = if (dark) Color.argb(60, 255, 255, 255) else Color.argb(60, 20, 30, 50)
        var yy = -56f + scroll
        while (yy < h) {
            c.drawLine(cx, yy, cx, yy + 28f, road)
            yy += 56f
        }

        if (bmp != null) {
            rect.set(left, top, left + carW, top + carH)
            c.drawBitmap(bmp, null, rect, bmpPaint)
        }

        val pulse = (sin(now / 220.0).toFloat() + 1f) / 2f
        val hw = carW * 0.17f
        val hh = carH * 0.085f
        var alert = false
        alert = drawWheel(c, Tpms.fl, left + fl[0] * carW, top + fl[1] * carH, hw, hh, "TRƯỚC TRÁI", true, left, carW, pulse) || alert
        alert = drawWheel(c, Tpms.fr, left + fr[0] * carW, top + fr[1] * carH, hw, hh, "TRƯỚC PHẢI", false, left, carW, pulse) || alert
        alert = drawWheel(c, Tpms.rl, left + rl[0] * carW, top + rl[1] * carH, hw, hh, "SAU TRÁI", true, left, carW, pulse) || alert
        alert = drawWheel(c, Tpms.rr, left + rr[0] * carW, top + rr[1] * carH, hw, hh, "SAU PHẢI", false, left, carW, pulse) || alert

        if (alert || speedKmh > 0.5f) postInvalidateOnAnimation() else postInvalidateDelayed(400)
    }

    /**
     * Vẽ vòng màu quanh một bánh và nhãn áp suất bên ngoài thân xe.
     * Trả về true nếu áp suất bất thường.
     */
    private fun drawWheel(
        c: Canvas, v: Float, xc: Float, yc: Float, hw: Float, hh: Float,
        name: String, leftSide: Boolean, carLeft: Float, carW: Float, pulse: Float
    ): Boolean {
        val color = statusColor(v)
        val alert = isAlert(v)
        rect.set(xc - hw / 2f - d(3f), yc - hh / 2f - d(3f), xc + hw / 2f + d(3f), yc + hh / 2f + d(3f))
        stroke.strokeWidth = d(4f)
        if (alert) {
            stroke.setShadowLayer(d(12f), 0f, 0f, color)
            stroke.alpha = (170 + 85 * pulse).toInt()
        } else {
            stroke.clearShadowLayer()
            stroke.alpha = 255
        }
        stroke.color = color
        c.drawRoundRect(rect, d(10f), d(10f), stroke)
        stroke.clearShadowLayer()
        stroke.alpha = 255

        text.textAlign = if (leftSide) Paint.Align.RIGHT else Paint.Align.LEFT
        val tx = if (leftSide) carLeft - d(10f) else carLeft + carW + d(10f)
        text.color = if (dark) Color.argb(190, 200, 214, 230) else Color.argb(190, 80, 92, 112)
        text.textSize = d(12f)
        c.drawText(name, tx, yc - d(4f), text)
        text.color = if (v <= 0f) cNone else color
        text.textSize = d(22f)
        val value = if (v <= 0f) "--" else String.format(java.util.Locale.US, "%.1f bar", v)
        c.drawText(value, tx, yc + d(20f), text)
        return alert
    }
}
