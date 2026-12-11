package com.devin.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Khung đường 3D kiểu ADAS, minh họa theo tốc độ và hướng GPS.
 * KHÔNG phải dữ liệu nhận diện làn đường của camera ADAS.
 */
class RoadView(context: Context) : View(context) {

    var speedKmh: Float = 0f
    var headingDeg: Float = -1f
    var hasFix: Boolean = false
    var accuracyM: Float = 0f
    var demo: Boolean = false
    var effects: Boolean = true

    private val density = resources.displayMetrics.density
    private fun d(v: Float): Float = v * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val bodyPath = Path()
    private val rect = RectF()

    private val cyan = Color.parseColor("#2563FF")
    private val amber = Color.parseColor("#FFB020")
    private val muted = Color.parseColor("#9FB3C8")
    private val laneColor = Color.parseColor("#D6E4F0")

    private var skyShader: LinearGradient? = null
    private var roadShader: LinearGradient? = null
    private var carShader: LinearGradient? = null
    private var vignette: RadialGradient? = null
    private var shaderKey = ""

    private var shownSpeed = 0f
    private var shownHeading = -1f
    private var shownAccel = 0f
    private var pitch = 0f
    private var laneOffset = 0f
    private var lastFrame = 0L

    private val streakCount = 14
    private val streakPos = FloatArray(streakCount) { it / streakCount.toFloat() }
    private val streakSide = FloatArray(streakCount) {
        if (it % 2 == 0) -0.85f + (it % 5) * 0.08f else 0.85f - (it % 5) * 0.08f
    }

    private val compass = arrayOf("B", "ĐB", "Đ", "ĐN", "N", "TN", "T", "TB")
    private fun dirName(deg: Float) = compass[((deg + 22.5f) / 45f).toInt() % 8]

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        )
    }

    private fun lerpAngle(from: Float, to: Float, t: Float): Float {
        val diff = ((to - from + 540f) % 360f) - 180f
        return (from + diff * t + 360f) % 360f
    }

    private fun ensureShaders(w: Float, h: Float, horizon: Float) {
        val key = "${w.toInt()}x${h.toInt()}"
        if (key == shaderKey) return
        shaderKey = key
        skyShader = LinearGradient(0f, 0f, 0f, horizon,
            Color.parseColor("#05080C"), Color.parseColor("#14222E"), Shader.TileMode.CLAMP)
        roadShader = LinearGradient(0f, horizon, 0f, h,
            Color.parseColor("#1A2530"), Color.parseColor("#33465A"), Shader.TileMode.CLAMP)
        vignette = RadialGradient(w / 2f, h * 0.55f, maxOf(w, h) * 0.75f,
            intArrayOf(Color.TRANSPARENT, Color.argb(200, 4, 7, 11)),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
    }

    /**
     * Xe nhìn từ phía sau, vẽ bằng đường cong.
     * Toạ độ theo đơn vị [carW]: x từ -0.5 đến 0.5, y âm là lên trên, gốc tại mép dưới giữa xe.
     */
    /**
     * Xe thể thao nhìn từ phía sau: thân thấp, vai rộng, kính tối, đèn hậu LED, cản và ống xả kép.
     * Vẽ bằng đường cong; đèn sáng đỏ khi phanh.
     */
    private fun drawCar(c: Canvas, cx: Float, bottom: Float, carW: Float, braking: Boolean, accent: Int) {
        val sy = carW * 0.55f
        fun x(v: Float) = cx + v * carW
        fun y(v: Float) = bottom + v * sy

        // bóng đổ dưới xe
        fill.shader = null
        fill.color = Color.argb(150, 0, 0, 0)
        rect.set(x(-0.62f), y(0f) - d(4f), x(0.62f), y(0f) + d(10f))
        c.drawOval(rect, fill)

        // thân xe: vai rộng, mui thấp, đuôi cắt
        bodyPath.reset()
        bodyPath.moveTo(x(-0.50f), y(-0.04f))
        bodyPath.lineTo(x(-0.52f), y(-0.20f))
        bodyPath.cubicTo(x(-0.52f), y(-0.30f), x(-0.46f), y(-0.36f), x(-0.36f), y(-0.38f))
        bodyPath.lineTo(x(0.36f), y(-0.38f))
        bodyPath.cubicTo(x(0.46f), y(-0.36f), x(0.52f), y(-0.30f), x(0.52f), y(-0.20f))
        bodyPath.lineTo(x(0.50f), y(-0.04f))
        bodyPath.cubicTo(x(0.48f), y(0.0f), x(0.44f), y(0.0f), x(0.40f), y(0.0f))
        bodyPath.lineTo(x(-0.40f), y(0.0f))
        bodyPath.cubicTo(x(-0.44f), y(0.0f), x(-0.48f), y(0.0f), x(-0.50f), y(-0.04f))
        bodyPath.close()
        fill.shader = LinearGradient(0f, y(-0.38f), 0f, y(0f),
            intArrayOf(Color.parseColor("#7F93AE"), Color.parseColor("#2C3A4D"), Color.parseColor("#121A24")),
            null, Shader.TileMode.CLAMP)
        c.drawPath(bodyPath, fill)
        fill.shader = null

        // cabin và kính tối
        path.reset()
        path.moveTo(x(-0.30f), y(-0.37f))
        path.cubicTo(x(-0.24f), y(-0.50f), x(-0.14f), y(-0.55f), x(0.0f), y(-0.55f))
        path.cubicTo(x(0.14f), y(-0.55f), x(0.24f), y(-0.50f), x(0.30f), y(-0.37f))
        path.close()
        fill.shader = LinearGradient(0f, y(-0.55f), 0f, y(-0.37f),
            intArrayOf(Color.parseColor("#2B3B50"), Color.parseColor("#070B12")), null, Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        fill.shader = null
        stroke.strokeWidth = d(1.6f)
        stroke.color = Color.argb(70, 255, 255, 255)
        c.drawLine(x(-0.20f), y(-0.50f), x(-0.08f), y(-0.42f), stroke)

        // đường gân trên nắp cốp
        stroke.strokeWidth = d(1.2f)
        stroke.color = Color.argb(60, 255, 255, 255)
        c.drawLine(x(-0.46f), y(-0.18f), x(0.46f), y(-0.18f), stroke)

        // đèn hậu LED
        val lit = braking
        fill.color = if (lit) Color.parseColor("#FF3B3B") else Color.parseColor("#8E1E1E")
        if (lit && effects) {
            fill.alpha = 90
            rect.set(x(-0.52f), y(-0.31f), x(-0.10f), y(-0.21f)); c.drawRoundRect(rect, d(8f), d(8f), fill)
            rect.set(x(0.10f), y(-0.31f), x(0.52f), y(-0.21f)); c.drawRoundRect(rect, d(8f), d(8f), fill)
            fill.alpha = 255
        }
        rect.set(x(-0.47f), y(-0.29f), x(-0.14f), y(-0.23f)); c.drawRoundRect(rect, d(3f), d(3f), fill)
        rect.set(x(0.14f), y(-0.29f), x(0.47f), y(-0.23f)); c.drawRoundRect(rect, d(3f), d(3f), fill)
        fill.color = if (lit) Color.parseColor("#FF6A6A") else Color.argb(90, 255, 60, 60)
        rect.set(x(-0.14f), y(-0.275f), x(0.14f), y(-0.245f)); c.drawRoundRect(rect, d(2f), d(2f), fill)

        // cản sau và khuếch tán gió
        fill.color = Color.parseColor("#0D1218")
        path.reset()
        path.moveTo(x(-0.42f), y(-0.10f))
        path.lineTo(x(0.42f), y(-0.10f))
        path.lineTo(x(0.46f), y(-0.02f))
        path.lineTo(x(-0.46f), y(-0.02f))
        path.close()
        c.drawPath(path, fill)

        // ống xả kép
        fill.color = Color.parseColor("#C8D3DE")
        c.drawCircle(x(-0.22f), y(-0.06f), d(3.5f), fill)
        c.drawCircle(x(0.22f), y(-0.06f), d(3.5f), fill)

        // bánh sau lộ ra hai bên
        for (sx in floatArrayOf(-0.46f, 0.46f)) {
            fill.color = Color.parseColor("#0B0F14")
            rect.set(x(sx - 0.09f), y(-0.10f), x(sx + 0.09f), y(0.02f))
            c.drawRoundRect(rect, d(5f), d(5f), fill)
            fill.color = Color.parseColor("#A9B6C6")
            rect.set(x(sx - 0.04f), y(-0.07f), x(sx + 0.04f), y(-0.01f))
            c.drawRoundRect(rect, d(2f), d(2f), fill)
        }

        // viền màu nhấn
        stroke.strokeWidth = d(1.6f)
        stroke.color = Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent))
        c.drawPath(bodyPath, stroke)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = System.currentTimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now

        val target = if (demo) 40f + 35f * sin(now / 2500.0).toFloat() else speedKmh
        val prev = shownSpeed
        shownSpeed += (target - shownSpeed) * (1f - exp(-dt * 3f))
        shownAccel = if (dt > 0f) (shownSpeed - prev) / dt else 0f
        val targetPitch = (-shownAccel * 0.02f).coerceIn(-3f, 3f)
        pitch += (targetPitch - pitch) * (1f - exp(-dt * 5f))
        if (headingDeg >= 0f) {
            shownHeading = if (shownHeading < 0f) headingDeg
            else lerpAngle(shownHeading, headingDeg, 1f - exp(-dt * 4f))
        }
        laneOffset = (laneOffset + shownSpeed * dt * 0.025f) % 1f
        for (i in 0 until streakCount) streakPos[i] = (streakPos[i] + shownSpeed * dt * 0.12f) % 1f

        val horizon = h * 0.24f + pitch * d(1f)
        val cx = w / 2f
        val topHalf = w * 0.05f
        val botHalf = w * 0.46f
        fun halfAt(y: Float) = topHalf + (botHalf - topHalf) * ((y - horizon) / (h - horizon))
        ensureShaders(w, h, horizon)

        val accent = lerpColor(cyan, amber, (shownSpeed - 100f) / 60f)

        // bầu trời và mặt đường
        fill.shader = skyShader
        canvas.drawRect(0f, 0f, w, horizon, fill)
        fill.shader = roadShader
        path.reset()
        path.moveTo(cx - topHalf, horizon)
        path.lineTo(cx + topHalf, horizon)
        path.lineTo(cx + botHalf, h)
        path.lineTo(cx - botHalf, h)
        path.close()
        canvas.drawPath(path, fill)
        fill.shader = null

        fill.color = Color.argb(120, 40, 70, 95)
        canvas.drawRect(0f, horizon - d(4f), w, horizon + d(12f), fill)

        // vệt gió khi chạy nhanh
        if (effects && shownSpeed > 55f) {
            val alphaScale = ((shownSpeed - 55f) / 60f).coerceIn(0f, 1f)
            stroke.strokeWidth = d(1.5f)
            stroke.color = Color.WHITE
            for (i in 0 until streakCount) {
                val t = streakPos[i]
                val tail = t * t
                val dirX = streakSide[i]
                stroke.alpha = (120 * alphaScale * t).toInt()
                canvas.drawLine(
                    cx + dirX * botHalf * tail, horizon + (h - horizon) * tail,
                    cx + dirX * botHalf * (tail + 0.18f * tail), horizon + (h - horizon) * (tail + 0.18f * tail),
                    stroke
                )
            }
            stroke.alpha = 255
        }

        // mép đường
        stroke.strokeWidth = d(2.5f)
        stroke.color = accent
        canvas.drawLine(cx - topHalf, horizon, cx - botHalf, h, stroke)
        canvas.drawLine(cx + topHalf, horizon, cx + botHalf, h, stroke)

        // vạch phân làn
        val segs = 10
        for (laneX in floatArrayOf(-0.34f, 0.34f)) {
            for (i in 0 until segs) {
                val u0 = (i + laneOffset) / segs
                if (u0 >= 1f) continue
                val u1 = minOf(u0 + 0.5f / segs, 1f)
                val y0 = horizon + (h - horizon) * u0 * u0
                val y1 = horizon + (h - horizon) * u1 * u1
                val x0 = cx + laneX * halfAt(y0)
                val x1 = cx + laneX * halfAt(y1)
                val w0 = d(0.8f) + d(5f) * u0
                val w1 = d(0.8f) + d(5f) * u1
                fill.color = laneColor
                fill.alpha = (255 * u0).toInt().coerceIn(30, 255)
                path.reset()
                path.moveTo(x0 - w0 / 2f, y0)
                path.lineTo(x0 + w0 / 2f, y0)
                path.lineTo(x1 + w1 / 2f, y1)
                path.lineTo(x1 - w1 / 2f, y1)
                path.close()
                canvas.drawPath(path, fill)
            }
        }
        fill.alpha = 255

        // xe
        val carW = w * 0.30f
        val bottom = h - d(20f) + pitch * d(0.5f)
        drawCar(canvas, cx, bottom, carW, shownAccel < -1.5f, accent)

        vignette?.let {
            fill.shader = it
            canvas.drawRect(0f, 0f, w, h, fill)
            fill.shader = null
        }

        // la bàn
        val cr = d(26f)
        val ccx = w - d(18f) - cr
        val ccy = d(26f) + cr
        fill.color = Color.argb(120, 10, 16, 22)
        canvas.drawCircle(ccx, ccy, cr, fill)
        stroke.strokeWidth = d(1f)
        stroke.color = muted
        canvas.drawCircle(ccx, ccy, cr, stroke)
        if (shownHeading >= 0f) {
            val rad = Math.toRadians(shownHeading.toDouble())
            stroke.strokeWidth = d(2.5f)
            stroke.color = accent
            canvas.drawLine(ccx, ccy,
                ccx + (cr * 0.7f * sin(rad)).toFloat(), ccy - (cr * 0.7f * cos(rad)).toFloat(), stroke)
        }

        // chữ
        text.textAlign = Paint.Align.LEFT
        text.color = Color.WHITE
        text.isFakeBoldText = true
        text.textSize = d(40f)
        val speedStr = shownSpeed.toInt().toString()
        canvas.drawText(speedStr, d(10f), d(44f), text)
        val sw = text.measureText(speedStr)
        text.isFakeBoldText = false
        text.textSize = d(14f)
        text.color = muted
        canvas.drawText("km/h", d(10f) + sw + d(6f), d(44f), text)

        text.textAlign = Paint.Align.RIGHT
        text.textSize = d(14f)
        text.color = accent
        val hd = if (shownHeading >= 0f) dirName(shownHeading) + " " + shownHeading.toInt() + "°" else "--"
        canvas.drawText(hd, ccx - cr - d(8f), ccy + d(5f), text)

        text.textAlign = Paint.Align.LEFT
        text.textSize = d(12f)
        text.color = muted
        val status = when {
            demo -> "DEMO (chạm để tắt)"
            hasFix -> "GPS ±" + accuracyM.toInt() + " m"
            else -> "Chờ GPS (chạm để xem thử)"
        }
        canvas.drawText(status, d(10f), h - d(8f), text)

        val animating = demo || abs(shownSpeed - target) > 0.05f || shownSpeed > 0.5f || abs(shownAccel) > 0.1f
        if (animating) postInvalidateOnAnimation() else postInvalidateDelayed(120L)
    }
}
