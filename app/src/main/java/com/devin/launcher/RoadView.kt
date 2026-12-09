package com.devin.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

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

    // Bút vẽ và gradient tạo sẵn một lần để giảm giật
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private val cSky = Color.parseColor("#0A1118")
    private val cRoadNear = Color.parseColor("#2E3E4F")
    private val cRoadFar = Color.parseColor("#1A2530")
    private val cHaze = Color.parseColor("#1E2D3B")
    private val cAccent = Color.parseColor("#00D1FF")
    private val cMuted = Color.parseColor("#9FB3C8")
    private val cLane = Color.parseColor("#B8CAD9")
    private val cBrake = Color.parseColor("#FF3B3B")

    private var skyShader: LinearGradient? = null
    private var roadShader: LinearGradient? = null
    private var shaderH = -1

    // Trạng thái đã làm mượt
    private var shownSpeed = 0f
    private var shownHeading = -1f
    private var shownAccel = 0f
    private var pitch = 0f
    private var offset = 0f
    private var lastFrame = 0L

    private val compassNames = arrayOf("B", "ĐB", "Đ", "ĐN", "N", "TN", "T", "TB")

    private fun dirName(deg: Float): String = compassNames[((deg + 22.5f) / 45f).toInt() % 8]

    private fun ensureShaders(h: Float) {
        if (shaderH == h.toInt()) return
        shaderH = h.toInt()
        val horizon = h * 0.22f
        skyShader = LinearGradient(0f, 0f, 0f, horizon, cSky, cHaze, Shader.TileMode.CLAMP)
        roadShader = LinearGradient(0f, horizon, 0f, h, cRoadFar, cRoadNear, Shader.TileMode.CLAMP)
    }

    private fun lerpAngle(from: Float, to: Float, t: Float): Float {
        var diff = ((to - from + 540f) % 360f) - 180f
        return (from + diff * t + 360f) % 360f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = System.nanoTime() / 1_000_000L
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now

        // ---- làm mượt tốc độ và hướng theo thời gian
        val targetSpeed = if (demo) 40f + 35f * kotlin.math.sin(now / 2500.0).toFloat() else speedKmh
        val speedK = 1f - kotlin.math.exp(-dt * 3f)
        val prevSpeed = shownSpeed
        shownSpeed += (targetSpeed - shownSpeed) * speedK
        shownAccel = (shownSpeed - prevSpeed) / maxOf(dt, 0.001f)
        val targetPitch = (-shownAccel * 0.02f).coerceIn(-3f, 3f)
        pitch += (targetPitch - pitch) * (1f - kotlin.math.exp(-dt * 5f))

        if (headingDeg >= 0f) {
            shownHeading = if (shownHeading < 0f) headingDeg
            else lerpAngle(shownHeading, headingDeg, 1f - kotlin.math.exp(-dt * 4f))
        }

        offset = (offset + shownSpeed * dt * 0.02f) % 1f

        ensureShaders(h)

        val horizon = h * 0.22f + pitch * d(1f)
        val cx = w / 2f
        val topHalf = w * 0.06f
        val botHalf = w * 0.46f
        fun halfAt(y: Float): Float = topHalf + (botHalf - topHalf) * ((y - horizon) / (h - horizon))

        // ---- bầu trời
        fillPaint.shader = skyShader
        canvas.drawRect(0f, 0f, w, horizon, fillPaint)
        fillPaint.shader = null

        // ---- mặt đường
        path.reset()
        path.moveTo(cx - topHalf, horizon)
        path.lineTo(cx + topHalf, horizon)
        path.lineTo(cx + botHalf, h)
        path.lineTo(cx - botHalf, h)
        path.close()
        fillPaint.shader = roadShader
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null

        // ---- lớp sương ở chân trời
        fillPaint.color = cHaze
        fillPaint.alpha = 140
        canvas.drawRect(0f, horizon - d(6f), w, horizon + d(10f), fillPaint)
        fillPaint.alpha = 255

        // ---- mép đường có viền sáng
        strokePaint.strokeWidth = d(2.5f)
        strokePaint.color = cAccent
        canvas.drawLine(cx - topHalf, horizon, cx - botHalf, h, strokePaint)
        canvas.drawLine(cx + topHalf, horizon, cx + botHalf, h, strokePaint)

        // ---- vạch phân làn: nhỏ và mờ dần về chân trời, chạy theo tốc độ
        val segs = 10
        for (lane in floatArrayOf(-0.34f, 0.34f)) {
            for (i in 0 until segs) {
                val u0 = (i + offset) / segs
                val u1 = minOf(u0 + 0.5f / segs, 1f)
                if (u0 >= 1f) continue
                val y0 = horizon + (h - horizon) * u0 * u0
                val y1 = horizon + (h - horizon) * u1 * u1
                val x0 = cx + lane * halfAt(y0)
                val x1 = cx + lane * halfAt(y1)
                val w0 = d(0.8f) + d(5f) * u0
                val w1 = d(0.8f) + d(5f) * u1
                fillPaint.color = cLane
                fillPaint.alpha = (255 * u0).toInt().coerceIn(30, 255)
                path.reset()
                path.moveTo(x0 - w0 / 2f, y0)
                path.lineTo(x0 + w0 / 2f, y0)
                path.lineTo(x1 + w1 / 2f, y1)
                path.lineTo(x1 - w1 / 2f, y1)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
        }
        fillPaint.alpha = 255

        // ---- xe nhìn từ phía sau
        val carW = w * 0.27f
        val carH = carW * 0.62f
        val bottom = h - d(20f) + pitch * d(0.5f)
        val braking = shownAccel < -1.5f

        fillPaint.color = Color.argb(90, 0, 0, 0)
        rect.set(cx - carW * 0.6f, bottom - d(4f), cx + carW * 0.6f, bottom + d(6f))
        canvas.drawOval(rect, fillPaint)

        fillPaint.color = Color.parseColor("#2E4054")
        rect.set(cx - carW * 0.36f, bottom - carH, cx + carW * 0.36f, bottom - carH * 0.45f)
        canvas.drawRoundRect(rect, d(12f), d(12f), fillPaint)

        fillPaint.color = Color.parseColor("#0F1A24")
        rect.set(cx - carW * 0.29f, bottom - carH * 0.92f, cx + carW * 0.29f, bottom - carH * 0.62f)
        canvas.drawRoundRect(rect, d(8f), d(8f), fillPaint)

        fillPaint.color = Color.parseColor("#3A4F63")
        rect.set(cx - carW / 2f, bottom - carH * 0.6f, cx + carW / 2f, bottom)
        canvas.drawRoundRect(rect, d(10f), d(10f), fillPaint)

        strokePaint.strokeWidth = d(1.5f)
        strokePaint.color = Color.argb(170, 0, 209, 255)
        canvas.drawRoundRect(rect, d(10f), d(10f), strokePaint)

        fillPaint.color = if (braking) cBrake else Color.parseColor("#7A1E1E")
        rect.set(cx - carW * 0.46f, bottom - carH * 0.52f, cx - carW * 0.26f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), fillPaint)
        rect.set(cx + carW * 0.26f, bottom - carH * 0.52f, cx + carW * 0.46f, bottom - carH * 0.36f)
        canvas.drawRoundRect(rect, d(4f), d(4f), fillPaint)

        // ---- la bàn
        val cr = d(26f)
        val ccx = w - d(20f) - cr
        val ccy = d(30f) + cr
        fillPaint.color = Color.argb(110, 15, 26, 36)
        canvas.drawCircle(ccx, ccy, cr, fillPaint)
        strokePaint.strokeWidth = d(1f)
        strokePaint.color = cMuted
        canvas.drawCircle(ccx, ccy, cr, strokePaint)
        if (shownHeading >= 0f) {
            val rad = Math.toRadians(shownHeading.toDouble())
            val tipX = ccx + (cr * 0.7f * kotlin.math.sin(rad)).toFloat()
            val tipY = ccy - (cr * 0.7f * kotlin.math.cos(rad)).toFloat()
            strokePaint.strokeWidth = d(2.5f)
            strokePaint.color = cAccent
            canvas.drawLine(ccx, ccy, tipX, tipY, strokePaint)
        }

        // ---- chữ
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Color.WHITE
        textPaint.isFakeBoldText = true
        textPaint.textSize = d(40f)
        val speedStr = shownSpeed.toInt().toString()
        canvas.drawText(speedStr, d(10f), d(44f), textPaint)
        val sw = textPaint.measureText(speedStr)
        textPaint.isFakeBoldText = false
        textPaint.textSize = d(14f)
        textPaint.color = cMuted
        canvas.drawText("km/h", d(10f) + sw + d(6f), d(44f), textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = d(14f)
        textPaint.color = cAccent
        val hd = if (shownHeading >= 0f) dirName(shownHeading) + " " + shownHeading.toInt() + "°" else "--"
        canvas.drawText(hd, ccx - cr - d(8f), ccy + d(5f), textPaint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = d(12f)
        textPaint.color = cMuted
        val status = when {
            demo -> "DEMO (chạm để tắt)"
            hasFix -> "GPS ±" + accuracyM.toInt() + " m"
            else -> "Chờ GPS (chạm để xem thử)"
        }
        canvas.drawText(status, d(10f), h - d(8f), textPaint)

        val animating = demo || kotlin.math.abs(shownSpeed - targetSpeed) > 0.05f || shownSpeed > 0.5f
        if (animating) postInvalidateOnAnimation()
    }
}
