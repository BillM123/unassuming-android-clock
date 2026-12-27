package non.finite.time.vortex.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import non.finite.time.vortex.R
import non.finite.time.vortex.alarm.AlarmClockReceiver
import non.finite.time.vortex.core.model.AlarmRing
import non.finite.time.vortex.data.Settings
import java.util.Date
import java.util.Locale

/**
 * The next alarm, from its `Alarm.noticeMs` before it rings (the scheduler keeps that): the status
 * bar's own alarm icon is what says one is set on stock Android, and MIUI shows that icon only for its
 * own clock. Silent, and swiped away it stays away until the next ring changes.
 *
 * Dismiss skips that ring — or drops the snooze, when the ring is one — which is also the only way to
 * call off a snoozed alarm before it rings again.
 */
object NextAlarmNotification {

    const val ID = 9

    fun show(context: Context, ring: AlarmRing?, settings: Settings) {
        val manager = NotificationManagerCompat.from(context)
        if (ring == null) {
            manager.cancel(ID)
            return
        }
        if (!manager.areNotificationsEnabled()) return
        val alarms = settings.alarms.filter { it.id in ring.ids }
        val snoozed = alarms.isNotEmpty() && alarms.all { it.snoozedUntilWallMs == ring.atWallMs }
        val time = DateFormat.getTimeFormat(context).format(Date(ring.atWallMs))
        val title = if (snoozed) {
            context.getString(R.string.notification_next_alarm_snoozed, time)
        } else {
            context.getString(R.string.notification_next_alarm_title, dayAndTime(context, ring.atWallMs))
        }
        // A group's members share one name (PLAN §22): said once.
        val names = ring.ids.mapNotNull { settings.names[it] }.distinct()
        val notification = NotificationCompat.Builder(context, NotificationChannels.NEXT_ALARM)
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(title)
            .apply { if (names.isNotEmpty()) setContentText(names.joinToString(", ")) }
            .setContentIntent(openAppIntent(context))
            .addAction(0, context.getString(R.string.action_dismiss), dismissIntent(context, ring.atWallMs))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        try {
            manager.notify(ID, notification)
        } catch (e: SecurityException) {
            Log.w("NextAlarm", "next-alarm notice refused", e)
        }
    }

    /** "Thu 07:30": the weekday, because the next ring can be days away. */
    private fun dayAndTime(context: Context, atWallMs: Long): String {
        val skeleton = if (DateFormat.is24HourFormat(context)) "EEEHm" else "EEEhma"
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
        return DateFormat.format(pattern, atWallMs).toString()
    }

    /** The ring's instant goes with it, so a Dismiss pressed after the ring moved on skips nothing. */
    private fun dismissIntent(context: Context, atWallMs: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        ID,
        Intent(context, AlarmClockReceiver::class.java)
            .setAction(AlarmClockReceiver.ACTION_SKIP)
            .putExtra(AlarmClockReceiver.EXTRA_AT_WALL_MS, atWallMs),
        // UPDATE_CURRENT: equality ignores extras, and the instant is one.
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
