package com.example.tap4.core

import java.util.Random

/** timeNs はゲーム内時刻（カウントダウン終了 = 0）でのノーツ到達時刻。 */
data class Note(val id: Int, val step: Int, val lane: Int, val timeNs: Long)

/**
 * シードから譜面を1回だけ全部作る。同じシード・同じBPMなら同じ譜面になる。
 * 16分音符のグリッド上に、リズム（どのステップに置くか）とレーン配置（階段などの並び）を別々に決めて組み合わせる。
 */
class Chart(val bpm: Int, val seed: Long) {
    val steps: Int = bpm * 4
    val notes: List<Note>

    /** ステップごとのレーンの組み合わせ（ビット。0 = ノーツなし）。 */
    val stepMasks: IntArray

    init {
        val rnd = Random(seed)
        val masks = IntArray(steps)
        val list = ArrayList<Note>(steps * 2)
        val lastTime = LongArray(4) { Long.MIN_VALUE / 4 }
        val w = cellWeights(bpm)
        val w0 = w.copyOf()
        w0[CELL_REST] = 0.0

        var prevMask = -1
        var motif = pickMotif(rnd)
        var mpos = 0
        var prevCell = -1
        var first = true
        var id = 0
        var barStart = 0

        while (barStart < steps) {
            if (barStart > 0 && rnd.nextInt(100) < 45) {
                motif = pickMotif(rnd)
                mpos = rnd.nextInt(motif.size)
            }
            for (beat in 0 until 4) {
                val beatStart = barStart + beat * 4
                if (beatStart >= steps) break
                var ci = if (first) {
                    1
                } else if (prevCell >= 0 && rnd.nextInt(100) < 35) {
                    prevCell
                } else {
                    pickWeighted(rnd, if (beat == 0) w0 else w)
                }
                if (beat == 0 && ci == CELL_REST) ci = 1
                first = false
                prevCell = ci
                val cell = CELLS[ci]
                for (k in 0 until 4) {
                    val s = beatStart + k
                    if (s >= steps) break
                    if (cell[k] != 'x') continue
                    val t = stepTimeNs(s, bpm)

                    // 主になるレーン：モチーフ（階段など）の次の1音
                    var primary = if (motif[0] < 0) -1 else motif[mpos % motif.size]
                    mpos++
                    if (primary < 0 || t - lastTime[primary] < Config.MIN_SAME_LANE_GAP_NS ||
                        (1 shl primary) == prevMask
                    ) {
                        val cand = ArrayList<Int>()
                        for (l in 0 until 4) {
                            if (t - lastTime[l] >= Config.MIN_SAME_LANE_GAP_NS && (1 shl l) != prevMask) cand.add(l)
                        }
                        if (cand.isEmpty()) continue
                        primary = cand[rnd.nextInt(cand.size)]
                    }

                    // 同時押し：拍の頭は多め、それ以外は少なめ
                    var mask = 1 shl primary
                    if (rnd.nextInt(100) < (if (k == 0) 22 else 6)) {
                        val partners = ArrayList<Int>()
                        for (l in 0 until 4) {
                            if (l != primary && t - lastTime[l] >= Config.MIN_SAME_LANE_GAP_NS) partners.add(l)
                        }
                        if (partners.isNotEmpty()) {
                            val mirror = 3 - primary
                            val p1 = if (partners.contains(mirror) && rnd.nextBoolean()) {
                                mirror
                            } else {
                                partners[rnd.nextInt(partners.size)]
                            }
                            mask = mask or (1 shl p1)
                            if (k == 0 && rnd.nextInt(100) < 12) {
                                val rest = ArrayList<Int>()
                                for (l in partners) if (l != p1) rest.add(l)
                                if (rest.isNotEmpty()) mask = mask or (1 shl rest[rnd.nextInt(rest.size)])
                            }
                        }
                    }
                    if (mask == prevMask) mask = 1 shl primary

                    masks[s] = mask
                    prevMask = mask
                    for (lane in 0 until 4) {
                        if ((mask and (1 shl lane)) != 0) {
                            list.add(Note(id, s, lane, t))
                            id++
                            lastTime[lane] = t
                        }
                    }
                }
            }
            barStart += 16
        }
        stepMasks = masks
        notes = list
    }

    companion object {
        /** 1拍（16分×4）ぶんのリズム。x = ノーツあり。 */
        private val CELLS = arrayOf("x...", "x.x.", "xxxx", "x.xx", "xx.x", "x..x", ".x.x", "xx..", "....")
        private const val CELL_REST = 8

        private fun cellWeights(bpm: Int): DoubleArray {
            val sixteenths = if (bpm >= 200) 2.0 else if (bpm >= 170) 2.5 else 4.0
            return doubleArrayOf(1.5, 5.0, sixteenths, 2.5, 2.5, 2.0, 1.5, 1.5, 0.8)
        }

        /** 階段系（1234 / 1234321 / 123234 など）。 */
        private val STAIRS = arrayOf(
            intArrayOf(0, 1, 2, 3),
            intArrayOf(0, 1, 2, 3, 2, 1),
            intArrayOf(0, 1, 2, 1, 2, 3),
            intArrayOf(0, 1, 2, 3, 2, 3, 2, 1)
        )

        /** そのほか（ジグザグ、トリル、ランダム。-1 はランダム）。 */
        private val OTHERS = arrayOf(
            intArrayOf(0, 2, 1, 3),
            intArrayOf(0, 1, 3, 2),
            intArrayOf(0, 1),
            intArrayOf(0, 2),
            intArrayOf(1, 3),
            intArrayOf(0, 3),
            intArrayOf(1, 2),
            intArrayOf(0, 1, 0, 1, 2, 3, 2, 3),
            intArrayOf(-1)
        )

        private fun pickMotif(rnd: Random): IntArray {
            var m = if (rnd.nextInt(100) < 80) {
                STAIRS[rnd.nextInt(STAIRS.size)].copyOf()
            } else {
                OTHERS[rnd.nextInt(OTHERS.size)].copyOf()
            }
            if (m[0] >= 0) {
                if (rnd.nextBoolean()) {
                    val src = m
                    m = IntArray(src.size) { 3 - src[it] }
                }
                if (rnd.nextBoolean()) m.reverse()
            }
            return m
        }

        private fun pickWeighted(rnd: Random, w: DoubleArray): Int {
            var total = 0.0
            for (v in w) total += v
            var r = rnd.nextDouble() * total
            for (i in w.indices) {
                r -= w[i]
                if (r < 0) return i
            }
            return w.size - 1
        }

        /** ステップ番号から毎回、整数ナノ秒で計算する（足し込み方式は使わない）。 */
        fun stepTimeNs(step: Int, bpm: Int): Long =
            Config.FIRST_NOTE_DELAY_NS + step.toLong() * Config.STEP_NUMERATOR_NS / bpm
    }
}
