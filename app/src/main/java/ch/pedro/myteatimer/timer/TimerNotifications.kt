package ch.pedro.myteatimer.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ch.pedro.myteatimer.MainActivity
import ch.pedro.myteatimer.R
import java.util.Date

object TimerNotifications {
    private const val CHANNEL_RUNNING = "timer_running"
    // Neue Kanal-ID, weil sich die Vibration eines bestehenden Kanals nachträglich nicht ändern lässt.
    private const val CHANNEL_DONE = "timer_done_v2"
    private const val CHANNEL_DONE_OLD = "timer_done"

    /** So lange bleibt die "Die Zeit ist um."-Meldung sichtbar. */
    private const val DONE_VISIBLE_MILLIS = 60_000L

    /** Beim Abkühlen länger, damit genug Zeit für „Weiter mit Grüntee“ bleibt. */
    private const val COOL_DOWN_DONE_VISIBLE_MILLIS = 3 * 60_000L

    private fun doneVisibleMillis(timerId: Int): Long =
        if (timerId == TIMER_COOL_DOWN) COOL_DOWN_DONE_VISIBLE_MILLIS else DONE_VISIBLE_MILLIS

    /** Zeitpunkt (elapsedRealtime), an dem die Fertig-Meldung eines Timers erschienen ist. */
    private val doneShownAt = mutableMapOf<Int, Long>()

    fun createChannels(context: Context) {
        val running = NotificationChannel(
            CHANNEL_RUNNING, "Laufende Timer", NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Countdown der laufenden Timer"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val done = NotificationChannel(
            CHANNEL_DONE, "Timer abgelaufen", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Meldung, wenn ein Timer abgelaufen ist"
            // Ton und Vibration kommen vom ChimePlayer, damit sie gleich lang sind und sich stoppen lassen.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        NotificationManagerCompat.from(context).apply {
            deleteNotificationChannel(CHANNEL_DONE_OLD)
            createNotificationChannels(listOf(running, done))
        }
    }

    fun showRunning(context: Context, timer: TeaTimer) {
        val remaining = timer.endElapsed - SystemClock.elapsedRealtime()
        val endWallClock = System.currentTimeMillis() + remaining
        val endText = DateFormat.getTimeFormat(context).format(Date(endWallClock))

        // Grosser Countdown im Inhalt; "Fertig um ..." klein in der Kopfzeile.
        val content = RemoteViews(context.packageName, R.layout.notification_running).apply {
            setTextViewText(R.id.notification_title, timer.label)
            // Basis in elapsedRealtime-Zeit: läuft auch ohne App-Prozess weiter.
            setChronometer(R.id.notification_countdown, timer.endElapsed, null, true)
            setChronometerCountDown(R.id.notification_countdown, true)
        }

        val notification = baseBuilder(context, CHANNEL_RUNNING, timer)
            // Titel/Text bleiben als Rückfall (z. B. Uhr, Bedienungshilfen).
            .setContentTitle(timer.label)
            .setContentText("Fertig um $endText")
            .setSubText("Fertig um $endText")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(content)
            .setShowWhen(false)
            // Sortierzeit (unsichtbar): Weiter vorne in der Anzeigereihenfolge = jünger = weiter
            // oben. Muss in der Vergangenheit liegen, sonst ignoriert Android den Wert.
            .setWhen(System.currentTimeMillis() - displayOrder(timer.id))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                0, "Abbrechen",
                TimerReceiver.pendingIntent(context, TimerReceiver.ACTION_CANCEL, timer.id)
            )
            .addContinueWithGreenTeaAction(context, timer)
            .build()
        post(context, timer.id, notification)
    }

    /** Beim Abkühl-Timer zusätzlich den Button „Weiter mit Grüntee“ anbieten. */
    private fun NotificationCompat.Builder.addContinueWithGreenTeaAction(
        context: Context,
        timer: TeaTimer
    ): NotificationCompat.Builder = apply {
        if (timer.id != TIMER_COOL_DOWN) return@apply
        addAction(
            0, "Weiter mit Grüntee",
            TimerReceiver.pendingIntent(context, TimerReceiver.ACTION_CONTINUE_GREEN_TEA, timer.id)
        )
    }

    fun showRinging(context: Context, timer: TeaTimer) {
        post(context, timer.id, buildRinging(context, timer))
    }

    /** Klingel-Meldung; dient auch als Benachrichtigung des [ChimeService]. */
    fun buildRinging(context: Context, timer: TeaTimer): Notification {
        doneShownAt[timer.id] = SystemClock.elapsedRealtime()
        return baseBuilder(context, CHANNEL_DONE, timer)
            .setContentTitle("${timer.label} – fertig!")
            .setContentText("Die Zeit ist um.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(doneVisibleMillis(timer.id))
            // Als Dienst-Meldung sofort anzeigen (sonst verzögert Android sie bis zu 10 s).
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0, "Ton stoppen",
                TimerReceiver.pendingIntent(context, TimerReceiver.ACTION_STOP_SOUND, timer.id)
            )
            .addContinueWithGreenTeaAction(context, timer)
            .build()
    }

    fun showFinished(context: Context, timer: TeaTimer) {
        // Ersetzt die Ringing-Meldung; die 60 s zählen weiter ab ihrem ersten Erscheinen.
        val timeout = doneTimeoutMillis(timer) ?: return cancel(context, timer.id)
        val notification = baseBuilder(context, CHANNEL_DONE, timer)
            .setContentTitle("${timer.label} – fertig!")
            .setContentText("Die Zeit ist um.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setTimeoutAfter(timeout)
            .addContinueWithGreenTeaAction(context, timer)
            .build()
        post(context, timer.id, notification)
    }

    fun cancel(context: Context, timerId: Int) {
        doneShownAt.remove(timerId)
        NotificationManagerCompat.from(context).cancel(timerId)
    }

    /**
     * Verbleibende Anzeigedauer der Fertig-Meldung oder null, wenn sie schon vorbei ist
     * (60 s, beim Abkühlen 3 min).
     * Ist der Prozess inzwischen neu gestartet worden, gilt das Timer-Ende als Erscheinungszeitpunkt.
     */
    private fun doneTimeoutMillis(timer: TeaTimer): Long? {
        val shownAt = doneShownAt[timer.id] ?: timer.endElapsed
        val remaining = doneVisibleMillis(timer.id) - (SystemClock.elapsedRealtime() - shownAt)
        return remaining.takeIf { it > 0 }
    }

    private fun baseBuilder(context: Context, channel: String, timer: TeaTimer) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(smallIconFor(timer.id))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent(context, timer.id))

    /** Einfarbiges Symbol pro Timer (Statusleiste und Kopfzeile der Benachrichtigung). */
    private fun smallIconFor(timerId: Int): Int = when (timerId) {
        TIMER_COOL_DOWN -> R.drawable.ic_notif_cool_down
        TIMER_GREEN_TEA -> R.drawable.ic_notif_green_tea
        else -> R.drawable.ic_tea_timer
    }

    private fun openAppIntent(context: Context, timerId: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_FROM_NOTIFICATION, true)
            // Antippen auf dem Sperrbildschirm öffnet die App ohne Entsperren.
            .putExtra(MainActivity.EXTRA_SHOW_WHEN_LOCKED, true)
        return PendingIntent.getActivity(
            context, timerId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @SuppressLint("MissingPermission") // wird in canPost() geprüft
    private fun post(context: Context, id: Int, notification: Notification) {
        if (canPost(context)) {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
}
