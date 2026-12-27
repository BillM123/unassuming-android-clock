package non.finite.time.vortex

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import non.finite.time.vortex.alarm.GoalScheduler
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.notification.OngoingNotification

/**
 * One timer's pieces that live outside every screen: its ongoing notification and the alarm that wakes
 * the phone for it. Made when the timer appears in `Timers`, stopped when it leaves (stage 13 step 3c),
 * each running in a scope of its own so that stopping one timer's pieces leaves the others alone.
 */
class TimerSurfaces(
    val runtime: TimerRuntime,
    val notification: OngoingNotification?,
    val alarms: GoalScheduler?,
    private val scope: CoroutineScope,
) {
    fun stop() {
        scope.cancel()
        alarms?.stop()
    }
}
