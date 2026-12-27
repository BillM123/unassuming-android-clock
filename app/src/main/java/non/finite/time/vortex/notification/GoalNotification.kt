package non.finite.time.vortex.notification

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.stopwatch.OBSCURED_TIME
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse

/**
 * What the alert says about the goal it is announcing.
 *
 * Pure, and separate from the builder below, because this is where stage 7 meets stage 5 and that is
 * the part worth asserting without a phone.
 *
 * **The target is drawn, never the elapsed time.** At the instant of the alert the two are the same
 * number, so this looks like a distinction without a difference — it is not. The target is a number
 * the *user chose*; the elapsed time is the measurement stage 7 exists to withhold. Drawing the
 * target means the alert needs no special case for a late delivery either: an alarm that arrives two
 * minutes after the fact still announces the right goal rather than a time nobody was at.
 *
 * Under a hidden clock it becomes `??:??`, exactly as the shade and the tile do (CLAUDE.md: every
 * surface that draws a time has to honour it). Note what is deliberately *not* done: the alert is not
 * suppressed. Hiding the clock and setting a goal is not a contradiction, it is the most sensible
 * combination the two features have — "do not show me the time, tell me when I am done" — and someone
 * who has hidden the clock is relying on the goal *more*, not less.
 *
 * The residual leak, stated rather than discovered: with exactly one goal, an alert arriving at all
 * says the run is at that target. Accepted. A user with one goal asked to be told when they reached
 * it, and the alternative is a feature that silently does nothing.
 */
internal fun goalAlertTime(targetMs: Long, obscured: Boolean): String =
    if (obscured) OBSCURED_TIME else formatElapsedCoarse(targetMs)

/**
 * The alert posted when a goal is reached (PLAN §13.8).
 *
 * Nothing about it is ongoing: reaching a goal alerts and does nothing else (§13.1), so this is an
 * event that has happened rather than a state that persists. That is the whole difference from
 * [StopwatchNotification], and it is why the two share no code beyond the icon.
 */
object GoalNotification {

    /**
     * Distinct from the stopwatch's 1, the pair's 2 and the tracker's 3, and *constant across goals on purpose*: a
     * second goal reached in the same run replaces the first alert rather than stacking beside it.
     * Three notifications for a run with three targets is the shade telling the user about its own
     * bookkeeping. Becomes a function of [StopwatchId][non.finite.time.vortex.core.model.StopwatchId]
     * when stage 6 gives more than one stopwatch goals.
     */
    const val ID = 4

    fun build(context: Context, targetMs: Long, obscured: Boolean): Notification =
        NotificationCompat.Builder(context, NotificationChannels.GOAL)
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(context.getString(R.string.notification_goal_title))
            .setContentText(
                context.getString(
                    R.string.notification_goal_text,
                    goalAlertTime(targetMs, obscured),
                ),
            )
            .setContentIntent(openAppIntent(context))
            // Tapping it is an acknowledgement; there is nothing to come back to.
            .setAutoCancel(true)
            // REMINDER rather than ALARM: the user asked to be told, and is not being woken. ALARM
            // would also claim a right to pierce Do Not Disturb that a stopwatch goal has not earned.
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Deliberately *not* setOnlyAlertOnce: unlike the ongoing notification, which re-posts on
            // every state change and must stay quiet, each post here is a distinct goal being reached
            // and each one is worth hearing.
            .build()
}
