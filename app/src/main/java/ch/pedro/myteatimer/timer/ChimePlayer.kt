package ch.pedro.myteatimer.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import ch.pedro.myteatimer.settings.AppSettings

/**
 * Spielt die Melodie des Timers ab (siehe Melodies.kt) und vibriert. Wie lange jeweils, steht
 * in den Einstellungen (Ton und Vibration getrennt, je 0–60 s); die 3 s lange Melodie wird
 * dafür wiederholt. Beides kann jederzeit gemeinsam gestoppt werden. Muss vom Main-Thread aus
 * verwendet werden.
 */
object ChimePlayer {
    private const val SAMPLE_RATE = 44_100
    /** Länge eines Klang-Durchgangs. */
    private const val CYCLE_MS = 3_000
    private const val FADE_OUT_MS = 300

    private val handler = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var vibrator: Vibrator? = null
    private var onDone: (() -> Unit)? = null
    /** Ein Melodie-Durchgang pro Timer-ID. */
    private val cycles = mutableMapOf<Int, FloatArray>()

    /** Zuletzt erzeugte Tonspur (Timer-ID, Dauer), damit sie nicht neu berechnet wird. */
    private var cachedPcm: Triple<Int, Int, ShortArray>? = null

    private val alarmAudioAttributes: AudioAttributes
        get() = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /**
     * Startet Klang und Vibration. [onFinished] wird genau einmal aufgerufen – nach Ablauf oder bei [stop].
     */
    fun play(context: Context, timerId: Int, onFinished: () -> Unit) {
        stop()
        onDone = onFinished
        val settings = AppSettings.load(context)
        val soundMs = settings.soundSeconds * 1000
        val vibrationMs = settings.vibrationSeconds * 1000
        if (vibrationMs > 0) startVibration(context, vibrationMs.toLong())
        if (soundMs > 0) startSound(timerId, soundMs)
        // Fertig, sobald Ton und Vibration beide vorbei sind.
        handler.postDelayed({ stop() }, maxOf(soundMs, vibrationMs) + 100L)
    }

    private fun startSound(timerId: Int, durationMs: Int) {
        try {
            val data = pcmFor(timerId, durationMs)
            val newTrack = AudioTrack.Builder()
                .setAudioAttributes(alarmAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(data.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            newTrack.write(data, 0, data.size)
            newTrack.play()
            track = newTrack
        } catch (_: Exception) {
            // Ohne Ton trotzdem weiter vibrieren.
            track = null
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        track?.let {
            runCatching { it.stop() }
            it.release()
        }
        track = null
        vibrator?.cancel()
        vibrator = null
        val callback = onDone
        onDone = null
        callback?.invoke()
    }

    private fun startVibration(context: Context, durationMs: Long) {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        if (v == null || !v.hasVibrator()) return

        val effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, alarmAudioAttributes)
        }
        vibrator = v
    }

    /** Tonspur der gewünschten Länge: Melodie wiederholt, am Ende weich ausgeblendet. */
    private fun pcmFor(timerId: Int, durationMs: Int): ShortArray {
        cachedPcm?.let { if (it.first == timerId && it.second == durationMs) return it.third }
        val cycle = cycles.getOrPut(timerId) {
            synthesizeMelody(timerId, SAMPLE_RATE, SAMPLE_RATE * CYCLE_MS / 1000)
        }
        val total = SAMPLE_RATE / 1000 * durationMs
        val fadeSamples = minOf(SAMPLE_RATE / 1000 * FADE_OUT_MS, total)
        val data = ShortArray(total) { i ->
            val fade = if (i > total - fadeSamples) (total - i).toFloat() / fadeSamples else 1f
            (cycle[i % cycle.size] * fade * 0.6f * Short.MAX_VALUE).toInt().toShort()
        }
        cachedPcm = Triple(timerId, durationMs, data)
        return data
    }
}
