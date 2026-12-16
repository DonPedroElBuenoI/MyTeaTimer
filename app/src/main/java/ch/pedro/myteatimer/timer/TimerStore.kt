package ch.pedro.myteatimer.timer

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.core.content.edit

/**
 * Speichert den Timer-Zustand in den SharedPreferences, damit er einen Neustart des
 * App-Prozesses übersteht (z. B. wenn Android die App im Hintergrund beendet).
 */
object TimerStore {
    private const val PREFS_NAME = "tea_timers"
    private const val KEY_BOOT_COUNT = "boot_count"

    /**
     * Gespeicherte Timer, so wie sie abgelegt wurden. Leer, wenn nichts gespeichert ist oder das
     * Handy seither neu gestartet wurde: elapsedRealtime beginnt dann bei 0, die Werte wären ungültig.
     */
    fun load(context: Context): List<TeaTimer> {
        val prefs = prefs(context)
        if (prefs.getInt(KEY_BOOT_COUNT, -1) != bootCount(context)) return emptyList()
        return ALL_TIMERS.mapNotNull { def ->
            val statusName = prefs.getString(statusKey(def.id), null) ?: return@mapNotNull null
            val status = runCatching { TimerStatus.valueOf(statusName) }.getOrNull()
                ?: return@mapNotNull null
            TeaTimer(
                def.id, def.label,
                prefs.getLong(durationKey(def.id), def.durationMillis),
                prefs.getLong(endKey(def.id), 0L),
                status
            )
        }
    }

    fun save(context: Context, timers: List<TeaTimer>) {
        prefs(context).edit {
            clear()
            putInt(KEY_BOOT_COUNT, bootCount(context))
            timers.forEach {
                putString(statusKey(it.id), it.status.name)
                putLong(endKey(it.id), it.endElapsed)
                putLong(durationKey(it.id), it.durationMillis)
            }
        }
    }

    private fun statusKey(id: Int) = "status_$id"
    private fun endKey(id: Int) = "end_$id"
    private fun durationKey(id: Int) = "duration_$id"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}
