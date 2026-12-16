package ch.pedro.myteatimer

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import ch.pedro.myteatimer.settings.AppSettings
import ch.pedro.myteatimer.settings.SettingsScreen
import ch.pedro.myteatimer.settings.ThemeMode
import ch.pedro.myteatimer.timer.TimerController
import ch.pedro.myteatimer.timer.TimerNotifications
import ch.pedro.myteatimer.ui.AppTopBar
import ch.pedro.myteatimer.ui.TimerScreen
import ch.pedro.myteatimer.ui.theme.MyTeaTimerTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) TimerController.refreshNotifications(this)
        }

    /** Einstellungen sichtbar? (In der Activity, damit sie nach dem Entsperren geöffnet werden können.) */
    private var showSettings by mutableStateOf(false)

    /** Ist das Handy gesperrt (App wird über dem Sperrbildschirm angezeigt)? */
    private var isLocked by mutableStateOf(false)

    private val keyguardManager by lazy { getSystemService(KeyguardManager::class.java) }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
                            onSoundSecondsChange = { AppSettings.setSoundSeconds(this, it) },
                            onVibrationSecondsChange = {
                                AppSettings.setVibrationSeconds(this, it)
                            },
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
