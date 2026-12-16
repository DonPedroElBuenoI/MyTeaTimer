package ch.pedro.myteatimer.timer

import android.app.AlarmManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import ch.pedro.myteatimer.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zentrale Steuerung der Timer: Zustand, Alarme, Benachrichtigungen und Ton.
 * Wird von der Activity und vom [TimerReceiver] verwendet (immer auf dem Main-Thread).
 */
object TimerController {
    private const val PREFS_NAME = "tea_timers"
    private const val KEY_BOOT_COUNT = "boot_count"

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
        _timers.value.filter { it.status == TimerStatus.RUNNING }.forEach { timer ->
            if (timer.endElapsed > now) {
                scheduleAlarm(context, timer)
            } else {
                updateStatus(context, timer.id, TimerStatus.FINISHED)
                TimerNotifications.cancel(context, timer.id)
            }
        }
    }

    /** Startet die Anfangs-Timer, sofern gerade keiner läuft oder klingelt. */
    fun startAllIfIdle(context: Context) {
        ensureLoaded(context)
        if (_timers.value.any { it.isActive }) return
        startInitialTimers(context)
    }

    /**
     * Wie „Timer neu starten“, aber nur wenn gerade kein Timer läuft oder klingelt.
     * Wird aufgerufen, wenn die bereits laufende App wieder in den Vordergrund kommt.
     */
    fun restartAllIfIdle(context: Context) {
        ensureLoaded(context)
        if (_timers.value.any { it.isActive }) return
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
            alarmManager(context).cancel(alarmIntent(context, it.id))
            TimerNotifications.cancel(context, it.id)
        }
        startInitialTimers(context, withHerbalTea)
    }

    /** Startet die Anfangs-Timer; mit [withHerbalTea] ersetzt der Kräutertee den Schwarztee. */
    private fun startInitialTimers(context: Context, withHerbalTea: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val settings = AppSettings.load(context)
        val definitions =
            if (withHerbalTea) listOf(HERBAL_TEA_TIMER, COOL_DOWN_TIMER) else INITIAL_TIMERS
        val newTimers = definitions.map { it.start(now, settings.durationFor(it)) }
        // Eine evtl. noch sichtbare Grüntee-Meldung entfernen.
        TimerNotifications.cancel(context, TIMER_GREEN_TEA)
        save(context, newTimers)
        newTimers.forEach { scheduleAlarm(context, it) }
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

        val greenTea = GREEN_TEA_TIMER.start(
            SystemClock.elapsedRealtime(),
            AppSettings.load(context).durationFor(GREEN_TEA_TIMER)
        )
        save(context, _timers.value.filterNot { it.id == TIMER_GREEN_TEA } + greenTea)
        scheduleAlarm(context, greenTea)
        // Alle neu anzeigen, damit der Schwarztee oberhalb des Grüntees bleibt.
        showRunningNotifications(context)
    }

    fun cancel(context: Context, id: Int) {
        ensureLoaded(context)
        val timer = find(id) ?: return
        if (timer.status != TimerStatus.RUNNING) return
        alarmManager(context).cancel(alarmIntent(context, id))
        TimerNotifications.cancel(context, id)
        updateStatus(context, id, TimerStatus.CANCELLED)
    }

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

    /**
     * Zeigt die Benachrichtigungen aller laufenden Timer an. Android zeigt die zuletzt gepostete
     * oben; deshalb in absteigender Anzeigereihenfolge posten, damit Schwarz- bzw. Kräutertee
     * zuoberst steht, gefolgt von Abkühlen und Grüntee.
     */
    private fun showRunningNotifications(context: Context) {
        _timers.value.filter { it.status == TimerStatus.RUNNING }
            .sortedByDescending { displayOrder(it.id) }
            .forEach { TimerNotifications.showRunning(context, it) }
    }

    private fun scheduleAlarm(context: Context, timer: TeaTimer) {
        val am = alarmManager(context)
        val pi = alarmIntent(context, timer.id)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.endElapsed, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.endElapsed, pi)
        }
    }

    private fun alarmIntent(context: Context, id: Int) =
        TimerReceiver.pendingIntent(context, TimerReceiver.ACTION_FINISHED, id)

    private fun alarmManager(context: Context) =
        context.getSystemService(AlarmManager::class.java)

    private fun find(id: Int) = _timers.value.firstOrNull { it.id == id }

    private fun updateStatus(context: Context, id: Int, status: TimerStatus) {
        save(context, _timers.value.map { if (it.id == id) it.copy(status = status) else it })
    }

    // --- Persistenz ---

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = prefs(context)
        // elapsedRealtime beginnt nach einem Neustart bei 0 – alte Werte sind dann ungültig.
        if (prefs.getInt(KEY_BOOT_COUNT, -1) != bootCount(context)) return
        _timers.value = normalized(context, ALL_TIMERS.mapNotNull { def ->
            val statusName = prefs.getString("status_${def.id}", null) ?: return@mapNotNull null
            var status = runCatching { TimerStatus.valueOf(statusName) }.getOrNull()
                ?: return@mapNotNull null
            // Ein Klingeln kann einen Prozess-Neustart nicht überdauern.
            if (status == TimerStatus.RINGING) status = TimerStatus.FINISHED
            TeaTimer(
                def.id, def.label,
                prefs.getLong("duration_${def.id}", def.durationMillis),
                prefs.getLong("end_${def.id}", 0L),
                status
            )
        })
    }

    /**
     * Ein abgelaufener oder abgebrochener Kräutertee wird wieder durch den Schwarztee ersetzt
     * (gleicher Status, gleiche Position). Ausserdem nach Anzeigereihenfolge sortieren.
     */
    private fun normalized(context: Context, timers: List<TeaTimer>): List<TeaTimer> =
        timers.map { timer ->
            if (timer.id == TIMER_HERBAL_TEA && !timer.isActive) {
                timer.copy(
                    id = BLACK_TEA_TIMER.id,
                    label = BLACK_TEA_TIMER.label,
                    durationMillis = AppSettings.load(context).durationFor(BLACK_TEA_TIMER)
                )
            } else {
                timer
            }
        }.sortedBy { displayOrder(it.id) }

    private fun save(context: Context, newTimers: List<TeaTimer>) {
        val timers = normalized(context, newTimers)
        _timers.value = timers
        prefs(context).edit {
            clear()
            putInt(KEY_BOOT_COUNT, bootCount(context))
            timers.forEach {
                putString("status_${it.id}", it.status.name)
                putLong("end_${it.id}", it.endElapsed)
                putLong("duration_${it.id}", it.durationMillis)
            }
        }
    }
}
