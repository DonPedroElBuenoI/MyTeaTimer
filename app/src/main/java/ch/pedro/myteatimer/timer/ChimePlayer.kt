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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Spielt einen sanften, 3 Sekunden langen Glockenspiel-Klang ab und vibriert gleich lang.
 * Beides kann jederzeit gemeinsam gestoppt werden. Muss vom Main-Thread aus verwendet werden.
 */
object ChimePlayer {
    private const val SAMPLE_RATE = 44_100
    private const val DURATION_MS = 3_000

    private val handler = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var vibrator: Vibrator? = null
    private var onDone: (() -> Unit)? = null
    private val pcm: ShortArray by lazy { generateChime() }

    private val alarmAudioAttributes: AudioAttributes
        get() = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /**
     * Startet Klang und Vibration. [onFinished] wird genau einmal aufgerufen – nach Ablauf oder bei [stop].
     */
    fun play(context: Context, onFinished: () -> Unit) {
        stop()
        onDone = onFinished
        startVibration(context)
        try {
            val data = pcm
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
        handler.postDelayed({ stop() }, DURATION_MS + 100L)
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

    private fun startVibration(context: Context) {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        if (v == null || !v.hasVibrator()) return

        val effect = VibrationEffect.createOneShot(DURATION_MS.toLong(), VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, alarmAudioAttributes)
        }
        vibrator = v
    }

    /** Erzeugt einen C-Dur-Dreiklang, dessen Töne nacheinander angeschlagen werden und weich ausklingen. */
    private fun generateChime(): ShortArray {
        val total = SAMPLE_RATE * DURATION_MS / 1000
        val mix = FloatArray(total)
        val notes = listOf(
            0.00 to 523.25,  // C5
            0.35 to 659.25,  // E5
            0.70 to 783.99,  // G5
            1.40 to 1046.50, // C6
        )
        for ([startSec, freq] in notes) {
            val startIndex = (startSec * SAMPLE_RATE).toInt()
            for (i in startIndex until total) {
                val t = (i - startIndex).toDouble() / SAMPLE_RATE
                val envelope = exp(-t * 2.2) * min(1.0, t / 0.005)
                val tone = sin(2 * PI * freq * t) + 0.3 * sin(4 * PI * freq * t) * exp(-t * 3)
                mix[i] += (tone * envelope).toFloat()
            }
        }
        val fadeSamples = (0.3 * SAMPLE_RATE).toInt()
        val peak = mix.maxOf { abs(it) }.coerceAtLeast(1e-6f)
        return ShortArray(total) { i ->
            val fade = if (i > total - fadeSamples) (total - i).toFloat() / fadeSamples else 1f
            (mix[i] / peak * fade * 0.6f * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
