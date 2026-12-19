package com.example.tap4.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.example.tap4.core.EndKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

interface SoundPlayer {
    fun play(kind: EndKind)
    fun release()
}

/** プログラムで合成した効果音（オリジナル）。 */
object Synth {
    const val RATE = 44100

    private fun mix(buf: FloatArray, freq: Double, startSec: Double, durSec: Double, amp: Float, decay: Double) {
        val s0 = (startSec * RATE).toInt()
        val n = (durSec * RATE).toInt()
        for (i in 0 until n) {
            val idx = s0 + i
            if (idx >= buf.size) break
            val t = i.toDouble() / RATE
            val env = min(1.0, t / 0.005) * exp(-t * decay)
            val v = sin(2 * PI * freq * t) + 0.3 * sin(4 * PI * freq * t)
            buf[idx] += (v * env * amp).toFloat()
        }
    }

    private fun toPcm(buf: FloatArray): ShortArray {
        var peak = 0.0001f
        for (v in buf) if (abs(v) > peak) peak = abs(v)
        val g = 0.8f / peak
        return ShortArray(buf.size) { (buf[it] * g * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    fun fullCombo(): ShortArray {
        val buf = FloatArray((0.9 * RATE).toInt())
        mix(buf, 784.0, 0.00, 0.5, 0.25f, 6.0)
        mix(buf, 987.77, 0.09, 0.5, 0.25f, 6.0)
        mix(buf, 1174.66, 0.18, 0.6, 0.25f, 5.0)
        return toPcm(buf)
    }

    fun allPerfect(): ShortArray {
        val buf = FloatArray((1.9 * RATE).toInt())
        val arp = doubleArrayOf(523.25, 659.25, 783.99, 1046.5, 1318.5, 1568.0)
        for (i in arp.indices) mix(buf, arp[i], i * 0.08, 0.9, 0.18f, 4.0)
        val chord = doubleArrayOf(1046.5, 1318.5, 1568.0, 2093.0)
        for (f in chord) mix(buf, f, 0.5, 1.3, 0.12f, 2.5)
        mix(buf, 3136.0, 0.62, 1.0, 0.05f, 3.5)
        return toPcm(buf)
    }
}

/**
 * 効果音の再生。差し替えかた：res/raw/ に se_full_combo.(wav/mp3/ogg) と
 * se_all_perfect.(wav/mp3/ogg) を置くと、合成音の代わりにそのファイルが鳴る。
 */
class DefaultSoundPlayer(context: Context) : SoundPlayer {
    private val ctx = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val fc: ShortArray by lazy { Synth.fullCombo() }
    private val ap: ShortArray by lazy { Synth.allPerfect() }

    override fun play(kind: EndKind) {
        if (kind == EndKind.NONE) return
        val name = if (kind == EndKind.ALL_PERFECT) "se_all_perfect" else "se_full_combo"
        val id = ctx.resources.getIdentifier(name, "raw", ctx.packageName)
        if (id != 0 && playRaw(id)) return
        playSynth(if (kind == EndKind.ALL_PERFECT) ap else fc)
    }

    private fun playRaw(id: Int): Boolean {
        return try {
            val mp = MediaPlayer.create(ctx, id) ?: return false
            mp.setOnCompletionListener { it.release() }
            mp.start()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun playSynth(pcm: ShortArray) {
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Synth.RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            val ms = pcm.size * 1000L / Synth.RATE + 500L
            handler.postDelayed({
                try {
                    track.release()
                } catch (e: Exception) {
                }
            }, ms)
        } catch (e: Exception) {
        }
    }

    override fun release() {
        handler.removeCallbacksAndMessages(null)
    }
}
