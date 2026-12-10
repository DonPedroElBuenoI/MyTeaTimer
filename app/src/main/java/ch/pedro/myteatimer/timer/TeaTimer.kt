package ch.pedro.myteatimer.timer

enum class TimerStatus { RUNNING, RINGING, FINISHED, CANCELLED }

data class TeaTimer(
    val id: Int,
    val label: String,
    val durationMillis: Long,
    /** Endzeitpunkt in [android.os.SystemClock.elapsedRealtime]-Zeit. */
    val endElapsed: Long,
    val status: TimerStatus,
) {
    val isActive: Boolean get() = status == TimerStatus.RUNNING || status == TimerStatus.RINGING
}

data class TimerDefinition(val id: Int, val label: String, val durationMillis: Long) {
    /** Startet den Timer; [duration] erlaubt eine im Admin-Bereich übersteuerte Dauer. */
    fun start(nowElapsed: Long, duration: Long = durationMillis) =
        TeaTimer(id, label, duration, nowElapsed + duration, TimerStatus.RUNNING)
}

const val TIMER_BLACK_TEA = 1
const val TIMER_COOL_DOWN = 2
const val TIMER_GREEN_TEA = 3
const val TIMER_HERBAL_TEA = 4

val BLACK_TEA_TIMER =
    TimerDefinition(id = TIMER_BLACK_TEA, label = "Schwarztee", durationMillis = 2 * 60 * 1000L)

val COOL_DOWN_TIMER =
    TimerDefinition(id = TIMER_COOL_DOWN, label = "Abkühlen für Grüntee", durationMillis = 21 * 60 * 1000L)

/** Timer, die beim App-Start automatisch laufen. */
val INITIAL_TIMERS = listOf(BLACK_TEA_TIMER, COOL_DOWN_TIMER)

/** Wird über „Weiter mit Grüntee“ gestartet. */
val GREEN_TEA_TIMER =
    TimerDefinition(id = TIMER_GREEN_TEA, label = "Grüntee", durationMillis = 2 * 60 * 1000L)

/**
 * Ersetzt über „Timer neu starten mit Kräutertee“ den Schwarztee. Ist er abgelaufen oder
 * abgebrochen, tritt wieder der Schwarztee an seine Stelle.
 */
val HERBAL_TEA_TIMER =
    TimerDefinition(id = TIMER_HERBAL_TEA, label = "Kräutertee", durationMillis = 8 * 60 * 1000L)

/** Alle Timer; die Reihenfolge gilt auch für die Einstellungen. */
val ALL_TIMERS = listOf(BLACK_TEA_TIMER, COOL_DOWN_TIMER, GREEN_TEA_TIMER, HERBAL_TEA_TIMER)

/** Anzeigereihenfolge (App und Benachrichtigungen): Der Kräutertee steht am Platz des Schwarztees. */
fun displayOrder(timerId: Int): Int = when (timerId) {
    TIMER_BLACK_TEA, TIMER_HERBAL_TEA -> 1
    TIMER_COOL_DOWN -> 2
    TIMER_GREEN_TEA -> 3
    else -> 4
}
