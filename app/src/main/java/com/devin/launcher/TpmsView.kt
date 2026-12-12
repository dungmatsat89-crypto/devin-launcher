package com.devin.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * Áp suất lốp: xe SUV bạc nhìn từ trên xuống, toạ độ vẽ theo mẫu 420×520.
 * Lốp đổi màu theo áp suất và nhấp nháy khi bất thường. Đường kẻ phía sau chạy theo tốc độ GPS.
 */
class TpmsView(ctx: Context, private val dark: Boolean) : View(ctx) {

    var speedKmh = 0f
    private var scroll = 0f
    private var lastFrame = 0L

    private val density = resources.displayMetrics.density
    private fun d(v: Float) = v * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val path = Path()
    private val rect = RectF()

    private val cBlue = Color.parseColor("#2563FF")
    private val cRed = Color.parseColor("#FF3B3B")
    private val cAmber = Color.parseColor("#FFB020")
    private val cNone = Color.parseColor("#6B7689")

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)   // để bóng sáng của lốp hiển thị đúng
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
        val carH = h * 0.86f
        val carW = minOf(carH * 0.40f, w * 0.52f)
        val left = cx - carW / 2f
        val top = cy - carH / 2f
        val sx = carW / 168f
        val sy = carH / 458f
        fun px(x: Float) = left + (x - 126f) * sx
        fun py(y: Float) = top + (y - 28f) * sy

        // đường kẻ chạy phía sau
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = d(2f)
        stroke.color = if (dark) Color.argb(60, 255, 255, 255) else Color.argb(60, 20, 30, 50)
        var yy = -56f + scroll
        while (yy < h) {
            c.drawLine(cx, yy, cx, yy + 28f, stroke)
            yy += 56f
        }

        // bóng đổ dưới xe
        fill.shader = null
        fill.color = Color.argb(80, 0, 0, 0)
        rect.set(px(96f), py(470f), px(324f), py(500f))
        c.drawOval(rect, fill)

        // thân xe SUV: đầu xe và đuôi xe bo tròn, vai rộng
        path.reset()
        path.moveTo(px(176f), py(42f))
        path.quadTo(px(210f), py(28f), px(244f), py(42f))
        path.quadTo(px(272f), py(70f), px(286f), py(112f))
        path.quadTo(px(294f), py(140f), px(294f), py(170f))
        path.lineTo(px(294f), py(410f))
        path.quadTo(px(294f), py(458f), px(258f), py(478f))
        path.quadTo(px(234f), py(486f), px(210f), py(486f))
        path.quadTo(px(186f), py(486f), px(162f), py(478f))
        path.quadTo(px(126f), py(458f), px(126f), py(410f))
        path.lineTo(px(126f), py(170f))
        path.quadTo(px(126f), py(140f), px(134f), py(112f))
        path.quadTo(px(148f), py(70f), px(176f), py(42f))
        path.close()
        fill.shader = LinearGradient(px(126f), 0f, px(294f), 0f,
            intArrayOf(Color.parseColor("#AEBBCB"), Color.parseColor("#FFFFFF"), Color.parseColor("#9AA8BA")),
            null, Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        fill.shader = null
        stroke.strokeWidth = d(1.4f)
        stroke.color = Color.argb(150, 110, 125, 145)
        c.drawPath(path, stroke)

        // gương chiếu hậu
        fill.color = Color.parseColor("#7D8CA0")
        rect.set(px(112f), py(166f), px(128f), py(184f)); c.drawRoundRect(rect, d(5f), d(5f), fill)
        rect.set(px(292f), py(166f), px(308f), py(184f)); c.drawRoundRect(rect, d(5f), d(5f), fill)

        // vòm bánh xe tối
        fill.color = Color.parseColor("#0B0F14")
        rect.set(px(98f), py(102f), px(136f), py(198f)); c.drawRoundRect(rect, d(14f), d(14f), fill)
        rect.set(px(284f), py(102f), px(322f), py(198f)); c.drawRoundRect(rect, d(14f), d(14f), fill)
        rect.set(px(98f), py(322f), px(136f), py(418f)); c.drawRoundRect(rect, d(14f), d(14f), fill)
        rect.set(px(284f), py(322f), px(322f), py(418f)); c.drawRoundRect(rect, d(14f), d(14f), fill)

        // kính chắn gió
        path.reset()
        path.moveTo(px(150f), py(176f))
        path.quadTo(px(210f), py(128f), px(270f), py(176f))
        path.lineTo(px(258f), py(204f))
        path.quadTo(px(210f), py(190f), px(162f), py(204f))
        path.close()
        fill.shader = LinearGradient(0f, py(128f), 0f, py(204f),
            intArrayOf(Color.parseColor("#5C6E84"), Color.parseColor("#0E151E")), null, Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        fill.shader = null

        // nóc kính tối
        rect.set(px(152f), py(200f), px(268f), py(330f))
        fill.shader = LinearGradient(0f, py(200f), 0f, py(330f),
            intArrayOf(Color.parseColor("#2A3645"), Color.parseColor("#0A1018")), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, sx * 26f, sx * 26f, fill)
        fill.shader = null

        // kính sau
        path.reset()
        path.moveTo(px(156f), py(338f))
        path.quadTo(px(210f), py(352f), px(264f), py(338f))
        path.lineTo(px(258f), py(372f))
        path.quadTo(px(210f), py(384f), px(162f), py(372f))
        path.close()
        fill.color = Color.parseColor("#0E151E")
        c.drawPath(path, fill)

        // đường gân capô
        stroke.strokeWidth = d(1.2f)
        stroke.color = Color.argb(70, 110, 125, 145)
        c.drawLine(px(210f), py(70f), px(210f), py(120f), stroke)

        // đèn trước (trắng ấm) và đèn sau (đỏ)
        fill.color = Color.parseColor("#FFF7C2")
        rect.set(px(164f), py(54f), px(196f), py(66f)); c.drawRoundRect(rect, d(4f), d(4f), fill)
        rect.set(px(224f), py(54f), px(256f), py(66f)); c.drawRoundRect(rect, d(4f), d(4f), fill)
        fill.color = Color.parseColor("#D7263D")
        rect.set(px(150f), py(462f), px(196f), py(472f)); c.drawRoundRect(rect, d(4f), d(4f), fill)
        rect.set(px(224f), py(462f), px(270f), py(472f)); c.drawRoundRect(rect, d(4f), d(4f), fill)

        // bốn lốp và nhãn áp suất
        val tyreW = px(124f) - px(104f)
        val tyreH = py(190f) - py(110f)
        val pulse = (sin(now / 220.0).toFloat() + 1f) / 2f
        var alert = false
        alert = drawWheel(c, Tpms.fl, px(114f), py(150f), tyreW, tyreH, "TRƯỚC TRÁI", true, pulse) || alert
        alert = drawWheel(c, Tpms.fr, px(306f), py(150f), tyreW, tyreH, "TRƯỚC PHẢI", false, pulse) || alert
        alert = drawWheel(c, Tpms.rl, px(114f), py(370f), tyreW, tyreH, "SAU TRÁI", true, pulse) || alert
        alert = drawWheel(c, Tpms.rr, px(306f), py(370f), tyreW, tyreH, "SAU PHẢI", false, pulse) || alert

        if (alert || speedKmh > 0.5f) postInvalidateOnAnimation() else postInvalidateDelayed(400)
    }

    /** Vẽ một lốp và nhãn của nó. Trả về true nếu áp suất bất thường. */
    private fun drawWheel(
        c: Canvas, v: Float, xc: Float, yc: Float, tw: Float, th: Float,
        name: String, leftSide: Boolean, pulse: Float
    ): Boolean {
        val color = statusColor(v)
        val alert = isAlert(v)
        rect.set(xc - tw / 2f, yc - th / 2f, xc + tw / 2f, yc + th / 2f)
        if (alert) {
            fill.setShadowLayer(d(14f), 0f, 0f, color)
            fill.alpha = (170 + 85 * pulse).toInt()
        } else {
            fill.clearShadowLayer()
            fill.alpha = 255
        }
        fill.color = color
        c.drawRoundRect(rect, d(8f), d(8f), fill)
        fill.clearShadowLayer()
        fill.alpha = 255

        text.textAlign = if (leftSide) Paint.Align.RIGHT else Paint.Align.LEFT
        val tx = if (leftSide) rect.left - d(12f) else rect.right + d(12f)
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
