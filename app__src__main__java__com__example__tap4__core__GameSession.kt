package com.example.tap4.core

enum class Phase { COUNTDOWN, PLAYING, PAUSED, RESUMING, ENDING, FINISHED }

enum class EndKind { NONE, FULL_COMBO, ALL_PERFECT }

interface SessionListener {
    fun onEnding(kind: EndKind)
}

/** 描画スレッドが毎フレーム読むための、ロック内で取った状態のコピー。 */
class FrameState {
    var phase: Phase = Phase.COUNTDOWN
    var gameTimeNs = 0L
    var score = 0
    var combo = 0
    var judgment: Judgment? = null
    var deltaNs = 0L
    var tapped = false
    var judgmentMono = 0L
    val laneTapMono = LongArray(4)
    var resumeRemainNs = 0L
    var endKind: EndKind = EndKind.NONE
    var endingStartMono = 0L
    var endingDurNs = 0L
}

/**
 * 1回のプレイの状態。Androidに依存しないので単体テストできる。
 * startMonoNs = ゲーム内時刻0（カウントダウン終了）にあたる単調時計の値。
 */
class GameSession(val chart: Chart, startMonoNs: Long) {
    val lock = Any()
    private val clock = GameClock(startMonoNs)
    val judge = Judge(chart.notes)
    val tally = Tally(chart.notes.size)

    @Volatile
    var listener: SessionListener? = null

    var phase: Phase = Phase.COUNTDOWN
        private set

    private var resumeEndMono = 0L
    private var endKind = EndKind.NONE
    private var endingStartMono = 0L
    private var endingDurNs = 0L
    private var lastJudgment: Judgment? = null
    private var lastDeltaNs = 0L
    private var lastTapped = false
    private var lastJudgmentMono = 0L
    private val laneTapMono = LongArray(4)
    private val tmp = ArrayList<JudgeEvent>()

    fun gameTime(nowMono: Long): Long = synchronized(lock) { clock.gameTime(nowMono) }

    /** 時間で進む遷移（カウントダウン終了、自動MISS、演出の終了）。描画スレッドが毎フレーム呼ぶ。 */
    fun update(nowMono: Long) {
        synchronized(lock) {
            updateLocked(nowMono)
        }
    }

    private fun updateLocked(nowMono: Long) {
        when (phase) {
            Phase.COUNTDOWN -> {
                if (clock.gameTime(nowMono) >= 0) phase = Phase.PLAYING
            }
            Phase.RESUMING -> {
                if (nowMono >= resumeEndMono) {
                    clock.resume(resumeEndMono)
                    phase = if (clock.gameTime(nowMono) >= 0) Phase.PLAYING else Phase.COUNTDOWN
                }
            }
            Phase.PLAYING -> {
                judge.expire(clock.gameTime(nowMono) - Config.EXPIRE_GRACE_NS, tmp)
                drain(nowMono)
                checkEnd(nowMono)
            }
            Phase.ENDING -> {
                if (nowMono - endingStartMono >= endingDurNs) phase = Phase.FINISHED
            }
            else -> {
            }
        }
    }

    /** タッチ開始1回分の判定。tapMono はタッチイベント自体の時刻（単調時計）。 */
    fun onTap(lane: Int, tapMono: Long): Boolean = synchronized(lock) {
        if (phase != Phase.PLAYING) {
            false
        } else {
            laneTapMono[lane] = tapMono
            val ev = judge.tap(lane, clock.gameTime(tapMono), tmp)
            drain(tapMono)
            if (ev != null) record(ev, tapMono)
            checkEnd(tapMono)
            true
        }
    }

    fun pause(nowMono: Long): Boolean = synchronized(lock) {
        if (phase == Phase.COUNTDOWN || phase == Phase.PLAYING || phase == Phase.RESUMING) {
            clock.pause(nowMono)
            phase = Phase.PAUSED
            true
        } else {
            false
        }
    }

    /** 再開は3・2・1のあと。その間ゲーム内時刻は止まったまま。 */
    fun beginResume(nowMono: Long): Boolean = synchronized(lock) {
        if (phase == Phase.PAUSED) {
            resumeEndMono = nowMono + Config.COUNTDOWN_NS
            phase = Phase.RESUMING
            true
        } else {
            false
        }
    }

    fun fill(fs: FrameState, nowMono: Long) {
        synchronized(lock) {
            fillLocked(fs, nowMono)
        }
    }

    private fun fillLocked(fs: FrameState, nowMono: Long) {
        fs.phase = phase
        fs.gameTimeNs = clock.gameTime(nowMono)
        fs.score = tally.score
        fs.combo = tally.combo
        fs.judgment = lastJudgment
        fs.deltaNs = lastDeltaNs
        fs.tapped = lastTapped
        fs.judgmentMono = lastJudgmentMono
        for (i in 0 until 4) {
            fs.laneTapMono[i] = laneTapMono[i]
        }
        fs.resumeRemainNs = if (phase == Phase.RESUMING) resumeEndMono - nowMono else 0L
        fs.endKind = endKind
        fs.endingStartMono = endingStartMono
        fs.endingDurNs = endingDurNs
    }

    fun result(): ResultData = synchronized(lock) {
        ResultData(
            chart.bpm,
            tally.score,
            Rank.of(tally.score),
            tally.isFullCombo,
            tally.isAllPerfect,
            tally.maxCombo,
            tally.counts.copyOf(),
            tally.fast,
            tally.late,
            tally.histogram.copyOf(),
            tally.total
        )
    }

    private fun drain(nowMono: Long) {
        for (e in tmp) record(e, nowMono)
        tmp.clear()
    }

    private fun record(e: JudgeEvent, mono: Long) {
        tally.record(e)
        lastJudgment = e.judgment
        lastDeltaNs = e.deltaNs
        lastTapped = e.tapped
        lastJudgmentMono = mono
    }

    private fun checkEnd(nowMono: Long) {
        if (phase != Phase.PLAYING || judge.remaining > 0) return
        endKind = when {
            tally.isAllPerfect -> EndKind.ALL_PERFECT
            tally.isFullCombo -> EndKind.FULL_COMBO
            else -> EndKind.NONE
        }
        endingDurNs = when (endKind) {
            EndKind.ALL_PERFECT -> Config.EFFECT_AP_NS
            EndKind.FULL_COMBO -> Config.EFFECT_FC_NS
            EndKind.NONE -> Config.EFFECT_NONE_NS
        }
        endingStartMono = nowMono
        phase = Phase.ENDING
        listener?.onEnding(endKind)
    }
}
