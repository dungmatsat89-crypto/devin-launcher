package com.devin.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View

/**
 * Khung nhìn đường 3D kiểu ADAS: vạch đường chạy theo tốc độ GPS, xe nhìn từ phía sau.
 * Đây là hình ảnh minh họa theo tốc độ/hướng thật từ GPS, KHÔNG phải dữ liệu nhận diện của camera ADAS.
 */
class RoadView(context: Context) : View(context) {

    var speedKmh: Float = 0f
    var headingDeg: Float = -1f   // -1 = chưa có hướng
    var hasFix: Boolean = false
    var demo: Boolean = false

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var offset = 0f
    private var lastTime = 0L
    private var shownSpeed = 0f

    private fun d(v: Float): Float = v * density

    private fun dirName(deg: Float): String {
        val names = arrayOf("B", "ĐB", "Đ", "ĐN", "N", "TN", "T", "TB")
        return names[((deg + 22.5f) / 45f).toInt() % 8]
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = SystemClock.uptimeMillis()
        val dt = if (lastTime == 0L) 0f else ((now - lastTime) / 1000f).coerceAtMost(0.1f)
        lastTime = now

        val target = if (demo) 60f else speedKmh
        shownSpeed += (target - shownSpeed) * (dt * 4f).coerceAtMost(1f)
        offset += shownSpeed / 20f * dt

        val horizon = h * 0.22f
        val cx = w / 2f
        val topHalf = w * 0.07f
        val botHalf = w * 0.48f

        fun halfAt(y: Float): Float =
            topHalf + (botHalf - topHalf) * ((y - horizon) / (h - horizon))

        // ----- mặt đường
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, horizon, 0f, h,
            Color.parseColor("#1E2A36"), Color.parseColor("#2E3E4F"),
            Shader.TileMode.CLAMP
        )
        path.reset()
        path.moveTo(cx - topHalf, horizon)
        path.lineTo(cx + topHalf, horizon)
        path.lineTo(cx + botHalf, h)
        path.lineTo(cx - botHalf, h)
        path.close()
        canvas.drawPath(path, paint)
        paint.shader = null

        // ----- mép đường
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d(3f)
        paint.color = Color.parseColor("#00D1FF")
        canvas.drawLine(cx - topHalf, horizon, cx - botHalf, h, paint)
        canvas.drawLine(cx + topHalf, horizon, cx + botHalf, h, paint)

        // ----- vạch phân làn chạy theo tốc độ
        paint.style = Paint.Style.FILL
        val n = 8
        val frac = offset % 1f
        val lanes = floatArrayOf(-0.33f, 0.33f)
        for (f in lanes) {
            for (i in 0 until n) {
                val u0 = (i + frac) / n
                val u1 = minOf(u0 + 0.5f / n, 1f)
                val y0 = horizon + (h - horizon) * u0 * u0
                val y1 = horizon + (h - horizon) * u1 * u1
                val x0 = cx + f * halfAt(y0)
                val x1 = cx + f * halfAt(y1)
                val w0 = d(1f) + d(5f) * u0
                val w1 = d(1f) + d(5f) * u1
                paint.color = Color.parseColor("#8FA6BA")
                paint.alpha = (255 * u0).toInt().coerceIn(50, 255)
                path.reset()
                path.moveTo(x0 - w0 / 2f, y0)
                path.lineTo(x0 + w0 / 2f, y0)
                path.lineTo(x1 + w1 / 2f, y1)
                path.lineTo(x1 - w1 / 2f, y1)
                path.close()
                canvas.drawPath(path, paint)
            }
        }
        paint.alpha = 255

        // ----- xe nhìn từ phía sau
        val carW = w * 0.28f
        val carH = carW * 0.66f
        val bottom = h - d(22f)

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(90, 0, 0, 0)
        rect.set(cx - carW * 0.6f, bottom - d(6f), cx + carW * 0.6f, bottom + d(8f))
        canvas.drawOval(rect, paint)

        paint.color = Color.parseColor("#2E4054")
        rect.set(cx - carW * 0.37f, bottom - carH, cx + carW * 0.37f, bottom - carH * 0.45f)
        canvas.drawRoundRect(rect, d(12f), d(12f), paint)

        paint.color = Color.parseColor("#0F1A24")
        rect.set(cx - carW * 0.30f, bottom - carH * 0.92f, cx + carW * 0.30f, bottom - carH * 0.62f)
        canvas.drawRoundRect(rect, d(8f), d(8f), paint)

        paint.color = Color.parseColor("#3A4F63")
        rect.set(cx - carW / 2f, bottom - carH * 0.6f, cx + carW / 2f, bottom)
        canvas.drawRoundRect(rect, d(10f), d(10f), paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d(1.5f)
        paint.color = Color.argb(170, 0, 209, 255)
        canvas.drawRoundRect(rect, d(10f), d(10f), paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#FF3B3B")
        rect.set(cx - carW * 0.46f, bottom - carH * 0.52f, cx - carW * 0.26f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), paint)
        rect.set(cx + carW * 0.26f, bottom - carH * 0.52f, cx + carW * 0.46f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), paint)

        // ----- chữ: tốc độ, hướng, trạng thái
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.WHITE
        paint.isFakeBoldText = true
        paint.textSize = d(40f)
        val speedStr = shownSpeed.toInt().toString()
        canvas.drawText(speedStr, d(10f), d(44f), paint)
        val sw = paint.measureText(speedStr)
        paint.isFakeBoldText = false
        paint.textSize = d(14f)
        paint.color = Color.parseColor("#9FB3C8")
        canvas.drawText("km/h", d(10f) + sw + d(6f), d(44f), paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = d(16f)
        paint.color = Color.parseColor("#00D1FF")
        val hd = if (headingDeg >= 0f) dirName(headingDeg) + "  " + headingDeg.toInt() + "°" else "--"
        canvas.drawText(hd, w - d(10f), d(24f), paint)

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = d(12f)
        paint.color = Color.parseColor("#9FB3C8")
        val status = when {
            demo -> "DEMO (chạm để tắt)"
            hasFix -> "GPS"
            else -> "Chờ GPS (chạm để xem thử)"
        }
        canvas.drawText(status, d(10f), h - d(8f), paint)

        val animating = demo || shownSpeed > 0.5f
        postInvalidateDelayed(if (animating) 33L else 250L)
    }
}
