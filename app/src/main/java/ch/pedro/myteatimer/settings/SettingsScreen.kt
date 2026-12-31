package ch.pedro.myteatimer.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ch.pedro.myteatimer.timer.ALL_TIMERS
import ch.pedro.myteatimer.timer.TimerDefinition
import ch.pedro.myteatimer.ui.theme.MyTeaTimerTheme

/** Admin-Bereich: Theme, Timer-Dauern und Signal. Änderungen werden sofort gespeichert. */
@Composable
fun SettingsScreen(
    settings: Settings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDurationChange: (TimerDefinition, Long) -> Unit,
    onResetDurations: () -> Unit,
    onSoundSecondsChange: (Int) -> Unit,
    onVibrationSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Wird beim Zurücksetzen erhöht, damit die Eingabefelder die Standardwerte neu übernehmen.
    var resetGeneration by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Theme", style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = settings.themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.themeMode == mode, onClick = null)
                            Text(mode.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Timer-Dauern", style = MaterialTheme.typography.titleMedium)
                ALL_TIMERS.forEach { def ->
                    DurationEditor(
                        def = def,
                        durationMillis = settings.durationFor(def),
                        resetGeneration = resetGeneration,
                        onDurationChange = { onDurationChange(def, it) }
                    )
                }
                OutlinedButton(
                    onClick = {
                        onResetDurations()
                        resetGeneration++
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Standardzeiten wiederherstellen")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Signal bei Timer-Ende", style = MaterialTheme.typography.titleMedium)
                SecondsEditor(
                    key = "sound",
                    label = "Ton",
                    seconds = settings.soundSeconds,
                    onSecondsChange = onSoundSecondsChange
                )
                SecondsEditor(
                    key = "vibration",
                    label = "Vibration",
                    seconds = settings.vibrationSeconds,
                    onSecondsChange = onVibrationSecondsChange
                )
            }
        }
    }
}

/** Eingabe einer Dauer in Sekunden (0 = aus, höchstens [MAX_ALERT_SECONDS]). */
@Composable
private fun SecondsEditor(
    key: String,
    label: String,
    seconds: Int,
    onSecondsChange: (Int) -> Unit
) {
    var text by rememberSaveable(key) { mutableStateOf(seconds.toString()) }
    val value = text.toIntOrNull()
    val error = when {
        value == null -> "Bitte eine Zahl eingeben"
        value > MAX_ALERT_SECONDS -> "Höchstens $MAX_ALERT_SECONDS Sekunden"
        else -> null
    }

    Column {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = text,
            onValueChange = { input ->
                val digits = input.filter(Char::isDigit).take(2)
                text = digits
                digits.toIntOrNull()
                    ?.takeIf { it <= MAX_ALERT_SECONDS }
                    ?.let(onSecondsChange)
            },
            label = { Text("Sek") },
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number, imeAction = ImeAction.Done
            ),
            modifier = Modifier.width(100.dp)
        )
        Text(
            text = error ?: if (value == 0) "Aus" else "0 = aus, höchstens $MAX_ALERT_SECONDS",
            color = if (error != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun DurationEditor(
    def: TimerDefinition,
    durationMillis: Long,
    resetGeneration: Int,
    onDurationChange: (Long) -> Unit
) {
    val totalSeconds = durationMillis / 1000
    var minutes by rememberSaveable(def.id, resetGeneration) {
        mutableStateOf((totalSeconds / 60).toString())
    }
    var seconds by rememberSaveable(def.id, resetGeneration) {
        mutableStateOf((totalSeconds % 60).toString())
    }

    // Leeres Feld zählt als 0 (die Felder enthalten nur Ziffern).
    fun valueOf(field: String): Int = field.toIntOrNull() ?: 0

    val min = valueOf(minutes)
    val sec = valueOf(seconds)
    val error = when {
        sec > 59 -> "Sekunden: 0–59"
        min == 0 && sec == 0 -> "Dauer muss grösser als 0 sein"
        else -> null
    }

    fun commit(newMinutes: String, newSeconds: String) {
        val m = valueOf(newMinutes)
        val s = valueOf(newSeconds)
        if (s > 59 || (m == 0 && s == 0)) return
        onDurationChange((m * 60L + s) * 1000L)
    }

    Column {
        Text(
            text = def.label,
            style = MaterialTheme.typography.bodyLarge
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { input ->
                    val digits = input.filter(Char::isDigit).take(3)
                    minutes = digits
                    commit(digits, seconds)
                },
                label = { Text("Min") },
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number, imeAction = ImeAction.Next
                ),
                modifier = Modifier.width(100.dp)
            )
            Text(":", modifier = Modifier.padding(horizontal = 8.dp))
            OutlinedTextField(
                value = seconds,
                onValueChange = { input ->
                    val digits = input.filter(Char::isDigit).take(2)
                    seconds = digits
                    commit(minutes, digits)
                },
                label = { Text("Sek") },
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number, imeAction = ImeAction.Done
                ),
                modifier = Modifier.width(100.dp)
            )
        }
        if (error != null) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    MyTeaTimerTheme {
        SettingsScreen(
            settings = Settings(durationOverrides = mapOf(ALL_TIMERS[0].id to 3 * 60_000L + 30_000L)),
            onThemeModeChange = {},
            onDurationChange = { _, _ -> },
            onResetDurations = {},
            onSoundSecondsChange = {},
            onVibrationSecondsChange = {}
        )
    }
}
