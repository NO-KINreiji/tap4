package com.example.tap4.core

import java.util.Collections
import java.util.Random

/** timeNs はゲーム内時刻（カウントダウン終了 = 0）でのノーツ到達時刻。 */
data class Note(val id: Int, val step: Int, val lane: Int, val timeNs: Long)

/** シードから譜面を1回だけ全部作る。同じシード・同じBPMなら同じ譜面になる。 */
class Chart(val bpm: Int, val seed: Long) {
    val steps: Int = bpm * 2
    val notes: List<Note>
    val stepMasks: IntArray

    init {
        val rnd = Random(seed)
        val masks = IntArray(steps)
        val list = ArrayList<Note>(steps * 3)
        val lanes = arrayListOf(0, 1, 2, 3)
        var prev = -1
        var id = 0
        for (s in 0 until steps) {
            val r = rnd.nextInt(100)
            val count = if (r < 60) 2 else if (r < 95) 3 else 1
            var mask: Int
            do {
                Collections.shuffle(lanes, rnd)
                mask = 0
                for (k in 0 until count) {
                    mask = mask or (1 shl lanes[k])
                }
            } while (mask == prev)
            prev = mask
            masks[s] = mask
            val t = stepTimeNs(s, bpm)
            for (lane in 0 until 4) {
                if ((mask and (1 shl lane)) != 0) {
                    list.add(Note(id, s, lane, t))
                    id++
                }
            }
        }
        stepMasks = masks
        notes = list
    }

    companion object {
        /** ステップ番号から毎回、整数ナノ秒で計算する（足し込み方式は使わない）。 */
        fun stepTimeNs(step: Int, bpm: Int): Long =
            Config.FIRST_NOTE_DELAY_NS + step.toLong() * Config.STEP_NUMERATOR_NS / bpm
    }
}
