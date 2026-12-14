package mcc.phone

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import mcc.app.ReadyBy

/**
 * The phone's "Ready by…" reminder: a notification at the start time. One reminder at a time, kept in [PhonePrefs]
 * and scheduled again when the app starts (also after a reboot, through [BootReceiver]).
 *
 * An inexact window (setWindow) rather than an exact alarm: exact alarms need a special permission on Android 12+,
 * and a reminder to start cooking may well come a minute late.
 */
object ReadyByAlarm {
    private const val WINDOW = 60_000L
    private const val NOTIFICATION_ID = 20

    private fun intent(c: Context) = PendingIntent.getBroadcast(c, 0, Intent(c, ReadyByReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun set(c: Context, plan: ReadyBy.Plan) { PhoneApp.app.prefs.readyBy = plan; schedule(c) }

    fun cancel(c: Context) {
        PhoneApp.app.prefs.readyBy = null
        c.getSystemService(AlarmManager::class.java).cancel(intent(c))
    }

    /** Schedules the saved reminder, if it is still ahead; a past one is dropped. */
    fun schedule(c: Context) {
        val p = PhoneApp.app.prefs.readyBy ?: return
        val now = System.currentTimeMillis()
        if (p.readyAt <= now) { PhoneApp.app.prefs.readyBy = null; return }
        c.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC_WAKEUP, maxOf(p.startAt, now), WINDOW, intent(c))
    }

    fun notify(c: Context) {
        val p = PhoneApp.app.prefs.readyBy ?: return
        if (c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val text = mcc.app.i18n.L.s.readyByNow(p.title, clock(c, p.readyAt))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, Notifier.ALERTS)
            .setSmallIcon(R.drawable.ic_stat).setColor(0xFFE8761C.toInt())
            .setContentTitle(p.title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true).setContentIntent(open).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        c.getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION_ID, n)
    }

    /** A clock time as the phone shows them (its 24-hour setting, not only the language). */
    fun clock(c: Context, at: Long) = ReadyBy.clock(at, mcc.app.i18n.L.s.locale, android.text.format.DateFormat.is24HourFormat(c))
}

class ReadyByReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { ReadyByAlarm.notify(c) }
}
