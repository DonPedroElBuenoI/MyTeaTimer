package ch.pedro.myteatimer.timer

import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import ch.pedro.myteatimer.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zentrale Steuerung der Timer. Verbindet die Bausteine:
 * - [TimerLogic]: Regeln (was passiert mit dem Zustand),
 * - [TimerStore]: Speichern und Laden,
 * - [TimerAlarms]: Alarme bei Timer-Ende,
 * - [TimerNotifications], [ChimeService] und [ChimePlayer]: Meldungen und Ton.
 *
 * Wird von der Activity, dem [TimerReceiver], dem [ChimeService] und der Kachel verwendet
 * (immer auf dem Main-Thread).
 */
object TimerController {
    private val _timers = MutableStateFlow<List<TeaTimer>>(emptyList())
    val timers: StateFlow<List<TeaTimer>> = _timers.asStateFlow()

    private var loaded = false

    /**
     * Plant die Alarme laufender Timer erneut ein. Nötig, weil Android z. B. bei einem App-Update
     * alle Alarme löscht. Bereits abgelaufene Timer werden ohne Ton als fertig markiert.
     */
    fun restoreAlarms(context: Context) {
        ensureLoaded(context)
        val now = SystemClock.elapsedRealtime()
        TimerLogic.pending(_timers.value, now).forEach { TimerAlarms.schedule(context, it) }
        TimerLogic.expired(_timers.value, now).forEach { timer ->
            updateStatus(context, timer.id, TimerStatus.FINISHED)
            TimerNotifications.cancel(context, timer.id)
        }
    }

    /** Startet die Anfangs-Timer, sofern gerade keiner läuft oder klingelt. */
    fun startAllIfIdle(context: Context) {
        ensureLoaded(context)
        if (TimerLogic.hasActive(_timers.value)) return
        startInitialTimers(context)
    }

    /**
     * Wie „Timer neu starten“, aber nur wenn gerade kein Timer läuft oder klingelt.
     * Wird von der Schnelleinstellungs-Kachel verwendet.
     */
    fun restartAllIfIdle(context: Context) {
        ensureLoaded(context)
        if (TimerLogic.hasActive(_timers.value)) return
        restartAll(context)
    }

    /**
     * Setzt alles auf den Zustand eines frischen App-Starts zurück: Ton stoppen, alle Alarme und
     * Benachrichtigungen entfernen und die Anfangs-Timer neu starten.
     */
    fun restartAll(context: Context, withHerbalTea: Boolean = false) {
        ensureLoaded(context)
        ChimePlayer.stop()
        ALL_TIMERS.forEach {
            TimerAlarms.cancel(context, it.id)
            TimerNotifications.cancel(context, it.id)
        }
        startInitialTimers(context, withHerbalTea)
    }

    /** Startet die Anfangs-Timer; mit [withHerbalTea] ersetzt der Kräutertee den Schwarztee. */
    private fun startInitialTimers(context: Context, withHerbalTea: Boolean = false) {
        val settings = AppSettings.load(context)
        val newTimers = TimerLogic.initialTimers(
            SystemClock.elapsedRealtime(), withHerbalTea, settings::durationFor
        )
        // Eine evtl. noch sichtbare Grüntee-Meldung entfernen.
        TimerNotifications.cancel(context, TIMER_GREEN_TEA)
        save(context, newTimers)
        newTimers.forEach { TimerAlarms.schedule(context, it) }
        showRunningNotifications(context)
    }

    /**
     * Stoppt den Abkühl-Timer (falls er noch läuft oder klingelt) und startet den Grüntee-Timer.
     * Läuft der Grüntee-Timer bereits, passiert nichts.
     */
    fun continueWithGreenTea(context: Context) {
        ensureLoaded(context)
        when (find(TIMER_COOL_DOWN)?.status) {
            TimerStatus.RUNNING -> cancel(context, TIMER_COOL_DOWN)
            TimerStatus.RINGING -> ChimePlayer.stop()
            else -> Unit
        }
        if (find(TIMER_GREEN_TEA)?.isActive == true) return

        val duration = AppSettings.load(context).durationFor(GREEN_TEA_TIMER)
        save(context, TimerLogic.withGreenTea(_timers.value, SystemClock.elapsedRealtime(), duration))
        find(TIMER_GREEN_TEA)?.let { TimerAlarms.schedule(context, it) }
        // Alle neu anzeigen, damit der Schwarztee oberhalb des Grüntees bleibt.
        showRunningNotifications(context)
    }

    fun cancel(context: Context, id: Int) {
        ensureLoaded(context)
        if (find(id)?.status != TimerStatus.RUNNING) return
        TimerAlarms.cancel(context, id)
        TimerNotifications.cancel(context, id)
        updateStatus(context, id, TimerStatus.CANCELLED)
    }

    /** Alarm bei Timer-Ende (vom [TimerReceiver]); [onComplete] gibt den Receiver wieder frei. */
    fun onTimerFinished(context: Context, id: Int, onComplete: () -> Unit) {
        val appContext = context.applicationContext
        ensureLoaded(appContext)
        val timer = find(id)
        if (timer == null || timer.status != TimerStatus.RUNNING) {
            onComplete()
            return
        }
        updateStatus(appContext, id, TimerStatus.RINGING)
        // Ton über einen Vordergrunddienst, sonst schaltet Android ihn im Hintergrund stumm.
        val serviceStarted = runCatching {
            ContextCompat.startForegroundService(appContext, ChimeService.intent(appContext, id))
        }.isSuccess
        if (serviceStarted) {
            onComplete()
            return
        }
        // Rückfall: direkt abspielen (im Hintergrund evtl. stumm, Vibration funktioniert).
        TimerNotifications.showRinging(appContext, timer)
        ChimePlayer.play(appContext, id) {
            onChimeFinished(appContext, timer)
            onComplete()
        }
    }

    /** Der klingelnde Timer mit dieser ID oder null, falls er nicht (mehr) klingelt. */
    fun ringingTimer(context: Context, id: Int): TeaTimer? {
        ensureLoaded(context)
        return find(id)?.takeIf { it.status == TimerStatus.RINGING }
    }

    /**
     * Ton ist fertig (abgelaufen oder gestoppt): Timer als fertig markieren und die Fertig-Meldung
     * zeigen. [timer] ist der Timer beim Klingeln, damit z. B. „Kräutertee – fertig!“ erscheint,
     * auch wenn an seiner Stelle danach wieder der Schwarztee steht.
     */
    fun onChimeFinished(context: Context, timer: TeaTimer) {
        ensureLoaded(context)
        if (find(timer.id)?.status != TimerStatus.RINGING) return
        updateStatus(context, timer.id, TimerStatus.FINISHED)
        TimerNotifications.showFinished(context, timer)
    }

    fun stopSound() {
        ChimePlayer.stop()
    }

    /** Zeigt die Benachrichtigungen laufender Timer erneut an (z. B. nach erteilter Berechtigung). */
    fun refreshNotifications(context: Context) {
        ensureLoaded(context)
        showRunningNotifications(context)
    }

    private fun showRunningNotifications(context: Context) {
        TimerLogic.runningInNotificationOrder(_timers.value)
            .forEach { TimerNotifications.showRunning(context, it) }
    }

    private fun find(id: Int) = TimerLogic.find(_timers.value, id)

    private fun updateStatus(context: Context, id: Int, status: TimerStatus) {
        save(context, TimerLogic.withStatus(_timers.value, id, status))
    }

    // --- Zustand laden und speichern ---

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val stored = TimerStore.load(context)
            .map { it.copy(status = TimerLogic.restoredStatus(it.status)) }
        _timers.value = normalized(context, stored)
    }

    private fun normalized(context: Context, timers: List<TeaTimer>): List<TeaTimer> =
        TimerLogic.normalized(timers, AppSettings.load(context).durationFor(BLACK_TEA_TIMER))

    private fun save(context: Context, newTimers: List<TeaTimer>) {
        val timers = normalized(context, newTimers)
        _timers.value = timers
        TimerStore.save(context, timers)
    }
}
