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

    private val density = resources.displayMetrics.density
    private fun d(v: Float): Float = v * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private val cyan = Color.parseColor("#00D1FF")
    private val amber = Color.parseColor("#FFB020")
    private val muted = Color.parseColor("#9FB3C8")
    private val lane = Color.parseColor("#D6E4F0")

    private var skyShader: LinearGradient? = null
    private var roadShader: LinearGradient? = null
    private var vignette: RadialGradient? = null
    private var shaderKey = ""

    // Trạng thái đã làm mượt
    private var shownSpeed = 0f
    private var shownHeading = -1f
    private var shownAccel = 0f
    private var pitch = 0f
    private var laneOffset = 0f
    private var lastFrame = 0L

    // Vệt gió ở hai bên khi chạy nhanh
    private val streakCount = 14
    private val streakPos = FloatArray(streakCount) { it / streakCount.toFloat() }
    private val streakSide = FloatArray(streakCount) { if (it % 2 == 0) -0.85f + (it % 5) * 0.08f else 0.85f - (it % 5) * 0.08f }

    private val compass = arrayOf("B", "ĐB", "Đ", "ĐN", "N", "TN", "T", "TB")

    private fun dirName(deg: Float) = compass[((deg + 22.5f) / 45f).toInt() % 8]

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = Color.red(a) + (Color.red(b) - Color.red(a)) * k
        val g = Color.green(a) + (Color.green(b) - Color.green(a)) * k
        val bl = Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k
        return Color.rgb(r.toInt(), g.toInt(), bl.toInt())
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = System.currentTimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now

        // ----- làm mượt tốc độ, gia tốc, nghiêng và hướng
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
        for (i in 0 until streakCount) {
            streakPos[i] = (streakPos[i] + shownSpeed * dt * 0.12f) % 1f
        }

        val horizon = h * 0.24f + pitch * d(1f)
        val cx = w / 2f
        val topHalf = w * 0.05f
        val botHalf = w * 0.46f
        fun halfAt(y: Float) = topHalf + (botHalf - topHalf) * ((y - horizon) / (h - horizon))
        ensureShaders(w, h, horizon)

        // màu nhấn đổi từ xanh sang hổ phách khi vượt 100 km/h
        val accent = lerpColor(cyan, amber, (shownSpeed - 100f) / 60f)

        // ----- bầu trời và mặt đường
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

        // ----- sương ở chân trời
        fill.color = Color.argb(120, 40, 70, 95)
        canvas.drawRect(0f, horizon - d(4f), w, horizon + d(12f), fill)

        // ----- vệt gió hai bên khi chạy nhanh
        if (shownSpeed > 55f) {
            val alphaScale = ((shownSpeed - 55f) / 60f).coerceIn(0f, 1f)
            stroke.strokeWidth = d(1.5f)
            stroke.color = Color.WHITE
            for (i in 0 until streakCount) {
                val t = streakPos[i]
                val tail = t * t
                val dirX = streakSide[i]
                val p0x = cx + dirX * botHalf * tail
                val p0y = horizon + (h - horizon) * tail
                val len = 0.18f * tail
                val p1x = cx + dirX * botHalf * (tail + len)
                val p1y = horizon + (h - horizon) * (tail + len)
                stroke.alpha = (120 * alphaScale * t).toInt()
                canvas.drawLine(p0x, p0y, p1x, p1y, stroke)
            }
            stroke.alpha = 255
        }

        // ----- mép đường có viền sáng theo màu nhấn
        stroke.strokeWidth = d(2.5f)
        stroke.color = accent
        canvas.drawLine(cx - topHalf, horizon, cx - botHalf, h, stroke)
        canvas.drawLine(cx + topHalf, horizon, cx + botHalf, h, stroke)

        // ----- vạch phân làn: vạch đứt chạy theo tốc độ, nhỏ và mờ dần về xa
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
                fill.color = lane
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

        // ----- xe nhìn từ phía sau
        val carW = w * 0.27f
        val carH = carW * 0.62f
        val bottom = h - d(20f) + pitch * d(0.5f)
        val braking = shownAccel < -1.5f

        fill.color = Color.argb(110, 0, 0, 0)
        rect.set(cx - carW * 0.6f, bottom - d(4f), cx + carW * 0.6f, bottom + d(6f))
        canvas.drawOval(rect, fill)

        fill.color = Color.parseColor("#2E4054")
        rect.set(cx - carW * 0.36f, bottom - carH, cx + carW * 0.36f, bottom - carH * 0.45f)
        canvas.drawRoundRect(rect, d(12f), d(12f), fill)

        fill.color = Color.parseColor("#0F1A24")
        rect.set(cx - carW * 0.29f, bottom - carH * 0.92f, cx + carW * 0.29f, bottom - carH * 0.62f)
        canvas.drawRoundRect(rect, d(8f), d(8f), fill)

        fill.color = Color.parseColor("#3A4F63")
        rect.set(cx - carW / 2f, bottom - carH * 0.6f, cx + carW / 2f, bottom)
        canvas.drawRoundRect(rect, d(10f), d(10f), fill)

        stroke.strokeWidth = d(1.5f)
        stroke.color = Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawRoundRect(rect, d(10f), d(10f), stroke)

        fill.color = if (braking) Color.parseColor("#FF3B3B") else Color.parseColor("#7A1E1E")
        rect.set(cx - carW * 0.46f, bottom - carH * 0.52f, cx - carW * 0.26f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), fill)
        rect.set(cx + carW * 0.26f, bottom - carH * 0.52f, cx + carW * 0.46f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), fill)

        // ----- vignette làm tối mép khung
        vignette?.let {
            fill.shader = it
            canvas.drawRect(0f, 0f, w, h, fill)
            fill.shader = null
        }

        // ----- la bàn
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
            val tipX = ccx + (cr * 0.7f * sin(rad)).toFloat()
            val tipY = ccy - (cr * 0.7f * cos(rad)).toFloat()
            stroke.strokeWidth = d(2.5f)
            stroke.color = accent
            canvas.drawLine(ccx, ccy, tipX, tipY, stroke)
        }

        // ----- chữ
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
