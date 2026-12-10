package ch.pedro.myteatimer.timer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Empfängt den Alarm bei Timer-Ende sowie die Buttons aus den Benachrichtigungen. */
class TimerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_TIMER_ID, -1)
        when (intent.action) {
            ACTION_FINISHED -> {
                // Prozess am Leben halten, bis der Ton (3 s) fertig ist.
                val pending = goAsync()
                TimerController.onTimerFinished(context, id) { pending.finish() }
            }
            ACTION_CANCEL -> TimerController.cancel(context, id)
            ACTION_STOP_SOUND -> TimerController.stopSound()
            ACTION_CONTINUE_GREEN_TEA -> {
                TimerController.continueWithGreenTea(context)
                // Auch eine evtl. noch sichtbare Fertig-Meldung des Abkühl-Timers entfernen.
                TimerNotifications.cancel(context, TIMER_COOL_DOWN)
            }
        }
    }

    companion object {
        const val ACTION_FINISHED = "ch.pedro.myteatimer.action.TIMER_FINISHED"
        const val ACTION_CANCEL = "ch.pedro.myteatimer.action.CANCEL_TIMER"
        const val ACTION_STOP_SOUND = "ch.pedro.myteatimer.action.STOP_SOUND"
        const val ACTION_CONTINUE_GREEN_TEA = "ch.pedro.myteatimer.action.CONTINUE_GREEN_TEA"
        private const val EXTRA_TIMER_ID = "timer_id"

        fun pendingIntent(context: Context, action: String, timerId: Int): PendingIntent {
            val intent = Intent(context, TimerReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_TIMER_ID, timerId)
            return PendingIntent.getBroadcast(
                context,
                timerId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
