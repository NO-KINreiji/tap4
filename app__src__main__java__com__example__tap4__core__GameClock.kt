package com.example.tap4.core

/**
 * ゲーム内時刻。単調時計（System.nanoTime系）の値を受け取り、
 * ゲーム内時刻 = 単調時計 - 開始時刻 - ポーズしていた合計時間 を返す。
 * ゲーム内時刻 0 はカウントダウン終了の瞬間。
 */
class GameClock(private val startMonoNs: Long) {
    var pausedTotalNs: Long = 0L
        private set
    private var pauseStartNs: Long = 0L
    private var paused = false

    val isPaused: Boolean get() = paused

    fun pause(nowMonoNs: Long) {
        if (!paused) {
            paused = true
            pauseStartNs = nowMonoNs
        }
    }

    fun resume(nowMonoNs: Long) {
        if (paused) {
            pausedTotalNs += nowMonoNs - pauseStartNs
            paused = false
        }
    }

    fun gameTime(monoNs: Long): Long {
        val eff = if (paused) pauseStartNs else monoNs
        return eff - startMonoNs - pausedTotalNs
    }
}
