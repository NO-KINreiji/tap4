package com.example.tap4

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.example.tap4.core.Chart
import com.example.tap4.core.Config
import com.example.tap4.core.GameSession
import com.example.tap4.data.HighScoreStore
import com.example.tap4.game.DefaultSoundPlayer
import com.example.tap4.game.GameView
import com.example.tap4.ui.MATCH
import com.example.tap4.ui.Palette
import com.example.tap4.ui.WRAP
import com.example.tap4.ui.buildResultView
import com.example.tap4.ui.dp
import com.example.tap4.ui.pillButton
import com.example.tap4.ui.skyPinkBackground
import com.example.tap4.ui.tv
import java.util.Locale
import java.util.Random

class MainActivity : Activity() {

    private enum class Mode { TITLE, SETTINGS, PLAY, RESULT }

    private class Game(val session: GameSession, val view: GameView, val overlay: View)

    private lateinit var store: HighScoreStore
    private lateinit var sound: DefaultSoundPlayer
    private val handler = Handler(Looper.getMainLooper())

    private var bpmIdx = 2
    private var speedIdx = 8
    private var mode = Mode.TITLE
    private var game: Game? = null
    private var animator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = HighScoreStore(this)
        sound = DefaultSoundPlayer(this)
        val p = getSharedPreferences("tap4_settings", MODE_PRIVATE)
        bpmIdx = p.getInt("bpmIdx", 2).coerceIn(0, Config.BPM_PRESETS.size - 1)
        speedIdx = p.getInt("speedIdx", Config.SPEED_DEFAULT_INDEX).coerceIn(0, Config.SPEED_STEPS)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showTitle()
        configureWindow()
    }

    // ----------------------------------------------------------- window setup

    private fun configureWindow() {
        try {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            // 端末が対応する最大のリフレッシュレート（同じ解像度のモードの中で）を選ぶ
            val disp = display
            if (disp != null) {
                val cur = disp.mode
                var best = cur
                for (m in disp.supportedModes) {
                    if (m.physicalWidth == cur.physicalWidth && m.physicalHeight == cur.physicalHeight &&
                        m.refreshRate > best.refreshRate
                    ) {
                        best = m
                    }
                }
                lp.preferredDisplayModeId = best.modeId
            }
            window.attributes = lp
        } catch (e: Throwable) {
        }
        hideSystemBars()
    }

    private fun hideSystemBars() {
        try {
            window.setDecorFitsSystemWindows(false)
            val c = window.insetsController
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars())
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } catch (e: Throwable) {
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun setScreen(v: View) {
        setContentView(v)
        hideSystemBars()
    }

    // ----------------------------------------------------------------- title

    private fun showTitle() {
        mode = Mode.TITLE
        game = null
        animator?.cancel()
        val root = FrameLayout(this)
        root.background = skyPinkBackground()
        root.setOnClickListener { showSettings() }
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.addView(tv("TAP4", 72f, Color.WHITE, true))
        val tap = tv("TAP TO START", 24f, Color.WHITE, true)
        val lp = LinearLayout.LayoutParams(WRAP, WRAP)
        lp.topMargin = dp(40f)
        col.addView(tap, lp)
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        val a = ObjectAnimator.ofFloat(tap, "alpha", 1f, 0.25f)
        a.duration = 900
        a.repeatCount = ValueAnimator.INFINITE
        a.repeatMode = ValueAnimator.REVERSE
        a.start()
        animator = a
        setScreen(root)
    }

    // -------------------------------------------------------------- settings

    private fun stepper(title: String, value: TextView, onMinus: () -> Unit, onPlus: () -> Unit): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(tv(title, 22f, Color.WHITE, true), LinearLayout.LayoutParams(dp(180f), WRAP))
        val minus = pillButton("−", 26f, onMinus)
        minus.minWidth = dp(72f)
        val plus = pillButton("＋", 26f, onPlus)
        plus.minWidth = dp(72f)
        row.addView(minus, LinearLayout.LayoutParams(WRAP, WRAP))
        row.addView(value, LinearLayout.LayoutParams(dp(140f), WRAP))
        row.addView(plus, LinearLayout.LayoutParams(WRAP, WRAP))
        return row
    }

    private fun speedText(idx: Int): String =
        String.format(Locale.US, "%.1f", Config.speedFromIndex(idx))

    private fun showSettings() {
        mode = Mode.SETTINGS
        game = null
        animator?.cancel()

        val root = FrameLayout(this)
        root.background = skyPinkBackground()
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(dp(32f), dp(24f), dp(32f), dp(24f))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        col.addView(tv("SETTINGS", 32f, Color.WHITE, true))

        val bpmValue = tv("", 40f, Color.WHITE, true)
        val bestText = tv("", 16f, Color.WHITE, false)
        fun refreshBpm() {
            val bpm = Config.BPM_PRESETS[bpmIdx]
            bpmValue.text = bpm.toString()
            val hs = store.get(bpm)
            bestText.text = if (hs == null) {
                "HIGH SCORE  ---"
            } else {
                "HIGH SCORE  ${hs.score}  ${hs.rank}" +
                    (if (hs.allPerfect) "  AP" else if (hs.fullCombo) "  FC" else "")
            }
        }
        refreshBpm()
        val bpmRow = stepper("BPM", bpmValue, {
            bpmIdx = (bpmIdx + Config.BPM_PRESETS.size - 1) % Config.BPM_PRESETS.size
            refreshBpm()
        }, {
            bpmIdx = (bpmIdx + 1) % Config.BPM_PRESETS.size
            refreshBpm()
        })
        val rlp = LinearLayout.LayoutParams(WRAP, WRAP)
        rlp.topMargin = dp(28f)
        col.addView(bpmRow, rlp)
        col.addView(bestText)

        val speedValue = tv(speedText(speedIdx), 40f, Color.WHITE, true)
        val seek = SeekBar(this)
        seek.max = Config.SPEED_STEPS
        seek.progress = speedIdx
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                speedIdx = progress
                speedValue.text = speedText(progress)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}

            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val speedRow = stepper("ノーツ速度", speedValue, {
            seek.progress = (seek.progress - 1).coerceAtLeast(0)
        }, {
            seek.progress = (seek.progress + 1).coerceAtMost(seek.max)
        })
        val slp = LinearLayout.LayoutParams(WRAP, WRAP)
        slp.topMargin = dp(28f)
        col.addView(speedRow, slp)
        col.addView(seek, LinearLayout.LayoutParams(dp(520f), WRAP))
        col.addView(tv("ノーツ速度は見た目だけの設定です。判定には影響しません。", 14f, Color.WHITE, false))

        val start = pillButton("START", 28f) {
            saveSettings()
            startGame()
        }
        val blp = LinearLayout.LayoutParams(dp(300f), WRAP)
        blp.topMargin = dp(32f)
        col.addView(start, blp)

        setScreen(root)
    }

    private fun saveSettings() {
        getSharedPreferences("tap4_settings", MODE_PRIVATE).edit()
            .putInt("bpmIdx", bpmIdx)
            .putInt("speedIdx", speedIdx)
            .apply()
    }

    // ------------------------------------------------------------------ play

    private fun startGame() {
        animator?.cancel()
        val bpm = Config.BPM_PRESETS[bpmIdx]
        val speed = Config.speedFromIndex(speedIdx)
        val seed = Random().nextLong() xor System.nanoTime()
        val chart = Chart(bpm, seed)
        val session = GameSession(chart, System.nanoTime() + Config.COUNTDOWN_NS)
        val view = GameView(this, session, speed, sound, { onPauseTapped(session) }, { onGameFinished(session) })
        val overlay = buildPauseOverlay()
        overlay.visibility = View.GONE
        val root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        game = Game(session, view, overlay)
        mode = Mode.PLAY
        setScreen(root)
    }

    private fun buildPauseOverlay(): View {
        val box = FrameLayout(this)
        box.setBackgroundColor(0xAA101830.toInt())
        box.isClickable = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.addView(tv("PAUSE", 40f, Color.WHITE, true))
        val labels = arrayOf("再開", "やり直し", "タイトルへ")
        val actions = arrayOf({ resumeGame() }, { startGame() }, { showTitle() })
        for (i in labels.indices) {
            val lp = LinearLayout.LayoutParams(dp(280f), WRAP)
            lp.topMargin = dp(20f)
            val action = actions[i]
            col.addView(pillButton(labels[i], 24f) { action() }, lp)
        }
        box.addView(col, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
        return box
    }

    private fun pauseGame(): Boolean {
        val g = game ?: return false
        if (mode != Mode.PLAY) return false
        if (g.session.pause(System.nanoTime())) {
            g.overlay.visibility = View.VISIBLE
            return true
        }
        return false
    }

    private fun resumeGame() {
        val g = game ?: return
        if (g.session.beginResume(System.nanoTime())) {
            g.overlay.visibility = View.GONE
        }
    }

    private fun onPauseTapped(session: GameSession) {
        if (game?.session !== session) return
        pauseGame()
    }

    private fun onGameFinished(session: GameSession) {
        if (game?.session !== session) return
        val r = session.result()
        val isBest = store.saveIfBetter(r.bpm, r.score, r.rank.label, r.fullCombo, r.allPerfect)
        val best = store.get(r.bpm)
        game = null
        mode = Mode.RESULT
        setScreen(buildResultView(r, best, isBest, { startGame() }, { showSettings() }))
    }

    // -------------------------------------------------------------- lifecycle

    override fun onPause() {
        super.onPause()
        // アプリが裏に回ったとき・画面が消えたときは自動でポーズする
        pauseGame()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when (mode) {
            Mode.PLAY -> {
                pauseGame()
            }
            Mode.SETTINGS -> showTitle()
            Mode.RESULT -> showSettings()
            Mode.TITLE -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        animator?.cancel()
        sound.release()
        handler.removeCallbacksAndMessages(null)
    }
}
