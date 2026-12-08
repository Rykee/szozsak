package com.deathscoffer.szozsak.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.deathscoffer.szozsak.game.Login
import com.deathscoffer.szozsak.game.Mark
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/** A provider login that left for the provider's page, remembered until it comes back. */
data class PendingLogin(val state: String, val provider: Login, val match: String?)

/** What the app keeps on the phone: the session, the sound choice, and a provider login on its way. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("szozsak", Context.MODE_PRIVATE)

    var session: String?
        get() = prefs.getString("session", null)
        set(value) = prefs.edit().apply { if (value == null) remove("session") else putString("session", value) }.apply()

    /** How much bigger than the fitting size the player wants the board. */
    var zoom: Float
        get() = prefs.getFloat("zoom", 1f)
        set(value) = prefs.edit().putFloat("zoom", value).apply()

    var muted: Boolean
        get() = prefs.getBoolean("muted", false)
        set(value) = prefs.edit().putBoolean("muted", value).apply()

    fun savePending(pending: PendingLogin) {
        prefs.edit()
            .putString("pending.state", pending.state)
            .putString("pending.provider", pending.provider.name)
            .putString("pending.match", pending.match)
            .apply()
    }

    /** Takes the pending login out, whatever it holds. */
    fun takePending(): PendingLogin? {
        val state = prefs.getString("pending.state", null)
        val provider = prefs.getString("pending.provider", null)?.let { name -> Login.entries.firstOrNull { it.name == name } }
        val match = prefs.getString("pending.match", null)
        prefs.edit().remove("pending.state").remove("pending.provider").remove("pending.match").apply()
        return if (state != null && provider != null) PendingLogin(state, provider, match) else null
    }
}

private enum class Wave { SINE, TRIANGLE, SAWTOOTH }

private data class Tone(
    val frequency: Double,
    val duration: Double,
    val delay: Double = 0.0,
    val wave: Wave = Wave.SINE,
    val volume: Double = 0.12,
    val slideTo: Double? = null,
)

/**
 * The game's sound effects, synthesized like the website's Web Audio tones, so the app ships no audio files.
 * Each effect is mixed into one buffer and played on a thread of its own, so a key click never waits for a reveal.
 */
class Sound(private val store: Store) {
    private val player = Executors.newCachedThreadPool()

    var muted: Boolean
        get() = store.muted
        set(value) {
            store.muted = value
        }

    fun key() = play(listOf(Tone(520.0, 0.05, wave = Wave.TRIANGLE, volume = 0.06)))
    fun backspace() = play(listOf(Tone(360.0, 0.06, wave = Wave.TRIANGLE, volume = 0.05)))
    fun refuse() = play(listOf(Tone(150.0, 0.18, wave = Wave.SAWTOOTH, volume = 0.05, slideTo = 110.0)))

    /** One tone per tile, timed to each tile's flip. */
    fun reveal(marks: List<Mark>, stepSeconds: Double, firstDelaySeconds: Double) = play(
        marks.mapIndexed { index, mark ->
            val frequency = when (mark) {
                Mark.GREEN -> 784.0
                Mark.YELLOW -> 587.0
                Mark.GREY -> 330.0
            }
            Tone(frequency, 0.16, delay = firstDelaySeconds + index * stepSeconds, volume = 0.08)
        },
    )

    fun win() = play(listOf(523.0, 659.0, 784.0, 1047.0).mapIndexed { index, frequency -> Tone(frequency, 0.28, delay = index * 0.11, wave = Wave.TRIANGLE, volume = 0.1) })
    fun lose() = play(listOf(392.0, 349.0, 294.0).mapIndexed { index, frequency -> Tone(frequency, 0.35, delay = index * 0.18, wave = Wave.TRIANGLE, volume = 0.08) })

    private fun play(tones: List<Tone>) {
        if (muted || tones.isEmpty()) return
        player.execute { runCatching { playNow(tones) } }
    }

    private fun playNow(tones: List<Tone>) {
        val rate = 44_100
        val length = (tones.maxOf { it.delay + it.duration + 0.02 } * rate).toInt()
        val mix = DoubleArray(length)
        for (tone in tones) {
            val start = (tone.delay * rate).toInt()
            val count = (tone.duration * rate).toInt()
            var phase = 0.0
            for (index in 0 until count) {
                val t = index.toDouble() / rate
                val frequency = tone.slideTo?.let { tone.frequency * exp(ln(it / tone.frequency) * t / tone.duration) } ?: tone.frequency
                phase += frequency / rate
                val cycle = phase - phase.toLong()
                val sample = when (tone.wave) {
                    Wave.SINE -> sin(2 * PI * cycle)
                    Wave.TRIANGLE -> 4 * abs(cycle - 0.5) - 1
                    Wave.SAWTOOTH -> 2 * cycle - 1
                }
                // A 10 ms attack to the volume, then an exponential fall to silence at the tone's end.
                val envelope = if (t < 0.01) tone.volume * t / 0.01 else tone.volume * exp(ln(0.0001 / tone.volume) * (t - 0.01) / max(0.001, tone.duration - 0.01))
                if (start + index < length) mix[start + index] += sample * envelope
            }
        }
        val pcm = ShortArray(length) { (mix[it].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort() }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep((length * 1000L / rate) + 50)
        track.release()
    }
}
