package ch.pedro.myteatimer.timer

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ch.pedro.myteatimer.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Schnelleinstellungs-Kachel „Tee-Timer“, auch auf dem Sperrbildschirm nutzbar.
 * Antippen startet die Timer neu (sofern keiner läuft) und öffnet die App über dem Sperrbildschirm.
 */
class TeaTimerTileService : TileService() {

    private var listeningJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        TimerController.restoreAlarms(this)
        listeningJob?.cancel()
        listeningJob = CoroutineScope(Dispatchers.Main).launch {
            TimerController.timers.collect { updateTile(it) }
        }
    }

    override fun onStopListening() {
        listeningJob?.cancel()
        listeningJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        TimerNotifications.createChannels(this)
        TimerController.restoreAlarms(this)
        TimerController.restartAllIfIdle(this)
        openApp()
    }

    private fun updateTile(timers: List<TeaTimer>) {
        val tile = qsTile ?: return
        val running = timers.any { it.isActive }
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (running) "Läuft" else "Starten"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_SHOW_WHEN_LOCKED, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this, REQUEST_OPEN_APP, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val REQUEST_OPEN_APP = 100
    }
}
