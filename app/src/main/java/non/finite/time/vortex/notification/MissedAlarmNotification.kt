package non.finite.time.vortex.notification

import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import non.finite.time.vortex.R
import java.util.Date

/**
 * An alarm that rang to no one: the phone was off at its time, or it rang until it gave up. Quiet — it
 * is news to find, not a second alarm — and one at a time, the latest replacing the last.
 */
object MissedAlarmNotification {

    const val ID = 8

    /**
     * [names] the alarms' own, null for one not named. [againAtWallMs]: it snoozed itself, and rings
     * again then — said, so nobody wonders whether it will.
     */
    fun post(context: Context, names: List<String?>, atWallMs: Long, againAtWallMs: Long? = null) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val format = DateFormat.getTimeFormat(context)
        val time = format.format(Date(atWallMs))
        // A group's members share one name (PLAN §22): said once.
        val named = names.filterNotNull().distinct()
        val missed = if (named.isEmpty()) time else context.getString(R.string.notification_missed_alarm_named, time, named.joinToString(", "))
        val notification = NotificationCompat.Builder(context, NotificationChannels.MISSED_ALARM)
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(context.getString(R.string.notification_missed_alarm_title))
            .setContentText(
                againAtWallMs?.let { context.getString(R.string.notification_missed_alarm_again, missed, format.format(Date(it))) } ?: missed,
            )
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(atWallMs)
            .setShowWhen(true)
            .build()
        try {
            manager.notify(ID, notification)
        } catch (e: SecurityException) {
            Log.w("MissedAlarm", "missed-alarm notice refused", e)
        }
    }
}
