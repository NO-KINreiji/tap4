package com.example.tap4.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.example.tap4.core.Judgment

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

object Palette {
    val SKY: Int = 0xFF8EC9FF.toInt()
    val PINK: Int = 0xFFFFB6D9.toInt()
    val INK: Int = 0xFF35507A.toInt()
    val GOLD: Int = 0xFFFFC53D.toInt()
    val CYAN: Int = 0xFF4FC3F7.toInt()

    fun judgment(j: Judgment): Int = when (j) {
        Judgment.PERFECT_PLUS -> 0xFFFFC53D.toInt()
        Judgment.PERFECT -> 0xFFFF6FB5.toInt()
        Judgment.GREAT -> 0xFF39B6FF.toInt()
        Judgment.GOOD -> 0xFF4CD08B.toInt()
        Judgment.MISS -> 0xFFFF5C5C.toInt()
    }
}

fun skyPinkBackground(): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Palette.SKY, Palette.PINK))

fun Context.tv(text: String, sp: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    t.setTextColor(color)
    if (bold) t.typeface = Typeface.DEFAULT_BOLD
    t.gravity = Gravity.CENTER
    t.setShadowLayer(6f, 0f, 2f, 0x66000000)
    return t
}

fun Context.pillButton(text: String, sp: Float = 20f, onClick: () -> Unit): Button {
    val b = Button(this)
    b.text = text
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    b.setTextColor(Palette.INK)
    b.isAllCaps = false
    val bg = GradientDrawable()
    bg.cornerRadius = dpf(28f)
    bg.setColor(0xEEFFFFFF.toInt())
    b.background = bg
    b.setPadding(dp(24f), dp(8f), dp(24f), dp(8f))
    b.setOnClickListener { onClick() }
    return b
}
