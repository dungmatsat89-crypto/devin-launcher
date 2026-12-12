package com.devin.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View

/**
 * Bản đồ sống trong ô pip do DEVIN tự vẽ: đường phố trôi theo tốc độ GPS,
 * tuyến đường có nét chạy, vị trí hiện tại nhấp nháy. Đây không phải Google Maps.
 */
class MapPipView(ctx: Context, private val dark: Boolean) : View(ctx) {

    var speedKmh = 0f
    private var scroll = 0f
    private var lastFrame = 0L

    private val density = resources.displayMetrics.density
    private fun d(v: Float) = v * density

    private val road = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val route = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#2563FF")
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)   // để nét đứt của tuyến đường hiển thị đúng
    }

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

        // đường ngang trôi xuống theo tốc độ
        val hStep = d(90f)
        scroll = (scroll + dt * d(18f) + speedKmh * dt * d(1.2f)) % hStep
        road.color = if (dark) Color.argb(110, 120, 150, 180) else Color.argb(170, 255, 255, 255)
        road.strokeWidth = d(14f)
        var y = scroll - hStep
        while (y < h + hStep) {
            c.drawLine(0f, y, w, y, road)
            y += hStep
        }

        // đường dọc
        val vStep = d(150f)
        val vOff = (scroll * 0.6f) % vStep
        road.strokeWidth = d(10f)
        var x = -vStep + vOff
        while (x < w + vStep) {
            c.drawLine(x, 0f, x, h, road)
            x += vStep
        }

        // tuyến đường: nét đứt chạy về phía trước
        route.strokeWidth = d(7f)
        val phase = (now % 1200L) / 1200f
        route.pathEffect = DashPathEffect(floatArrayOf(d(16f), d(14f)), -phase * d(30f))
        path.reset()
        path.moveTo(w * 0.08f, h * 0.78f)
        path.cubicTo(w * 0.30f, h * 0.55f, w * 0.45f, h * 0.90f, w * 0.70f, h * 0.45f)
        path.quadTo(w * 0.82f, h * 0.22f, w * 0.95f, h * 0.12f)
        c.drawPath(path, route)

        // vị trí hiện tại: vòng sáng nhấp nháy
        val pulse = (Math.sin(now / 350.0).toFloat() + 1f) / 2f
        dot.color = Color.argb(90, 37, 99, 255)
        c.drawCircle(w * 0.5f, h * 0.5f, d(10f) + d(8f) * pulse, dot)
        dot.color = Color.parseColor("#2563FF")
        c.drawCircle(w * 0.5f, h * 0.5f, d(7f), dot)
        dot.color = Color.WHITE
        c.drawCircle(w * 0.5f, h * 0.5f, d(3f), dot)

        postInvalidateDelayed(50)   // khoảng 20 hình mỗi giây, đủ mượt mà vẫn tiết kiệm pin
    }
}
