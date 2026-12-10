package ch.pedro.myteatimer

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Image
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import ch.pedro.myteatimer.settings.AppSettings
import ch.pedro.myteatimer.settings.SettingsScreen
import ch.pedro.myteatimer.settings.ThemeMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ch.pedro.myteatimer.timer.ALL_TIMERS
import ch.pedro.myteatimer.timer.TIMER_BLACK_TEA
import ch.pedro.myteatimer.timer.TIMER_COOL_DOWN
import ch.pedro.myteatimer.timer.TIMER_GREEN_TEA
import ch.pedro.myteatimer.timer.TIMER_HERBAL_TEA
import ch.pedro.myteatimer.timer.TeaTimer
import ch.pedro.myteatimer.timer.TimerController
import ch.pedro.myteatimer.timer.TimerNotifications
import ch.pedro.myteatimer.timer.TimerStatus
import ch.pedro.myteatimer.ui.theme.MyTeaTimerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) TimerController.refreshNotifications(this)
        }

    /** Wird gesetzt, wenn die App über eine Benachrichtigung zurückgeholt wird. */
    private var openedFromNotification = false

    /** Einstellungen sichtbar? (In der Activity, damit sie nach dem Entsperren geöffnet werden können.) */
    private var showSettings by mutableStateOf(false)

    /** Ist das Handy gesperrt (App wird über dem Sperrbildschirm angezeigt)? */
    private var isLocked by mutableStateOf(false)

    private val keyguardManager by lazy { getSystemService(KeyguardManager::class.java) }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openedFromNotification = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)
        applyShowWhenLocked(intent)
    }

    /**
     * Nur beim Öffnen über die Schnelleinstellungs-Kachel oder eine Benachrichtigung darf die App
     * über dem Sperrbildschirm erscheinen. Sonst bleibt der Sperrbildschirm wie gewohnt davor.
     */
    private fun applyShowWhenLocked(intent: Intent) {
        setShowWhenLocked(intent.getBooleanExtra(EXTRA_SHOW_WHEN_LOCKED, false))
    }

    override fun onResume() {
        super.onResume()
        updateLockState()
    }

    override fun onStop() {
        super.onStop()
        // Nach dem Ausschalten des Bildschirms erscheint wieder der normale Sperrbildschirm.
        setShowWhenLocked(false)
    }

    private fun updateLockState() {
        isLocked = keyguardManager.isKeyguardLocked
        // Einstellungen nie ohne Entsperren zeigen.
        if (isLocked) showSettings = false
    }

    /** Öffnet die Einstellungen; bei gesperrtem Handy erst nach dem Entsperren. */
    private fun openSettings() {
        if (!keyguardManager.isKeyguardLocked) {
            showSettings = true
            return
        }
        keyguardManager.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    isLocked = false
                    showSettings = true
                }
            }
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SHOW_SETTINGS, showSettings)
    }

    /**
     * Die bereits laufende App kommt wieder in den Vordergrund: Läuft kein Timer, verhält sie sich
     * wie nach „Timer neu starten“. Ausnahme: Öffnen über eine Benachrichtigung, damit z. B. die
     * Fertig-Meldung des Timers sichtbar bleibt.
     */
    override fun onRestart() {
        super.onRestart()
        if (openedFromNotification) {
            openedFromNotification = false
        } else {
            TimerController.restartAllIfIdle(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyShowWhenLocked(intent)
        showSettings = savedInstanceState?.getBoolean(STATE_SHOW_SETTINGS) ?: false

        AppSettings.load(this)
        TimerNotifications.createChannels(this)
        TimerController.restoreAlarms(this)
        // Bei einem frischen App-Start (nicht nach Drehen und nicht über eine Benachrichtigung) starten.
        val fromNotification = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)
        if (savedInstanceState == null && !fromNotification) {
            TimerController.startAllIfIdle(this)
        }
        requestNotificationPermissionIfNeeded()

        setContent {
            val settings by AppSettings.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Statusleisten-Symbole passend zum gewählten Theme (hell/dunkel) einfärben.
            LaunchedEffect(darkTheme) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            MyTeaTimerTheme(darkTheme = darkTheme) {
                val timers by TimerController.timers.collectAsState()
                BackHandler(enabled = showSettings) { showSettings = false }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        AppTopBar(
                            showSettings = showSettings,
                            onOpenSettings = { openSettings() },
                            onBack = { showSettings = false }
                        )
                    }
                ) { innerPadding ->
                    if (showSettings) {
                        SettingsScreen(
                            settings = settings,
                            onThemeModeChange = { AppSettings.setThemeMode(this, it) },
                            onDurationChange = { def, millis ->
                                AppSettings.setDuration(this, def, millis)
                            },
                            onResetDurations = { AppSettings.resetDurations(this) },
                            // Platz für die Tastatur freihalten, damit das fokussierte Feld
                            // sichtbar bleibt (Navigationsleiste ist in innerPadding schon drin).
                            modifier = Modifier
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                                .imePadding()
                        )
                    } else {
                        TimerScreen(
                            timers = timers,
                            onCancel = { TimerController.cancel(this, it) },
                            onStopSound = { TimerController.stopSound() },
                            onContinueWithGreenTea = { TimerController.continueWithGreenTea(this) },
                            onRestart = { TimerController.restartAll(this) },
                            onRestartWithHerbalTea = {
                                TimerController.restartAll(this, withHerbalTea = true)
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val EXTRA_FROM_NOTIFICATION = "from_notification"
        /** App darf über dem Sperrbildschirm erscheinen (Kachel oder Benachrichtigung). */
        const val EXTRA_SHOW_WHEN_LOCKED = "show_when_locked"
        private const val STATE_SHOW_SETTINGS = "show_settings"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(showSettings: Boolean, onOpenSettings: () -> Unit, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(if (showSettings) "Einstellungen" else stringResource(R.string.app_name)) },
        navigationIcon = {
            if (showSettings) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Zurück")
                }
            }
        },
        actions = {
            if (!showSettings) {
                IconButton(onClick = onOpenSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = "Einstellungen")
                }
            }
        }
    )
}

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
                        OutlinedButton(onClick = onContinueWithGreenTea) {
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
            }
        ) {
            Text("Timer neu starten")
        }
        OutlinedButton(
            onClick = {
                onRestartWithHerbalTea()
                scope.launch { scrollState.scrollTo(0) }
            }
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
                    val (statusText, statusStyle) = when (timer.status) {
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
