package non.finite.time.vortex.notification

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.countdown

/** A countdown ringing: whose, its counter, and how long it has been past zero. */
internal data class RingingCountdown(val timer: TimerId, val counter: StopwatchId, val pastZeroMs: Long)

/**
 * Every countdown ringing at [nowElapsedRt], the one that reached zero last first.
 *
 * **Worked out, never stored**: at or past zero, set to ring until stopped, and short of giving up.
 * So Stop, adding time, a swipe, a reset in the app and the give-up all end it by changing what this
 * reads, and there is no "ringing" to clear.
 */
internal fun ringingCountdowns(
    countdowns: List<Pair<TimerId, StopwatchId>>,
    states: Map<StopwatchId, StopwatchState>,
    settings: Settings,
    nowElapsedRt: Long,
): List<RingingCountdown> = countdowns.mapNotNull { (timer, counter) ->
    val state = states[counter] ?: return@mapNotNull null
    val plan = settings.countdown(timer)
    val elapsed = state.elapsedMsAt(nowElapsedRt)
    if (plan.isRinging(elapsed)) RingingCountdown(timer, counter, -plan.remainingMs(elapsed)) else null
}.sortedBy { it.pastZeroMs }
