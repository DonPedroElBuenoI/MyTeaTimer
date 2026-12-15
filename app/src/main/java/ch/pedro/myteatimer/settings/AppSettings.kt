package ch.pedro.myteatimer.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ch.pedro.myteatimer.timer.ALL_TIMERS
import ch.pedro.myteatimer.timer.TimerDefinition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) {
    SYSTEM("Systemstandard"),
    LIGHT("Hell"),
    DARK("Dunkel"),
}

data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Übersteuerte Timer-Dauern pro Timer-ID. Fehlt ein Eintrag, gilt die Standarddauer. */
    val durationOverrides: Map<Int, Long> = emptyMap(),
    /** Dauer des Tons bei Timer-Ende in Sekunden (0 = kein Ton). */
    val soundSeconds: Int = DEFAULT_ALERT_SECONDS,
    /** Dauer der Vibration bei Timer-Ende in Sekunden (0 = keine Vibration). */
    val vibrationSeconds: Int = DEFAULT_ALERT_SECONDS,
) {
    fun durationFor(def: TimerDefinition): Long = durationOverrides[def.id] ?: def.durationMillis
}

const val DEFAULT_ALERT_SECONDS = 3
const val MAX_ALERT_SECONDS = 60

/**
 * Vom Benutzer im Admin-Bereich geänderte Einstellungen, dauerhaft in SharedPreferences gespeichert.
 * Geänderte Dauern gelten erst für neu gestartete Timer.
 */
object AppSettings {
    private const val PREFS_NAME = "settings"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_SOUND_SECONDS = "sound_seconds"
    private const val KEY_VIBRATION_SECONDS = "vibration_seconds"
    private fun durationKey(id: Int) = "duration_$id"

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private var loaded = false

    fun load(context: Context): Settings {
        if (!loaded) {
            loaded = true
            val prefs = prefs(context)
            val theme = prefs.getString(KEY_THEME, null)
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM
            val overrides = ALL_TIMERS.mapNotNull { def ->
                val key = durationKey(def.id)
                if (prefs.contains(key)) def.id to prefs.getLong(key, def.durationMillis) else null
            }.toMap()
            _settings.value = Settings(
                themeMode = theme,
                durationOverrides = overrides,
                soundSeconds = prefs.getInt(KEY_SOUND_SECONDS, DEFAULT_ALERT_SECONDS)
                    .coerceIn(0, MAX_ALERT_SECONDS),
                vibrationSeconds = prefs.getInt(KEY_VIBRATION_SECONDS, DEFAULT_ALERT_SECONDS)
                    .coerceIn(0, MAX_ALERT_SECONDS),
            )
        }
        return _settings.value
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        load(context)
        _settings.value = _settings.value.copy(themeMode = mode)
        prefs(context).edit { putString(KEY_THEME, mode.name) }
    }

    fun setDuration(context: Context, def: TimerDefinition, millis: Long) {
        load(context)
        val overrides = if (millis == def.durationMillis) {
            _settings.value.durationOverrides - def.id
        } else {
            _settings.value.durationOverrides + (def.id to millis)
        }
        _settings.value = _settings.value.copy(durationOverrides = overrides)
        prefs(context).edit {
            if (def.id in overrides) putLong(durationKey(def.id), millis) else remove(durationKey(def.id))
        }
    }

    fun setSoundSeconds(context: Context, seconds: Int) {
        load(context)
        val value = seconds.coerceIn(0, MAX_ALERT_SECONDS)
        _settings.value = _settings.value.copy(soundSeconds = value)
        prefs(context).edit { putInt(KEY_SOUND_SECONDS, value) }
    }

    fun setVibrationSeconds(context: Context, seconds: Int) {
        load(context)
        val value = seconds.coerceIn(0, MAX_ALERT_SECONDS)
        _settings.value = _settings.value.copy(vibrationSeconds = value)
        prefs(context).edit { putInt(KEY_VIBRATION_SECONDS, value) }
    }

    fun resetDurations(context: Context) {
        load(context)
        _settings.value = _settings.value.copy(durationOverrides = emptyMap())
        prefs(context).edit { ALL_TIMERS.forEach { remove(durationKey(it.id)) } }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
