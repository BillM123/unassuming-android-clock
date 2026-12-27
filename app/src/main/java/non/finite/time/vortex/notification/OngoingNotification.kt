package non.finite.time.vortex.notification

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import non.finite.time.vortex.core.model.TimerId

/**
 * A timer's ongoing notification, as the service sees it, whatever the kind: what it says and when, and
 * the few things that happen to it from outside. One per timer (stage 13 step 3c).
 */
interface OngoingNotification {
    /** What it should be showing, or null for nothing. */
    val model: Flow<NotificationModel?>

    /** The same, now, for the service's five-second deadline. */
    fun currentModel(): NotificationModel?

    fun start(scope: CoroutineScope)

    /** Swiped away. The tracker's cannot be: its notification is what keeps it tracking. */
    fun onDismissed() {}

    /** Its timer passed an instant it was armed for, which changes nothing in the engine to say so. */
    fun onAlarmFired() {}

    /** The user is back in the app, which ends an earlier swipe away. */
    fun onAppOpened() {}
}

/**
 * Posts it again though nothing it shows has changed. "Should there be a notification" is a flow, and
 * "may the app show one" is not: a permission granted later, from the dialog or from system settings,
 * leaves an earlier post that went nowhere and nothing to trigger another.
 *
 * Here rather than on each controller, so every kind does it and does it the same way. Through the
 * service's normal start, which re-posts from [OngoingNotification.currentModel].
 */
fun OngoingNotification.refresh(context: Context) {
    if (currentModel() != null) startStopwatchService(context)
}

/**
 * Every notification a timer can post, by id, derived from the timer's id rather than stored. The
 * built-in timers keep the ids they had, so nothing already in the shade changes; any other timer
 * hashes into a range far above them, where two of a few dozen timers colliding is about one in a
 * million.
 */
object NotificationIds {
    fun ongoing(timer: TimerId): Int = when (timer) {
        TimerId.DEFAULT -> StopwatchNotification.ID
        TimerId.PAIR -> StopwatchNotification.PAIR_ID
        TimerId.SCREEN -> StopwatchNotification.SCREEN_ID
        TimerId.COUNTDOWN -> StopwatchNotification.COUNTDOWN_ID
        else -> derived("ongoing|${timer.value}")
    }

    fun goalAlert(timer: TimerId): Int =
        if (timer == TimerId.DEFAULT) GoalNotification.ID else derived("goal|${timer.value}")

    fun countdownAlarm(timer: TimerId): Int =
        if (timer == TimerId.COUNTDOWN) CountdownNotification.ID else derived("alarm|${timer.value}")

    // String.hashCode is fixed by the language, so an id is the same in every process and version.
    private fun derived(key: String): Int = 1_000 + (key.hashCode() and 0x3FFF_FFFF)
}
