package com.example.tap4

import com.example.tap4.core.Chart
import com.example.tap4.core.Config
import com.example.tap4.core.GameClock
import com.example.tap4.core.GameSession
import com.example.tap4.core.Judge
import com.example.tap4.core.JudgeEvent
import com.example.tap4.core.Judgment
import com.example.tap4.core.Note
import com.example.tap4.core.Phase
import com.example.tap4.core.Rank
import com.example.tap4.core.ScoreCalc
import com.example.tap4.core.Tally
import com.example.tap4.core.Windows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val ms = 1_000_000L

    // ---- 判定の境界値 ----------------------------------------------------

    @Test
    fun windowBoundaries() {
        assertEquals(Judgment.PERFECT_PLUS, Windows.classify(0))
        assertEquals(Judgment.PERFECT_PLUS, Windows.classify(25 * ms - 1))
        assertEquals(Judgment.PERFECT_PLUS, Windows.classify(25 * ms))
        assertEquals(Judgment.PERFECT_PLUS, Windows.classify(-25 * ms))
        assertEquals(Judgment.PERFECT, Windows.classify(25 * ms + 1))
        assertEquals(Judgment.PERFECT, Windows.classify(-25 * ms - 1))
        assertEquals(Judgment.PERFECT, Windows.classify(40 * ms))
        assertEquals(Judgment.GREAT, Windows.classify(40 * ms + 1))
        assertEquals(Judgment.GREAT, Windows.classify(-40 * ms - 1))
        assertEquals(Judgment.GREAT, Windows.classify(50 * ms))
        assertEquals(Judgment.GOOD, Windows.classify(50 * ms + 1))
        assertEquals(Judgment.GOOD, Windows.classify(55 * ms))
        assertEquals(Judgment.GOOD, Windows.classify(-55 * ms))
        assertNull(Windows.classify(55 * ms + 1))
        assertNull(Windows.classify(-55 * ms - 1))
    }

    @Test
    fun tapPicksClosestAndEmptyTapIsNotMiss() {
        val notes = listOf(Note(0, 0, 0, 1000 * ms), Note(1, 1, 0, 1150 * ms))
        val j = Judge(notes)
        val out = ArrayList<JudgeEvent>()
        assertNull(j.tap(0, 900 * ms, out))
        assertTrue(out.isEmpty())
        assertEquals(2, j.remaining)
        val e = j.tap(0, 1010 * ms, out)
        assertNotNull(e)
        assertEquals(Judgment.PERFECT_PLUS, e!!.judgment)
        assertEquals(10 * ms, e.deltaNs)
        assertEquals(1, j.remaining)
        // 窓を過ぎた2個目は、次のタップの判定前に自動でMISSになる
        assertNull(j.tap(0, 1300 * ms, out))
        assertEquals(1, out.size)
        assertEquals(Judgment.MISS, out[0].judgment)
        assertEquals(0, j.remaining)
    }

    @Test
    fun otherLaneTapDoesNotTouchNote() {
        val notes = listOf(Note(0, 0, 2, 1000 * ms))
        val j = Judge(notes)
        val out = ArrayList<JudgeEvent>()
        assertNull(j.tap(1, 1000 * ms, out))
        assertEquals(1, j.remaining)
    }

    // ---- スコア ------------------------------------------------------------

    @Test
    fun allPerfectPlusIs1010000ForAnyN() {
        for (n in intArrayOf(1, 7, 276, 460, 644, 782, 920, 1200)) {
            assertEquals(1_010_000, ScoreCalc.score(10 * n, n, n))
        }
    }

    @Test
    fun allPerfectIs1000000() {
        for (n in intArrayOf(1, 276, 920)) {
            assertEquals(1_000_000, ScoreCalc.score(10 * n, 0, n))
        }
    }

    @Test
    fun tallyAllPerfectPlus() {
        val n = 276
        val t = Tally(n)
        val note = Note(0, 0, 0, 0L)
        for (i in 0 until n) t.record(JudgeEvent(note, Judgment.PERFECT_PLUS, 0L, true))
        assertEquals(1_010_000, t.score)
        assertTrue(t.isAllPerfect)
        assertTrue(t.isFullCombo)
        assertEquals(n, t.maxCombo)
    }

    @Test
    fun comboAndFastLate() {
        val t = Tally(10)
        val note = Note(0, 0, 0, 0L)
        t.record(JudgeEvent(note, Judgment.GREAT, -45 * ms, true))
        t.record(JudgeEvent(note, Judgment.PERFECT, 30 * ms, true))
        assertEquals(2, t.combo)
        t.record(JudgeEvent(note, Judgment.GOOD, 52 * ms, true))
        assertEquals(0, t.combo)
        assertEquals(2, t.maxCombo)
        t.record(JudgeEvent(note, Judgment.MISS, 0L, false))
        assertFalse(t.isFullCombo)
        assertEquals(1, t.fast)
        assertEquals(2, t.late)
    }

    @Test
    fun rankThresholds() {
        assertEquals(Rank.SSS, Rank.of(1_010_000))
        assertEquals(Rank.SSS, Rank.of(1_005_000))
        assertEquals(Rank.SS, Rank.of(1_004_999))
        assertEquals(Rank.SS, Rank.of(1_000_000))
        assertEquals(Rank.S, Rank.of(999_999))
        assertEquals(Rank.S, Rank.of(975_000))
        assertEquals(Rank.A, Rank.of(974_999))
        assertEquals(Rank.A, Rank.of(925_000))
        assertEquals(Rank.B, Rank.of(924_999))
        assertEquals(Rank.B, Rank.of(850_000))
        assertEquals(Rank.C, Rank.of(849_999))
        assertEquals(Rank.C, Rank.of(0))
    }

    // ---- 譜面 --------------------------------------------------------------

    @Test
    fun stepCountsForAllBpm() {
        val expected = mapOf(60 to 120, 100 to 200, 140 to 280, 170 to 340, 200 to 400)
        for (bpm in Config.BPM_PRESETS) {
            val c = Chart(bpm, 12345L)
            assertEquals(expected[bpm]!!, c.steps)
            assertTrue(c.notes.size >= c.steps)
            assertTrue(c.notes.size <= c.steps * 3)
        }
    }

    @Test
    fun noteCountNearExpectation() {
        for (bpm in Config.BPM_PRESETS) {
            var sum = 0
            val seeds = 30
            for (s in 1..seeds) sum += Chart(bpm, s.toLong()).notes.size
            val avgPerStep = sum.toDouble() / seeds / (bpm * 2)
            assertTrue("bpm=$bpm avg=$avgPerStep", avgPerStep in 2.2..2.4)
        }
    }

    @Test
    fun sameSeedSameChart() {
        val a = Chart(140, 99L).notes
        val b = Chart(140, 99L).notes
        assertEquals(a, b)
    }

    @Test
    fun noConsecutiveSameLaneCombination() {
        for (bpm in Config.BPM_PRESETS) {
            val c = Chart(bpm, 7L)
            for (i in 1 until c.stepMasks.size) {
                assertTrue(c.stepMasks[i] != c.stepMasks[i - 1])
            }
        }
    }

    @Test
    fun noteTimesAreExactIntegers() {
        for (bpm in Config.BPM_PRESETS) {
            val c = Chart(bpm, 5L)
            for (n in c.notes) {
                assertEquals(2_000_000_000L + n.step.toLong() * 30_000_000_000L / bpm, n.timeNs)
            }
        }
        val c = Chart(200, 1L)
        assertEquals(2_000_000_000L, c.notes.first().timeNs)
        assertEquals(2_000_000_000L + 399L * 150_000_000L, c.notes.last().timeNs)
    }

    // ---- 時計・ポーズ ------------------------------------------------------

    @Test
    fun clockPauseShiftsBaseExactly() {
        val s = 10_000_000_000L
        val clock = GameClock(s)
        assertEquals(2_000_000_000L, clock.gameTime(12_000_000_000L))
        clock.pause(12_000_000_000L)
        assertEquals(2_000_000_000L, clock.gameTime(20_000_000_000L))
        clock.resume(23_000_000_000L)
        assertEquals(2_000_000_000L, clock.gameTime(23_000_000_000L))
        assertEquals(3_000_000_000L, clock.gameTime(24_000_000_000L))
    }

    @Test
    fun sessionPauseDoesNotShiftNotes() {
        val chart = Chart(140, 7L)
        val before = chart.notes.map { it.timeNs }
        val start = 10_000_000_000L
        val s = GameSession(chart, start)
        s.update(start)
        assertEquals(Phase.PLAYING, s.phase)
        s.update(12_000_000_000L)
        assertTrue(s.pause(12_000_000_000L))
        assertEquals(Phase.PAUSED, s.phase)
        assertEquals(2_000_000_000L, s.gameTime(30_000_000_000L))
        assertTrue(s.beginResume(30_000_000_000L))
        assertEquals(Phase.RESUMING, s.phase)
        s.update(32_000_000_000L)
        assertEquals(Phase.RESUMING, s.phase)
        s.update(33_000_000_000L)
        assertEquals(Phase.PLAYING, s.phase)
        assertEquals(2_000_000_000L, s.gameTime(33_000_000_000L))
        assertEquals(3_000_000_000L, s.gameTime(34_000_000_000L))
        assertEquals(before, chart.notes.map { it.timeNs })
    }

    @Test
    fun tapsAreIgnoredWhilePausedOrCountingDown() {
        val chart = Chart(60, 3L)
        val start = 10_000_000_000L
        val s = GameSession(chart, start)
        assertFalse(s.onTap(0, 5_000_000_000L))
        s.update(start)
        assertTrue(s.onTap(0, start + 1_000_000_000L))
        s.pause(start + 2_000_000_000L)
        assertFalse(s.onTap(0, start + 2_500_000_000L))
    }

    @Test
    fun fullPlayThroughAllPerfectPlusEndsWithAp() {
        val chart = Chart(100, 11L)
        val start = 0L
        val s = GameSession(chart, start)
        s.update(start)
        for (n in chart.notes) {
            val t = start + n.timeNs
            s.update(t)
            assertTrue(s.onTap(n.lane, t))
        }
        assertEquals(Phase.ENDING, s.phase)
        val r = s.result()
        assertEquals(1_010_000, r.score)
        assertTrue(r.allPerfect)
        assertTrue(r.fullCombo)
        assertEquals(chart.notes.size, r.maxCombo)
        s.update(start + chart.notes.last().timeNs + 3_000_000_001L)
        assertEquals(Phase.FINISHED, s.phase)
    }
}
