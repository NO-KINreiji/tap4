package com.example.tap4.core

object ScoreCalc {
    /** 切り捨て（（100,000 × 重みの合計×10 ＋ 10,000 × PERFECT+の数）÷ N）。整数だけで計算する。 */
    fun score(weightSum10: Int, perfectPlus: Int, total: Int): Int {
        if (total <= 0) return 0
        return ((100_000L * weightSum10 + 10_000L * perfectPlus) / total).toInt()
    }
}

enum class Rank(val label: String, val min: Int) {
    SSS("SSS", 1_005_000),
    SS("SS", 1_000_000),
    S("S", 975_000),
    A("A", 925_000),
    B("B", 850_000),
    C("C", 0);

    companion object {
        fun of(score: Int): Rank {
            for (r in values()) {
                if (score >= r.min) return r
            }
            return C
        }
    }
}

class ResultData(
    val bpm: Int,
    val score: Int,
    val rank: Rank,
    val fullCombo: Boolean,
    val allPerfect: Boolean,
    val maxCombo: Int,
    val counts: IntArray,
    val fast: Int,
    val late: Int,
    val histogram: IntArray,
    val total: Int
)

class Tally(val total: Int) {
    val counts = IntArray(5)
    var weight10 = 0
        private set
    var combo = 0
        private set
    var maxCombo = 0
        private set
    var fast = 0
        private set
    var late = 0
        private set
    val histogram = IntArray(Config.HIST_BINS)

    fun record(e: JudgeEvent) {
        val j = e.judgment
        counts[j.ordinal]++
        weight10 += j.weight10
        if (j.keepsCombo) {
            combo++
            if (combo > maxCombo) maxCombo = combo
        } else {
            combo = 0
        }
        if (e.tapped) {
            val bin = ((e.deltaNs + Config.WINDOW_GOOD_NS) / Config.HIST_BIN_NS).toInt()
                .coerceIn(0, Config.HIST_BINS - 1)
            histogram[bin]++
            if (j != Judgment.PERFECT_PLUS) {
                if (e.deltaNs < 0) fast++ else late++
            }
        }
    }

    val score: Int
        get() = ScoreCalc.score(weight10, counts[Judgment.PERFECT_PLUS.ordinal], total)

    val isFullCombo: Boolean
        get() = counts[Judgment.GOOD.ordinal] == 0 && counts[Judgment.MISS.ordinal] == 0

    val isAllPerfect: Boolean
        get() = counts[Judgment.PERFECT_PLUS.ordinal] == total
}
