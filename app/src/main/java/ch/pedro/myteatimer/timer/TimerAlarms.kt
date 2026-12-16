package ch.pedro.myteatimer.timer

import android.app.AlarmManager
import android.content.Context
import android.os.Build

/** Setzt und löscht die Alarme, die bei Timer-Ende den [TimerReceiver] auslösen. */
object TimerAlarms {

    /** Exakter Alarm, auch im Energiesparmodus; ohne Erlaubnis ein ungenauer als Rückfall. */
    fun schedule(context: Context, timer: TeaTimer) {
        val am = alarmManager(context)
        val pi = alarmIntent(context, timer.id)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.endElapsed, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.endElapsed, pi)
        }
    }

    fun cancel(context: Context, timerId: Int) {
        alarmManager(context).cancel(alarmIntent(context, timerId))
    }

    private fun alarmIntent(context: Context, id: Int) =
        TimerReceiver.pendingIntent(context, TimerReceiver.ACTION_FINISHED, id)

    private fun alarmManager(context: Context) =
        context.getSystemService(AlarmManager::class.java)
}
