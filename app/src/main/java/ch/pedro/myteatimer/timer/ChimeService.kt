package ch.pedro.myteatimer.timer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat

/**
 * Kurzer Vordergrunddienst, der den Ton bei Timer-Ende abspielt.
 *
 * Nötig, weil Android den Ton von Apps im Hintergrund stummschaltet („AudioHardening“).
 * Mit einem Vordergrunddienst gilt die App als aktiv und der Ton ist auch zu hören, wenn
 * gerade eine andere App angezeigt wird. Die Klingel-Benachrichtigung dient als
 * Dienst-Benachrichtigung und bleibt nach dem Ton als normale Benachrichtigung stehen.
 */
class ChimeService : Service() {

    /** startId des zuletzt gestarteten Klingelns; nur dieses darf den Dienst beenden. */
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val id = intent?.getIntExtra(EXTRA_TIMER_ID, -1) ?: -1
        val timer = TimerController.ringingTimer(this, id)
        if (timer == null) {
            stopIfLatest(startId)
            return START_NOT_STICKY
        }

        val notification = TimerNotifications.buildRinging(this, timer)
        try {
            ServiceCompat.startForeground(
                this, timer.id, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } catch (_: Exception) {
            // Ohne Vordergrund trotzdem Meldung zeigen und (evtl. stumm) klingeln.
            TimerNotifications.showRinging(this, timer)
        }

        val appContext = applicationContext
        ChimePlayer.play(appContext, timer.id) {
            // Zuerst den Dienst lösen, damit die Meldung danach als normale Meldung bleibt.
            stopIfLatest(startId)
            TimerController.onChimeFinished(appContext, timer)
        }
        return START_NOT_STICKY
    }

    private fun stopIfLatest(startId: Int) {
        // Klingelt inzwischen ein weiterer Timer, läuft der Dienst für diesen weiter.
        if (startId != latestStartId) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    companion object {
        private const val EXTRA_TIMER_ID = "timer_id"

        fun intent(context: Context, timerId: Int): Intent =
            Intent(context, ChimeService::class.java).putExtra(EXTRA_TIMER_ID, timerId)
    }
}
