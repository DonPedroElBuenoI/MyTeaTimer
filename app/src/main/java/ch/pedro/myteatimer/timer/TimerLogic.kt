package ch.pedro.myteatimer.timer

/**
 * Reine Timer-Regeln ohne Android-Abhängigkeiten: Jede Funktion bekommt den aktuellen Zustand
 * und liefert den neuen zurück. Dadurch lassen sich die Regeln mit einfachen Unit-Tests prüfen.
 * Zeiten sind in [android.os.SystemClock.elapsedRealtime]-Millisekunden.
 */
object TimerLogic {

    /** Läuft oder klingelt gerade mindestens ein Timer? */
    fun hasActive(timers: List<TeaTimer>): Boolean = timers.any { it.isActive }

    fun find(timers: List<TeaTimer>, id: Int): TeaTimer? = timers.firstOrNull { it.id == id }

    /**
     * Die Anfangs-Timer (Schwarztee und Abkühlen), frisch gestartet. Mit [withHerbalTea] ersetzt
     * der Kräutertee den Schwarztee. [durationFor] liefert die (evtl. übersteuerte) Dauer.
     */
    fun initialTimers(
        now: Long,
        withHerbalTea: Boolean,
        durationFor: (TimerDefinition) -> Long
    ): List<TeaTimer> {
        val definitions =
            if (withHerbalTea) listOf(HERBAL_TEA_TIMER, COOL_DOWN_TIMER) else INITIAL_TIMERS
        return definitions.map { it.start(now, durationFor(it)) }
    }

    /** Setzt den Status des Timers [id]; andere Timer bleiben unverändert. */
    fun withStatus(timers: List<TeaTimer>, id: Int, status: TimerStatus): List<TeaTimer> =
        timers.map { if (it.id == id) it.copy(status = status) else it }

    /** Startet den Grüntee-Timer neu (ein evtl. vorhandener alter Grüntee wird ersetzt). */
    fun withGreenTea(timers: List<TeaTimer>, now: Long, duration: Long): List<TeaTimer> =
        timers.filterNot { it.id == TIMER_GREEN_TEA } + GREEN_TEA_TIMER.start(now, duration)

    /** Laufende Timer, deren Endzeit bereits vorbei ist (z. B. nach einem verpassten Alarm). */
    fun expired(timers: List<TeaTimer>, now: Long): List<TeaTimer> =
        timers.filter { it.status == TimerStatus.RUNNING && it.endElapsed <= now }

    /** Laufende Timer, deren Alarm in der Zukunft liegt. */
    fun pending(timers: List<TeaTimer>, now: Long): List<TeaTimer> =
        timers.filter { it.status == TimerStatus.RUNNING && it.endElapsed > now }

    /**
     * Laufende Timer in der Reihenfolge, in der ihre Benachrichtigungen gepostet werden müssen.
     * Android zeigt die zuletzt gepostete oben; deshalb absteigend, damit Schwarz- bzw.
     * Kräutertee zuoberst steht, gefolgt von Abkühlen und Grüntee.
     */
    fun runningInNotificationOrder(timers: List<TeaTimer>): List<TeaTimer> =
        timers.filter { it.status == TimerStatus.RUNNING }.sortedByDescending { displayOrder(it.id) }

    /** Ein Klingeln kann einen Prozess-Neustart nicht überdauern: gespeichertes RINGING → FINISHED. */
    fun restoredStatus(status: TimerStatus): TimerStatus =
        if (status == TimerStatus.RINGING) TimerStatus.FINISHED else status

    /**
     * Ein abgelaufener oder abgebrochener Kräutertee wird wieder durch den Schwarztee ersetzt
     * (gleicher Status, gleiche Position, Dauer [blackTeaDuration]). Ausserdem nach
     * Anzeigereihenfolge sortieren.
     */
    fun normalized(timers: List<TeaTimer>, blackTeaDuration: Long): List<TeaTimer> =
        timers.map { timer ->
            if (timer.id == TIMER_HERBAL_TEA && !timer.isActive) {
                timer.copy(
                    id = BLACK_TEA_TIMER.id,
                    label = BLACK_TEA_TIMER.label,
                    durationMillis = blackTeaDuration
                )
            } else {
                timer
            }
        }.sortedBy { displayOrder(it.id) }
}
