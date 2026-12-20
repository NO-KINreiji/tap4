package com.example.tap4.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.example.tap4.core.Config
import com.example.tap4.core.Judgment
import kotlin.math.abs

/** タップのずれの分布。横軸 −55ms（早い）〜 +55ms（遅い）、縦軸はその回数。 */
class HistogramView(context: Context, private val bins: IntArray) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val padL = 14 * d
        val padR = 14 * d
        val padT = 36 * d
        val padB = 48 * d
        val w = width - padL - padR
        val h = height - padT - padB
        val n = bins.size
        var maxV = 1
        for (v in bins) if (v > maxV) maxV = v
        val bw = w / n

        p.style = Paint.Style.FILL
        p.color = 0x55FFFFFF
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 16 * d, 16 * d, p)

        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.LEFT
        p.textSize = 14 * d
        p.color = Palette.INK
        canvas.drawText("TAP TIMING", padL, 24 * d, p)

        for (i in 0 until n) {
            val v = bins[i]
            if (v <= 0) continue
            val ms = abs(-55f + 5f * i + 2.5f)
            val j = when {
                ms <= 25f -> Judgment.PERFECT_PLUS
                ms <= 40f -> Judgment.PERFECT
                ms <= 50f -> Judgment.GREAT
                else -> Judgment.GOOD
            }
            val bh = h * v / maxV
            rect.set(padL + i * bw + 1.5f * d, padT + h - bh, padL + (i + 1) * bw - 1.5f * d, padT + h)
            p.color = Palette.judgment(j)
            canvas.drawRoundRect(rect, 3 * d, 3 * d, p)
            p.color = Palette.INK
            p.textAlign = Paint.Align.CENTER
            p.textSize = 11 * d
            canvas.drawText(v.toString(), rect.centerX(), rect.top - 4 * d, p)
        }

        val baseY = padT + h
        p.color = Palette.INK
        p.strokeWidth = 2 * d
        canvas.drawLine(padL, baseY, padL + w, baseY, p)
        p.color = 0x99FFFFFF.toInt()
        p.strokeWidth = 1.5f * d
        val cx = padL + w / 2
        canvas.drawLine(cx, padT, cx, baseY, p)

        p.color = Palette.INK
        p.textSize = 12 * d
        p.textAlign = Paint.Align.LEFT
        canvas.drawText("-${Config.WINDOW_GOOD_NS / 1_000_000}ms", padL, baseY + 18 * d, p)
        p.textAlign = Paint.Align.CENTER
        canvas.drawText("0", cx, baseY + 18 * d, p)
        p.textAlign = Paint.Align.RIGHT
        canvas.drawText("+${Config.WINDOW_GOOD_NS / 1_000_000}ms", padL + w, baseY + 18 * d, p)
        p.textAlign = Paint.Align.LEFT
        canvas.drawText("FAST", padL, baseY + 38 * d, p)
        p.textAlign = Paint.Align.RIGHT
        canvas.drawText("LATE", padL + w, baseY + 38 * d, p)
    }
}
