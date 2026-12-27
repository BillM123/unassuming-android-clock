package non.finite.time.vortex.notification

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import non.finite.time.vortex.R
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.ui.stopwatch.formatAddStep

/** A countdown reaching zero (stage 9). */
object CountdownNotification {

    /** Its own, so it neither replaces a goal's alert nor is replaced by one. */
    const val ID = 5

    /**
     * Ringing, it sounds on the alarm channel and repeats until stopped. Once, it is a goal's alert in
     * other words. Either way Stop, or swiping it away, resets the countdown: the run is already over,
     * so unlike swiping a running stopwatch's notification there is nothing to lose.
     */
    fun build(
        context: Context,
        id: StopwatchId,
        durationMs: Long,
        ringing: Boolean,
        addStepMs: Long,
        /** Its ringing given up: still there with its buttons, but posted without a sound of its own. */
        silent: Boolean = false,
        /**
         * Ringing, with the sound played by [CountdownRingService]: on a silent channel, once. Without,
         * the channel's own sound repeats, which is the way it rings where the service may not start.
         */
        played: Boolean = false,
    ): Notification {
        val stop = ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_COUNTDOWN_STOP, id)
        // Adding time while it rings is the snooze: that much from now, and the ringing stops.
        val add = ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_COUNTDOWN_ADD, id)
        return NotificationCompat.Builder(
            context,
            when {
                ringing && played -> NotificationChannels.COUNTDOWN_RING
                ringing -> NotificationChannels.COUNTDOWN_ALARM
                else -> NotificationChannels.GOAL
            },
        )
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(context.getString(R.string.notification_countdown_title))
            .setContentText(
                context.getString(R.string.notification_countdown_text, goalAlertTime(durationMs, obscured = false)),
            )
            .setContentIntent(openAppIntent(context))
            .addAction(R.drawable.ic_action_resume, formatAddStep(addStepMs), add)
            .addAction(R.drawable.ic_action_reset, context.getString(R.string.action_stop), stop)
            .setDeleteIntent(stop)
            .setAutoCancel(true)
            // ALARM, unlike a goal's REMINDER: a countdown is something the user set to be woken by.
            .setCategory(if (ringing) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(silent)
            .build()
            .apply { if (ringing && !played) flags = flags or Notification.FLAG_INSISTENT }
    }
}
