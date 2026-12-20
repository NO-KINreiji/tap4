package com.example.tap4.core

/** ゲーム全体の定数。BPMプリセットはここを書き換えるだけで変更できる。 */
object Config {
    val BPM_PRESETS: IntArray = intArrayOf(60, 100, 140, 170, 200)

    const val SPEED_MIN = 1.0f
    const val SPEED_MAX = 10.0f
    const val SPEED_STEP = 0.5f
    const val SPEED_DEFAULT = 5.0f

    const val NS = 1_000_000_000L
    const val COUNTDOWN_NS = 3 * NS
    const val FIRST_NOTE_DELAY_NS = 2 * NS
    /** 1ステップ = 16分音符 = 15 ÷ BPM 秒 */
    const val STEP_NUMERATOR_NS = 15_000_000_000L

    const val WINDOW_PERFECT_PLUS_NS = 25_000_000L
    const val WINDOW_PERFECT_NS = 40_000_000L
    const val WINDOW_GREAT_NS = 50_000_000L
    const val WINDOW_GOOD_NS = 55_000_000L

    /** 同じレーンのノーツ同士は、判定の窓（±55ms）が重ならないよう最低この間隔をあける。 */
    const val MIN_SAME_LANE_GAP_NS = 2 * WINDOW_GOOD_NS

    /** 描画側の自動MISS確定を、タッチイベントの配送遅れ分だけ遅らせる猶予。判定の窓そのものは変えない。 */
    const val EXPIRE_GRACE_NS = 20_000_000L

    const val EFFECT_FC_NS = 2 * NS
    const val EFFECT_AP_NS = 3 * NS
    const val EFFECT_NONE_NS = 1 * NS

    const val HIST_BINS = 22
    const val HIST_BIN_NS = 5_000_000L

    const val TRAVEL_SEC_AT_MIN = 3.0f
    const val TRAVEL_SEC_AT_MAX = 0.5f

    val SPEED_STEPS: Int get() = Math.round((SPEED_MAX - SPEED_MIN) / SPEED_STEP)
    val SPEED_DEFAULT_INDEX: Int get() = Math.round((SPEED_DEFAULT - SPEED_MIN) / SPEED_STEP)

    fun speedFromIndex(i: Int): Float = SPEED_MIN + SPEED_STEP * i

    /** 画面上端から判定ラインまでの到達時間（秒）。見た目だけの値で、判定には使わない。 */
    fun travelTimeSec(speed: Float): Float {
        val r = (speed - SPEED_MIN) / (SPEED_MAX - SPEED_MIN)
        return TRAVEL_SEC_AT_MIN + (TRAVEL_SEC_AT_MAX - TRAVEL_SEC_AT_MIN) * r
    }
}
