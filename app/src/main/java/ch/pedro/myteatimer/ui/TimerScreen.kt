package ch.pedro.myteatimer.ui

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ch.pedro.myteatimer.R
import ch.pedro.myteatimer.timer.ALL_TIMERS
import ch.pedro.myteatimer.timer.TIMER_BLACK_TEA
import ch.pedro.myteatimer.timer.TIMER_COOL_DOWN
import ch.pedro.myteatimer.timer.TIMER_GREEN_TEA
import ch.pedro.myteatimer.timer.TIMER_HERBAL_TEA
import ch.pedro.myteatimer.timer.TeaTimer
import ch.pedro.myteatimer.timer.TimerStatus
import ch.pedro.myteatimer.ui.theme.MyTeaTimerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** Höhe der Aktions-Buttons, rund 15 % höher als der Material-Standard (40 dp). */
private val ActionButtonHeight = 46.dp

/** Hauptbildschirm: eine Karte pro Timer und die Buttons zum Neustarten. */
@Composable
fun TimerScreen(
    timers: List<TeaTimer>,
    onCancel: (Int) -> Unit,
    onStopSound: () -> Unit,
    onContinueWithGreenTea: () -> Unit,
    onRestart: () -> Unit,
    onRestartWithHerbalTea: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    // Nach einem Neustart der Timer (auch automatisch beim Zurückkehren in die App) nach oben scrollen.
    LaunchedEffect(timers.firstOrNull()?.endElapsed) { scrollState.scrollTo(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        timers.forEach { timer ->
            TimerCard(
                timer = timer,
                onCancel = { onCancel(timer.id) },
                onStopSound = onStopSound,
                iconRes = when (timer.id) {
                    TIMER_BLACK_TEA -> R.drawable.ic_black_tea
                    TIMER_COOL_DOWN -> R.drawable.ic_cool_down
                    TIMER_GREEN_TEA -> R.drawable.ic_green_tea
                    TIMER_HERBAL_TEA -> R.drawable.ic_herbal_tea
                    else -> null
                },
                extraButton = if (timer.id == TIMER_COOL_DOWN) {
                    {
                        OutlinedButton(
                            onClick = onContinueWithGreenTea,
                            modifier = Modifier.heightIn(min = ActionButtonHeight)
                        ) {
                            Text("Weiter mit Grüntee")
                        }
                    }
                } else {
                    null
                }
            )
        }
        OutlinedButton(
            onClick = {
                onRestart()
                scope.launch { scrollState.scrollTo(0) }
            },
            modifier = Modifier.heightIn(min = ActionButtonHeight)
        ) {
            Text("Timer neu starten")
        }
        OutlinedButton(
            onClick = {
                onRestartWithHerbalTea()
                scope.launch { scrollState.scrollTo(0) }
            },
            modifier = Modifier.heightIn(min = ActionButtonHeight)
        ) {
            Text("Timer neu starten mit Kräutertee")
        }
    }
}

@Composable
fun TimerCard(
    timer: TeaTimer,
    onCancel: () -> Unit,
    onStopSound: () -> Unit,
    modifier: Modifier = Modifier,
    /** Optionales Bild über dem Titel. */
    @DrawableRes iconRes: Int? = null,
    /** Zusätzlicher Button, der unabhängig vom Status immer angezeigt wird. */
    extraButton: (@Composable () -> Unit)? = null
) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(timer.status, timer.endElapsed) {
        while (timer.status == TimerStatus.RUNNING) {
            now = SystemClock.elapsedRealtime()
            delay(200.milliseconds)
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Icon fest am linken Rand, damit die Icons aller Kacheln bündig untereinander stehen.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (iconRes != null) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        // Einzug vom linken Rand, damit das Icon näher beim Text steht.
                        modifier = Modifier
                            .padding(start = 24.dp)
                            .size(64.dp)
                    )
                    Spacer(Modifier.width(24.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = timer.label, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    // Countdown gross, Statustexte kleiner, damit z. B. "Abgebrochen" nicht umbricht.
                    val [statusText, statusStyle] = when (timer.status) {
                        TimerStatus.RUNNING ->
                            formatTime((timer.endElapsed - now).coerceAtLeast(0L)) to
                                MaterialTheme.typography.displayMedium
                        TimerStatus.RINGING, TimerStatus.FINISHED ->
                            "Fertig!" to MaterialTheme.typography.headlineSmall
                        TimerStatus.CANCELLED ->
                            "Abgebrochen" to MaterialTheme.typography.headlineSmall
                    }
                    Text(text = statusText, style = statusStyle, maxLines = 1)
                }
            }
            when (timer.status) {
                TimerStatus.RUNNING -> {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onCancel) { Text("Abbrechen") }
                }
                TimerStatus.RINGING -> {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onStopSound) { Text("Ton stoppen") }
                }
                else -> Unit
            }
            if (extraButton != null) {
                Spacer(Modifier.height(8.dp))
                extraButton()
            }
        }
    }
}

private fun formatTime(millis: Long): String {
    // Aufrunden, damit z. B. bei 1,4 s noch "00:02" statt "00:01" angezeigt wird.
    val totalSeconds = (millis + 999L) / 1000L
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Preview(showBackground = true)
@Composable
fun TimerScreenPreview() {
    val now = SystemClock.elapsedRealtime()
    MyTeaTimerTheme {
        TimerScreen(
            // Je ein Timer laufend, abgebrochen und fertig, um alle Darstellungen zu sehen.
            timers = ALL_TIMERS.map { it.start(now) }.mapIndexed { index, timer ->
                when (index) {
                    1 -> timer.copy(status = TimerStatus.CANCELLED)
                    2 -> timer.copy(status = TimerStatus.FINISHED)
                    else -> timer
                }
            },
            onCancel = {},
            onStopSound = {},
            onContinueWithGreenTea = {},
            onRestart = {},
            onRestartWithHerbalTea = {}
        )
    }
}
