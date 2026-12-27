package non.finite.time.vortex.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import non.finite.time.vortex.R
import non.finite.time.vortex.alarm.AlarmClockReceiver
import non.finite.time.vortex.alarm.AlarmRinging
import non.finite.time.vortex.ui.alarm.AlarmRingActivity
import java.util.Date

/**
 * The ringing alarm's notification. Its full-screen intent is the ring screen, which Android shows
 * over the lock screen, or with the phone in use as a heads-up instead — so the notification carries
 * Snooze and Stop as well. Silent: the service plays the sound.
 */
object AlarmRingNotification {

    /** One for every alarm: what rings together is one ring. */
    const val ID = 7

    fun build(context: Context, ring: AlarmRinging.Ring?): Notification {
        val screen = PendingIntent.getActivity(
            context,
            0,
            Intent(context, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, NotificationChannels.ALARM_RING)
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(ring?.name ?: context.getString(R.string.notification_alarm_title))
            // The system's 12- or 24-hour choice, which java.time's localized formats do not follow.
            .apply { ring?.let { setContentText(DateFormat.getTimeFormat(context).format(Date(it.atWallMs))) } }
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .addAction(R.drawable.ic_action_resume, context.getString(R.string.action_snooze), action(context, AlarmClockReceiver.ACTION_SNOOZE))
            .addAction(R.drawable.ic_action_reset, context.getString(R.string.action_stop), action(context, AlarmClockReceiver.ACTION_STOP))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun action(context: Context, action: String) = PendingIntent.getBroadcast(
        context,
        action.hashCode(),
        Intent(context, AlarmClockReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
