package com.example.tap4.data

import android.content.Context

class HighScore(val score: Int, val rank: String, val fullCombo: Boolean, val allPerfect: Boolean)

/** 端末内（SharedPreferences）だけに、BPMごとのハイスコアを保存する。ノーツ速度は区別しない。 */
class HighScoreStore(context: Context) {
    private val p = context.getSharedPreferences("tap4_scores", Context.MODE_PRIVATE)

    fun get(bpm: Int): HighScore? {
        if (!p.contains("score_$bpm")) return null
        return HighScore(
            p.getInt("score_$bpm", 0),
            p.getString("rank_$bpm", "C") ?: "C",
            p.getBoolean("fc_$bpm", false),
            p.getBoolean("ap_$bpm", false)
        )
    }

    /** スコアが更新されたら true。FC／APの達成記録は、スコアが下回る回でも残す。 */
    fun saveIfBetter(bpm: Int, score: Int, rank: String, fullCombo: Boolean, allPerfect: Boolean): Boolean {
        val cur = get(bpm)
        val better = cur == null || score > cur.score
        val e = p.edit()
        if (better) {
            e.putInt("score_$bpm", score)
            e.putString("rank_$bpm", rank)
        }
        e.putBoolean("fc_$bpm", fullCombo || (cur?.fullCombo ?: false))
        e.putBoolean("ap_$bpm", allPerfect || (cur?.allPerfect ?: false))
        e.apply()
        return better
    }
}
