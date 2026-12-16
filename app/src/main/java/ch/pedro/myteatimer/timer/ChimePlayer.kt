package ch.pedro.myteatimer.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.VolumeShaper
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
 * in den Einstellungen (Ton und Vibration getrennt, je 0–60 s). Die 3 s lange Melodie wird von
 * Android in einer Schleife wiederholt und am Ende weich ausgeblendet. Beides kann jederzeit
 * gemeinsam gestoppt werden. Muss vom Main-Thread aus verwendet werden.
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
    /** Ein Melodie-Durchgang pro Timer-ID, einmal berechnet und dann wiederverwendet. */
    private val cycles = mutableMapOf<Int, ShortArray>()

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

    /** Melodie in Schleife abspielen; nach [durationMs] ausgeblendet und gestoppt. */
    private fun startSound(timerId: Int, durationMs: Int) {
        try {
            val data = cycleFor(timerId)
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
            // Ganzen Durchgang endlos wiederholen; gestoppt wird über den Handler.
            newTrack.setLoopPoints(0, data.size, -1)
            newTrack.play()
            track = newTrack

            // Am Ende weich ausblenden (die Schleife endet sonst mitten im Klang mit einem Knacken).
            val fadeMs = minOf(FADE_OUT_MS, durationMs)
            handler.postDelayed({ fadeOut(newTrack, fadeMs) }, (durationMs - fadeMs).toLong())
            handler.postDelayed({ stopSound() }, durationMs.toLong())
        } catch (_: Exception) {
            // Ohne Ton trotzdem weiter vibrieren.
            stopSound()
        }
    }

    private fun fadeOut(audioTrack: AudioTrack, fadeMs: Int) {
        if (audioTrack !== track) return
        val config = VolumeShaper.Configuration.Builder()
            .setDuration(fadeMs.toLong())
            .setCurve(floatArrayOf(0f, 1f), floatArrayOf(1f, 0f))
            .setInterpolatorType(VolumeShaper.Configuration.INTERPOLATOR_TYPE_LINEAR)
            .build()
        runCatching { audioTrack.createVolumeShaper(config).apply(VolumeShaper.Operation.PLAY) }
    }

    /** Nur den Ton beenden (die Vibration kann länger dauern). */
    private fun stopSound() {
        track?.let {
            runCatching { it.stop() }
            it.release()
        }
        track = null
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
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

    /** Ein Durchgang der Melodie als 16-Bit-Samples (60 % Lautstärke). */
    private fun cycleFor(timerId: Int): ShortArray = cycles.getOrPut(timerId) {
        val melody = synthesizeMelody(timerId, SAMPLE_RATE, SAMPLE_RATE * CYCLE_MS / 1000)
        ShortArray(melody.size) { i -> (melody[i] * 0.6f * Short.MAX_VALUE).toInt().toShort() }
    }
}
