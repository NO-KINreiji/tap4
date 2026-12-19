package com.example.tap4.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.example.tap4.core.Judgment
import com.example.tap4.core.Rank
import com.example.tap4.core.ResultData
import com.example.tap4.data.HighScore
import java.util.Locale

private fun rankColor(r: Rank): Int = when (r) {
    Rank.SSS, Rank.SS -> Palette.GOLD
    Rank.S -> 0xFFFF6FB5.toInt()
    Rank.A -> Palette.CYAN
    Rank.B -> 0xFF4CD08B.toInt()
    Rank.C -> 0xFF8A97B0.toInt()
}

fun Context.buildResultView(
    r: ResultData,
    best: HighScore?,
    isNewBest: Boolean,
    onRetry: () -> Unit,
    onSettings: () -> Unit
): View {
    val scroll = ScrollView(this)
    scroll.isFillViewport = true
    scroll.background = skyPinkBackground()

    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(dp(40f), dp(24f), dp(40f), dp(24f))
    scroll.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

    val main = LinearLayout(this)
    main.orientation = LinearLayout.HORIZONTAL
    col.addView(main, LinearLayout.LayoutParams(MATCH, 0, 1f))

    val left = LinearLayout(this)
    left.orientation = LinearLayout.VERTICAL
    left.gravity = Gravity.CENTER_HORIZONTAL
    main.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))

    left.addView(tv("RESULT   BPM ${r.bpm}", 18f, Color.WHITE, true))
    left.addView(tv(String.format(Locale.US, "%07d", r.score), 52f, Color.WHITE, true))
    left.addView(tv(r.rank.label, 80f, rankColor(r.rank), true))
    if (r.allPerfect) {
        left.addView(tv("ALL PERFECT", 30f, Palette.GOLD, true))
    } else if (r.fullCombo) {
        left.addView(tv("FULL COMBO", 30f, Palette.CYAN, true))
    }
    if (isNewBest) {
        left.addView(tv("NEW RECORD", 18f, Palette.GOLD, true))
    } else if (best != null) {
        left.addView(tv("BEST  ${best.score}  ${best.rank}", 16f, Color.WHITE, false))
    }
    left.addView(tv("MAX COMBO  ${r.maxCombo}", 22f, Color.WHITE, true))

    fun row(name: String, value: String, color: Int): View {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        val a = tv(name, 18f, color, true)
        a.gravity = Gravity.START
        val b = tv(value, 18f, Color.WHITE, true)
        b.gravity = Gravity.END
        l.addView(a, LinearLayout.LayoutParams(0, WRAP, 1f))
        l.addView(b, LinearLayout.LayoutParams(0, WRAP, 0.6f))
        return l
    }

    val table = LinearLayout(this)
    table.orientation = LinearLayout.VERTICAL
    for (j in Judgment.values()) {
        table.addView(row(j.label, r.counts[j.ordinal].toString(), Palette.judgment(j)))
    }
    table.addView(row("FAST", r.fast.toString(), 0xFF2F7DFF.toInt()))
    table.addView(row("LATE", r.late.toString(), 0xFFFF5C5C.toInt()))
    val tlp = LinearLayout.LayoutParams(dp(300f), WRAP)
    tlp.topMargin = dp(12f)
    left.addView(table, tlp)

    val hlp = LinearLayout.LayoutParams(0, dp(340f), 1.2f)
    hlp.leftMargin = dp(24f)
    main.addView(HistogramView(this, r.histogram), hlp)

    val buttons = LinearLayout(this)
    buttons.orientation = LinearLayout.HORIZONTAL
    buttons.gravity = Gravity.CENTER
    val b1 = pillButton("もう一度", 22f, onRetry)
    val b2 = pillButton("設定に戻る", 22f, onSettings)
    val blp1 = LinearLayout.LayoutParams(dp(240f), WRAP)
    val blp2 = LinearLayout.LayoutParams(dp(240f), WRAP)
    blp2.leftMargin = dp(24f)
    buttons.addView(b1, blp1)
    buttons.addView(b2, blp2)
    val bl = LinearLayout.LayoutParams(MATCH, WRAP)
    bl.topMargin = dp(16f)
    col.addView(buttons, bl)

    return scroll
}
