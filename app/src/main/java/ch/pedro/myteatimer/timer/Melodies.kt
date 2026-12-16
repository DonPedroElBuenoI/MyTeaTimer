package ch.pedro.myteatimer.timer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Ein Teilton eines Instruments: Frequenzverhältnis zum Grundton, Lautstärke, Abklingrate (1/s). */
private class Partial(val ratio: Double, val amp: Double, val decay: Double)

/** Klangfarbe: Summe von Teiltönen mit kurzem Anschlag. */
private class Voice(val attackSec: Double, val partials: List<Partial>)

private class Note(val startSec: Double, val freq: Double, val voice: Voice, val gain: Double = 1.0)

// --- Klangfarben ---

/** Dunkle Glocke: kaum Obertöne, langer, gedeckter Nachklang. */
private val DARK_BELL = Voice(
    0.008, listOf(Partial(1.0, 1.0, 1.6), Partial(2.0, 0.15, 4.0), Partial(2.4, 0.08, 5.0))
)

/** Tiefer Gong: leicht unharmonische Obertöne, langer Nachklang. */
private val GONG = Voice(
    0.01, listOf(
        Partial(1.0, 1.0, 0.9), Partial(2.0, 0.45, 1.4),
        Partial(2.76, 0.25, 1.9), Partial(4.07, 0.12, 2.6)
    )
)

/** Celesta/Glas: hell und klar, mit glitzerndem hohem Teilton. */
private val GLASS = Voice(
    0.002, listOf(Partial(1.0, 1.0, 3.5), Partial(4.0, 0.25, 9.0), Partial(6.0, 0.08, 14.0))
)

/** Gezupfte Saite (Koto/Harfe): weicher Anschlag, rasch abklingend. */
private val PLUCK = Voice(
    0.003, listOf(
        Partial(1.0, 1.0, 4.0), Partial(2.0, 0.5, 7.0),
        Partial(3.0, 0.25, 10.0), Partial(4.0, 0.1, 13.0)
    )
)

/** Marimba: rund und hell, kurzer Obertonanteil. */
private val MARIMBA = Voice(
    0.004, listOf(
        Partial(1.0, 1.0, 4.5), Partial(3.0, 0.12, 12.0),
        Partial(4.0, 0.35, 18.0), Partial(10.0, 0.05, 40.0)
    )
)

// --- Noten (Hz) ---

private const val G3 = 196.00
private const val D4 = 293.66
private const val G4 = 392.00
private const val BB4 = 466.16
private const val C5 = 523.25
private const val D5 = 587.33
private const val E5 = 659.25
private const val G5 = 783.99
private const val A5 = 880.00
private const val C6 = 1046.50
private const val E6 = 1318.51

// --- Melodien, je ein Durchgang von etwa 3 s ---

/**
 * Schwarztee „Dunkler Gong“: tiefer Gong, dann ein langsam absteigender g-Moll-Dreiklang
 * (D–B–G), der dunkel auf dem tiefen D endet.
 */
private val BLACK_TEA_MELODY = listOf(
    Note(0.00, G3, GONG, 1.2),
    Note(0.55, D5, DARK_BELL, 0.55),
    Note(0.95, BB4, DARK_BELL, 0.6),
    Note(1.35, G4, DARK_BELL, 0.65),
    Note(1.85, D4, DARK_BELL, 0.75),
)

/** Abkühlen „Fallende Eiskristalle“: hohe, absteigende Glastöne. */
private val COOL_DOWN_MELODY = listOf(
    Note(0.00, E6, GLASS),
    Note(0.22, C6, GLASS),
    Note(0.44, A5, GLASS),
    Note(0.66, E5, GLASS),
    Note(0.88, C5, GLASS),
    Note(1.60, E6, GLASS, 0.5),
    Note(1.80, C6, GLASS, 0.4),
)

/** Grüntee „Bambusgarten“: ruhige pentatonische Melodie, gezupft, mit kleinen Pausen. */
private val GREEN_TEA_MELODY = listOf(
    Note(0.00, D5, PLUCK),
    Note(0.30, E5, PLUCK),
    Note(0.60, G5, PLUCK),
    Note(0.90, A5, PLUCK),
    Note(1.45, G5, PLUCK, 0.9),
    Note(1.85, E5, PLUCK, 0.8),
)

/**
 * Kräutertee „Blumenwiese“: schnell aufspringender C-Dur-Lauf, verspielte Sprünge und ein
 * heller Schlussakkord – Marimba-Klang.
 */
private val HERBAL_TEA_MELODY = listOf(
    Note(0.00, C5, MARIMBA, 0.8),
    Note(0.12, E5, MARIMBA, 0.85),
    Note(0.24, G5, MARIMBA, 0.9),
    Note(0.36, C6, MARIMBA),
    Note(0.60, A5, MARIMBA, 0.8),
    Note(0.72, C6, MARIMBA, 0.9),
    Note(0.96, G5, MARIMBA, 0.8),
    Note(1.08, C6, MARIMBA, 0.9),
    Note(1.32, E6, MARIMBA),
    Note(1.32, C6, MARIMBA, 0.6),
    Note(1.32, G5, MARIMBA, 0.5),
)

private fun melodyFor(timerId: Int): List<Note> = when (timerId) {
    TIMER_COOL_DOWN -> COOL_DOWN_MELODY
    TIMER_GREEN_TEA -> GREEN_TEA_MELODY
    TIMER_HERBAL_TEA -> HERBAL_TEA_MELODY
    else -> BLACK_TEA_MELODY
}

/**
 * Erzeugt einen Durchgang der Melodie des Timers als Samples, auf ±1 normiert.
 * [cycleSamples] ist die Länge eines Durchgangs.
 */
internal fun synthesizeMelody(timerId: Int, sampleRate: Int, cycleSamples: Int): FloatArray {
    val mix = FloatArray(cycleSamples)
    for (note in melodyFor(timerId)) {
        val startIndex = (note.startSec * sampleRate).toInt()
        for (i in startIndex until cycleSamples) {
            val t = (i - startIndex).toDouble() / sampleRate
            val attack = min(1.0, t / note.voice.attackSec)
            var sample = 0.0
            for (p in note.voice.partials) {
                sample += p.amp * sin(2 * PI * note.freq * p.ratio * t) * exp(-t * p.decay)
            }
            mix[i] += (sample * attack * note.gain).toFloat()
        }
    }
    val peak = mix.maxOf { abs(it) }.coerceAtLeast(1e-6f)
    // Ende jedes Durchgangs leicht ausblenden, damit beim Wiederholen kein Knacken entsteht
    // (z. B. der Gong klingt nach 3 s noch leise nach).
    val tail = min(sampleRate / 4, cycleSamples)
    return FloatArray(cycleSamples) { i ->
        val fade = if (i > cycleSamples - tail) (cycleSamples - i).toFloat() / tail else 1f
        mix[i] / peak * fade
    }
}
