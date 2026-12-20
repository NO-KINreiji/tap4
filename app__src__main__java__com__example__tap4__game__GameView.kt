package com.example.tap4.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.example.tap4.core.Config
import com.example.tap4.core.EndKind
import com.example.tap4.core.FrameState
import com.example.tap4.core.GameSession
import com.example.tap4.core.Phase
import com.example.tap4.core.SessionListener
import com.example.tap4.ui.Palette
import java.util.Random
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * プレイ画面。SurfaceView + 専用の描画スレッド。
 * 判定は描画とは別に、タッチイベントを受けた瞬間（UIスレッド）にイベント自体の時刻で行う。
 */
@SuppressLint("ViewConstructor")
class GameView(
    context: Context,
    private val session: GameSession,
    speed: Float,
    private val sound: SoundPlayer,
    private val onPauseTapped: () -> Unit,
    private val onFinished: () -> Unit
) : SurfaceView(context), SurfaceHolder.Callback {

    private class Particle(
        var x: Float,
        var y: Float,
        val vx: Float,
        var vy: Float,
        val g: Float,
        val maxLife: Float,
        val size: Float,
        val color: Int
    ) {
        var life = 0f
    }

    private val d = resources.displayMetrics.density
    private val travelNs = Config.travelTimeSec(speed).toDouble() * Config.NS

    private var vw = 0f
    private var vh = 0f
    private var laneLeft = 0f
    private var laneRight = 0f
    private var laneW = 0f
    private var judgeY = 0f
    private var noteH = 0f
    private var pxPerNs = 0.0

    private val bgPaint = Paint()
    private val glowPaint = Paint()
    private var glowShader: Shader? = null
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val rect = RectF()

    private val fs = FrameState()
    private var lastFrameMono = 0L
    private var effectStarted = false
    private var apAcc = 0f
    private var finishedNotified = false
    private var scoreCache = -1
    private var scoreStr = "0000000"
    private var comboCache = -1
    private var comboStr = ""

    private val PAUSE_CX = 34f
    private val PAUSE_CY = 44f
    private val bgN = 40
    private val bgX = FloatArray(bgN)
    private val bgY = FloatArray(bgN)
    private val bgR = FloatArray(bgN)
    private val bgSp = FloatArray(bgN)
    private val bgPh = FloatArray(bgN)

    private val particles = ArrayList<Particle>()
    private val rnd = Random()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var thread: RenderThread? = null

    init {
        val r = Random(1234L)
        for (i in 0 until bgN) {
            bgX[i] = r.nextFloat()
            bgY[i] = r.nextFloat()
            bgR[i] = (2f + r.nextFloat() * 5f) * d
            bgSp[i] = 0.01f + r.nextFloat() * 0.025f
            bgPh[i] = r.nextFloat() * 6.28f
        }
        holder.addCallback(this)
        isFocusable = true
        session.listener = object : SessionListener {
            override fun onEnding(kind: EndKind) {
                sound.play(kind)
            }
        }
    }

    // ---------------------------------------------------------------- layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        vw = w.toFloat()
        vh = h.toFloat()
        laneW = vw * 0.86f / 4f
        laneLeft = vw * 0.07f
        laneRight = vw * 0.93f
        judgeY = vh * 0.85f
        noteH = max(laneW * 0.2f, 16f * d)
        pxPerNs = judgeY / travelNs
        bgPaint.shader = LinearGradient(0f, 0f, 0f, vh, Palette.SKY, Palette.PINK, Shader.TileMode.CLAMP)
        glowShader = LinearGradient(
            0f, judgeY - vh * 0.45f, 0f, judgeY,
            0x00FFFFFF, 0xCCFFFFFF.toInt(), Shader.TileMode.CLAMP
        )
    }

    // ----------------------------------------------------------------- input

    private fun eventNanos(e: MotionEvent): Long =
        if (Build.VERSION.SDK_INT >= 34) e.eventTimeNanos else e.eventTime * 1_000_000L

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(e)
                // 複数の指が同じ瞬間に触れると、最初のDOWNに全部の指が入って届くので、全部を処理する
                val t = eventNanos(e)
                for (i in 0 until e.pointerCount) {
                    handleDown(e.getX(i), e.getY(i), t)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                handleDown(e.getX(i), e.getY(i), eventNanos(e))
            }
        }
        return true
    }

    private fun handleDown(x: Float, y: Float, tNs: Long) {
        val px = x - PAUSE_CX * d
        val py = y - PAUSE_CY * d
        if (px * px + py * py <= (30f * d) * (30f * d)) {
            onPauseTapped()
            return
        }
        if (laneW <= 0f) return
        val lane = ((x - laneLeft) / laneW).toInt().coerceIn(0, 3)
        session.onTap(lane, tNs)
    }

    // ------------------------------------------------------------- lifecycle

    override fun surfaceCreated(h: SurfaceHolder) {
        try {
            h.surface.setFrameRate(120f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
        } catch (e: Throwable) {
        }
        val t = RenderThread(h)
        thread = t
        t.start()
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(h: SurfaceHolder) {
        val t = thread
        thread = null
        if (t != null) {
            t.running = false
            try {
                t.join(1000)
            } catch (e: InterruptedException) {
            }
        }
    }

    private inner class RenderThread(private val h: SurfaceHolder) : Thread("tap4-render") {
        @Volatile
        var running = true

        override fun run() {
            while (running) {
                val t0 = System.nanoTime()
                val c: Canvas? = try {
                    h.lockHardwareCanvas()
                } catch (e: Exception) {
                    null
                }
                if (c == null) {
                    try {
                        sleep(8)
                    } catch (e: InterruptedException) {
                    }
                    continue
                }
                try {
                    drawFrame(c, t0)
                } finally {
                    try {
                        h.unlockCanvasAndPost(c)
                    } catch (e: Exception) {
                    }
                }
                if (System.nanoTime() - t0 < 2_000_000L) {
                    try {
                        sleep(1)
                    } catch (e: InterruptedException) {
                    }
                }
            }
        }
    }

    // --------------------------------------------------------------- drawing

    private fun drawFrame(c: Canvas, now: Long) {
        if (vw <= 0f) return
        session.update(now)
        session.fill(fs, now)
        val dt = if (lastFrameMono == 0L) 0f else min(0.05f, (now - lastFrameMono) / 1e9f)
        lastFrameMono = now

        drawBackground(c, now / 1e9)
        drawLanes(c, now)
        drawJudgeLine(c)
        drawNotes(c)
        drawHud(c)
        drawJudgmentText(c, now)
        drawCountdown(c)
        drawEnding(c, now, dt)

        if (fs.phase == Phase.FINISHED && !finishedNotified) {
            finishedNotified = true
            mainHandler.post { onFinished() }
        }
    }

    private fun drawBackground(c: Canvas, t: Double) {
        c.drawRect(0f, 0f, vw, vh, bgPaint)
        for (i in 0 until bgN) {
            val ph = bgPh[i]
            val y = (((bgY[i] - t * bgSp[i]) % 1.0 + 1.0) % 1.0).toFloat() * vh
            val x = (bgX[i] + 0.015 * sin(t * 0.3 + ph)).toFloat() * vw
            val a = 0.5 + 0.5 * sin(t * 0.8 + ph)
            fill.color = Color.argb((30 + 60 * a).toInt(), 255, 255, 255)
            c.drawCircle(x, y, bgR[i], fill)
        }
    }

    private fun drawLanes(c: Canvas, now: Long) {
        fill.color = 0x40FFFFFF
        c.drawRect(laneLeft, 0f, laneRight, vh, fill)
        stroke.color = 0x88FFFFFF.toInt()
        stroke.strokeWidth = 1.5f * d
        for (i in 0..4) {
            val x = laneLeft + i * laneW
            c.drawLine(x, 0f, x, vh, stroke)
        }
        if (fs.phase == Phase.PLAYING || fs.phase == Phase.ENDING) {
            glowPaint.shader = glowShader
            for (i in 0 until 4) {
                val ageMs = (now - fs.laneTapMono[i]) / 1_000_000f
                if (ageMs in 0f..200f) {
                    glowPaint.alpha = ((1f - ageMs / 200f) * 150f).toInt()
                    val x0 = laneLeft + i * laneW
                    c.drawRect(x0, judgeY - vh * 0.45f, x0 + laneW, judgeY, glowPaint)
                }
            }
        }
    }

    private fun drawJudgeLine(c: Canvas) {
        fill.color = 0x26FFFFFF
        c.drawRect(laneLeft, judgeY - 12f * d, laneRight, judgeY + 12f * d, fill)
        fill.color = 0x55FFFFFF
        c.drawRect(laneLeft, judgeY - 5f * d, laneRight, judgeY + 5f * d, fill)
        fill.color = Color.WHITE
        c.drawRect(laneLeft, judgeY - 1.5f * d, laneRight, judgeY + 1.5f * d, fill)
    }

    private fun drawNotes(c: Canvas) {
        val notes = session.chart.notes
        val gt = fs.gameTimeNs
        val halfH = noteH / 2f
        val nw = laneW * 0.88f
        val r = noteH * 0.45f
        val halo = 3f * d
        synchronized(session.lock) {
            for (i in notes.indices) {
                val n = notes[i]
                val y = (judgeY - (n.timeNs - gt) * pxPerNs).toFloat()
                if (y < -noteH) break
                if (y > vh + noteH) continue
                if (session.judge.isJudged(i)) continue
                val cx = laneLeft + laneW * (n.lane + 0.5f)
                rect.set(cx - nw / 2f - halo, y - halfH - halo, cx + nw / 2f + halo, y + halfH + halo)
                fill.color = 0x558FD8FF
                c.drawRoundRect(rect, r + halo, r + halo, fill)
                rect.set(cx - nw / 2f, y - halfH, cx + nw / 2f, y + halfH)
                fill.color = 0xFFE9F7FF.toInt()
                c.drawRoundRect(rect, r, r, fill)
                stroke.color = 0xFF9ADCFF.toInt()
                stroke.strokeWidth = 2f * d
                c.drawRoundRect(rect, r, r, stroke)
            }
        }
    }

    private fun drawHud(c: Canvas) {
        val ph = fs.phase
        if (ph == Phase.COUNTDOWN || ph == Phase.PLAYING || ph == Phase.RESUMING || ph == Phase.PAUSED) {
            val cx = PAUSE_CX * d
            val cy = PAUSE_CY * d
            fill.color = 0x66FFFFFF
            c.drawCircle(cx, cy, 18f * d, fill)
            fill.color = 0xEEFFFFFF.toInt()
            rect.set(cx - 7f * d, cy - 8f * d, cx - 2.5f * d, cy + 8f * d)
            c.drawRect(rect, fill)
            rect.set(cx + 2.5f * d, cy - 8f * d, cx + 7f * d, cy + 8f * d)
            c.drawRect(rect, fill)
        }
        if (fs.score != scoreCache) {
            scoreCache = fs.score
            scoreStr = String.format(java.util.Locale.US, "%07d", fs.score)
        }
        textOut(c, scoreStr, vw - 20f * d, 44f * d + 14f * d, 32f * d, Color.WHITE, Paint.Align.RIGHT, 255)
        if (fs.combo > 0) {
            if (fs.combo != comboCache) {
                comboCache = fs.combo
                comboStr = fs.combo.toString()
            }
            val x = vw / 2f
            textOut(c, comboStr, x, vh * 0.30f, 64f * d, Color.WHITE, Paint.Align.CENTER, 255)
            textOut(c, "COMBO", x, vh * 0.30f + 32f * d, 20f * d, Color.WHITE, Paint.Align.CENTER, 255)
        }
    }

    private fun drawJudgmentText(c: Canvas, now: Long) {
        val j = fs.judgment ?: return
        val ageMs = (now - fs.judgmentMono) / 1_000_000f
        if (ageMs < 0f || ageMs > 550f) return
        val alpha = if (ageMs < 350f) 255 else (255f * (550f - ageMs) / 200f).toInt()
        val pop = 1f + 0.25f * max(0f, (80f - ageMs) / 80f)
        val size = min(laneW * 0.36f, 44f * d) * pop
        val x = (laneLeft + laneRight) / 2f
        val y = judgeY - laneW * 0.75f
        textOut(c, j.label, x, y, size, Palette.judgment(j), Paint.Align.CENTER, alpha)
        if (fs.tapped && j != com.example.tap4.core.Judgment.PERFECT_PLUS) {
            val fast = fs.deltaNs < 0
            textOut(
                c, if (fast) "FAST" else "LATE", x, y + size * 0.62f, size * 0.42f,
                if (fast) 0xFF5AA9FF.toInt() else 0xFFFF7B7B.toInt(), Paint.Align.CENTER, alpha
            )
        }
    }

    private fun drawCountdown(c: Canvas) {
        val remain: Long = when (fs.phase) {
            Phase.COUNTDOWN -> -fs.gameTimeNs
            Phase.RESUMING -> fs.resumeRemainNs
            else -> 0L
        }
        if (remain <= 0L) return
        val n = ceil(remain / 1e9).toInt().coerceIn(1, 3)
        val sub = remain - (n - 1) * Config.NS
        val f = (sub / 1e9f).coerceIn(0f, 1f)
        val size = min(150f * d, vw * 0.3f) * (1f + 0.35f * f)
        val alpha = (255f * (0.4f + 0.6f * f)).toInt()
        textOut(c, n.toString(), vw / 2f, vh * 0.42f + size * 0.35f, size, Color.WHITE, Paint.Align.CENTER, alpha)
    }

    // ---------------------------------------------------------------- effect

    private fun spawnBurst() {
        for (i in 0 until 100) {
            val a = rnd.nextFloat() * (2f * PI.toFloat())
            val sp = (200f + rnd.nextFloat() * 600f) * d
            val col = if (rnd.nextBoolean()) 0xFF9FE8FF.toInt() else Color.WHITE
            particles.add(
                Particle(
                    vw / 2f, vh / 2f, cos(a) * sp, sin(a) * sp, 400f * d,
                    0.9f + rnd.nextFloat() * 0.9f, (3f + rnd.nextFloat() * 5f) * d, col
                )
            )
        }
    }

    private val goldColors = intArrayOf(0xFFFFD54F.toInt(), 0xFFFFE9A0.toInt(), 0xFFFFC107.toInt(), Color.WHITE)

    private fun spawnGold() {
        particles.add(
            Particle(
                rnd.nextFloat() * vw, -10f * d, (rnd.nextFloat() - 0.5f) * 80f * d,
                (150f + rnd.nextFloat() * 300f) * d, 30f * d,
                2.2f + rnd.nextFloat() * 1.2f, (3f + rnd.nextFloat() * 5f) * d,
                goldColors[rnd.nextInt(goldColors.size)]
            )
        )
    }

    private fun drawEnding(c: Canvas, now: Long, dt: Float) {
        if (fs.phase != Phase.ENDING && fs.phase != Phase.FINISHED) return
        val kind = fs.endKind
        val elapsed = (now - fs.endingStartMono) / 1e9f
        val total = fs.endingDurNs / 1e9f

        if (!effectStarted) {
            effectStarted = true
            if (kind == EndKind.FULL_COMBO) spawnBurst()
        }
        if (kind == EndKind.ALL_PERFECT && elapsed < total - 0.4f) {
            apAcc += 70f * dt
            while (apAcc >= 1f) {
                apAcc -= 1f
                spawnGold()
            }
        }

        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life += dt
            if (p.life >= p.maxLife) {
                it.remove()
                continue
            }
            p.vy += p.g * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            val a = 1f - p.life / p.maxLife
            fill.color = (p.color and 0x00FFFFFF) or ((255f * a).toInt() shl 24)
            c.drawCircle(p.x, p.y, p.size, fill)
        }

        if (kind == EndKind.NONE) return
        val fade = if (elapsed > total - 0.3f) max(0f, (total - elapsed) / 0.3f) else 1f
        val alpha = (255f * fade).toInt()
        val pop = min(1f, elapsed / 0.45f)
        val ease = 1f - (1f - pop) * (1f - pop)
        val scale = 0.3f + 0.7f * ease
        if (kind == EndKind.FULL_COMBO) {
            glowText(c, "FULL COMBO", vw / 2f, vh * 0.45f, min(72f * d, vw * 0.13f) * scale, Color.WHITE, 0xFF4FD0FF.toInt(), alpha)
        } else {
            glowText(c, "ALL PERFECT", vw / 2f, vh * 0.45f, min(92f * d, vw * 0.125f) * scale, 0xFFFFD54F.toInt(), 0xFFFFA000.toInt(), alpha)
            val flash = max(0f, 1f - elapsed / 0.35f)
            if (flash > 0f) {
                fill.color = Color.argb((230f * flash).toInt(), 255, 255, 255)
                c.drawRect(0f, 0f, vw, vh, fill)
            }
        }
    }

    // ------------------------------------------------------------------ text

    private fun textOut(
        c: Canvas, s: String, x: Float, y: Float, size: Float,
        color: Int, align: Paint.Align, alpha: Int
    ) {
        tp.clearShadowLayer()
        tp.textSize = size
        tp.textAlign = align
        tp.strokeJoin = Paint.Join.ROUND
        tp.style = Paint.Style.STROKE
        tp.strokeWidth = size * 0.16f
        tp.color = 0xFF2B4170.toInt()
        tp.alpha = (alpha * 0.55f).toInt()
        c.drawText(s, x, y, tp)
        tp.style = Paint.Style.FILL
        tp.color = color
        tp.alpha = alpha
        c.drawText(s, x, y, tp)
    }

    private val glowW = floatArrayOf(0.42f, 0.30f, 0.18f)
    private val glowA = intArrayOf(28, 50, 90)

    private fun glowText(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, glow: Int, alpha: Int) {
        tp.clearShadowLayer()
        tp.textSize = size
        tp.textAlign = Paint.Align.CENTER
        tp.strokeJoin = Paint.Join.ROUND
        tp.style = Paint.Style.STROKE
        for (k in glowW.indices) {
            tp.strokeWidth = size * glowW[k]
            tp.color = glow
            tp.alpha = glowA[k] * alpha / 255
            c.drawText(s, x, y, tp)
        }
        tp.style = Paint.Style.FILL
        tp.color = color
        tp.alpha = alpha
        c.drawText(s, x, y, tp)
    }
}
