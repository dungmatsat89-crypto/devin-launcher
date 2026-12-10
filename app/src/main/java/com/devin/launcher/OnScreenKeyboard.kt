package com.devin.launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Bàn phím riêng của DEVIN. Chiều rộng do người gọi giới hạn (không vượt khung làm việc),
 * nằm trong bố cục nên không che và không đẩy thanh điều hướng.
 */
class OnScreenKeyboard(
    private val ctx: Context,
    private val dark: Boolean,
    widthPx: Int,
    private val onText: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onClear: () -> Unit,
    private val onDone: () -> Unit
) : LinearLayout(ctx) {

    private val keyH = UI.dp(ctx, 60)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        val pad = UI.dp(ctx, 14)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = UI.dp(ctx, 28).toFloat()
            setColor(if (dark) Color.argb(236, 24, 32, 46) else Color.argb(240, 255, 255, 255))
        }
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890").forEach { r ->
            addView(row(r.map { c -> key(c.toString(), 1f, false) { onText(c.toString()) } }))
        }
        addView(row(listOf(
            key("Xóa hết", 1.5f, false) { onClear() },
            key("Dấu cách", 4f, false) { onText(" ") },
            key("⌫", 1.5f, false) { onBackspace() },
            key("Xong", 1.5f, true) { onDone() }
        )))
    }

    private fun row(views: List<View>): LinearLayout = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        views.forEach { addView(it, LinearLayout.LayoutParams(0, keyH, 1f).apply { setMargins(UI.dp(ctx, 4), UI.dp(ctx, 4), UI.dp(ctx, 4), UI.dp(ctx, 4)) }) }
    }.also { it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }

    private fun key(label: String, weight: Float, primary: Boolean, action: () -> Unit): TextView = TextView(ctx).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (weight > 1f) 19f else 24f)
        setTextColor(if (primary) Color.WHITE else UI.textColor(dark))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = UI.dp(ctx, 18).toFloat()
            setColor(if (primary) UI.ACCENT else if (dark) Color.argb(60, 255, 255, 255) else Color.argb(40, 120, 135, 155))
        }
        isClickable = true
        setOnClickListener { action() }
        UI.pressable(this)
    }
}
