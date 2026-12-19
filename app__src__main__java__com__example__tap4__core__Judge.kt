package com.example.tap4.core

enum class Judgment(val label: String, val weight10: Int) {
    PERFECT_PLUS("PERFECT+", 10),
    PERFECT("PERFECT", 10),
    GREAT("GREAT", 8),
    GOOD("GOOD", 5),
    MISS("MISS", 0);

    val keepsCombo: Boolean
        get() = this == PERFECT_PLUS || this == PERFECT || this == GREAT
}

/** deltaNs = タップ時刻 - ノーツ時刻（負 = FAST、正 = LATE）。tapped=false は自動MISS。 */
data class JudgeEvent(val note: Note, val judgment: Judgment, val deltaNs: Long, val tapped: Boolean)

object Windows {
    /** ずれから判定を返す。窓（±55ms）の外は null。 */
    fun classify(deltaNs: Long): Judgment? {
        val a = if (deltaNs < 0) -deltaNs else deltaNs
        return when {
            a <= Config.WINDOW_PERFECT_PLUS_NS -> Judgment.PERFECT_PLUS
            a <= Config.WINDOW_PERFECT_NS -> Judgment.PERFECT
            a <= Config.WINDOW_GREAT_NS -> Judgment.GREAT
            a <= Config.WINDOW_GOOD_NS -> Judgment.GOOD
            else -> null
        }
    }
}

/**
 * 判定は「タップ時刻」と「ノーツ時刻」の差だけで決める。ノーツ速度は一切関わらない。
 * notes は時刻の昇順であること。
 */
class Judge(private val notes: List<Note>) {
    private val judged = BooleanArray(notes.size)
    private val laneIdx: Array<IntArray>
    private val head = IntArray(4)

    var remaining: Int = notes.size
        private set

    init {
        val tmp = Array(4) { ArrayList<Int>() }
        for (i in notes.indices) {
            tmp[notes[i].lane].add(i)
        }
        laneIdx = Array(4) { l -> tmp[l].toIntArray() }
    }

    fun isJudged(i: Int): Boolean = judged[i]

    /** 窓（+55ms）を過ぎた未判定ノーツを自動でMISSにする。 */
    fun expire(nowNs: Long, out: MutableList<JudgeEvent>) {
        for (lane in 0 until 4) {
            val arr = laneIdx[lane]
            var h = head[lane]
            while (h < arr.size) {
                val i = arr[h]
                if (judged[i]) {
                    h++
                    continue
                }
                if (nowNs - notes[i].timeNs > Config.WINDOW_GOOD_NS) {
                    judged[i] = true
                    remaining--
                    out.add(JudgeEvent(notes[i], Judgment.MISS, 0L, false))
                    h++
                } else {
                    break
                }
            }
            head[lane] = h
        }
    }

    /**
     * タップ1回で判定するのは最大1個。窓に入るノーツがなければ null（空打ち。MISSにはならない）。
     * 判定の前に必ず自動MISSの確認を先に行う。
     */
    fun tap(lane: Int, tapNs: Long, out: MutableList<JudgeEvent>): JudgeEvent? {
        expire(tapNs, out)
        val arr = laneIdx[lane]
        var best = -1
        var bestAbs = Long.MAX_VALUE
        var h = head[lane]
        while (h < arr.size) {
            val i = arr[h]
            if (!judged[i]) {
                val d = tapNs - notes[i].timeNs
                if (d < -Config.WINDOW_GOOD_NS) break
                val a = if (d < 0) -d else d
                // 昇順に見ているので、同じ近さなら早いほうが残る
                if (a <= Config.WINDOW_GOOD_NS && a < bestAbs) {
                    best = i
                    bestAbs = a
                }
            }
            h++
        }
        if (best < 0) return null
        val delta = tapNs - notes[best].timeNs
        val j = Windows.classify(delta) ?: return null
        judged[best] = true
        remaining--
        return JudgeEvent(notes[best], j, delta, true)
    }
}
