package non.finite.time.vortex.alarm

import non.finite.time.vortex.core.engine.nextGoalAlarmElapsedRt
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * One goal alert, due at a monotonic instant.
 *
 * [atElapsedRt] is `elapsedRealtime`, never wall clock (PLAN §13.3) — so editing the date mid-run
 * cannot move a goal, and the two clocks stay apart as §1.1 requires.
 *
 * [targetMs] is carried alongside only so the alert can name the goal it is about. It is **not**
 * evidence that the goal was reached: `PendingIntent` equality ignores extras, so the value riding on
 * a reused intent is whatever the last update put there, and §13.4 rules the alarm out as a source of
 * truth regardless. The receiver re-derives `elapsed >= target` from the engine before it says
 * anything.
 */
data class ArmedGoal(
    val id: StopwatchId,
    val targetMs: Long,
    val atElapsedRt: Long,
)

/**
 * What should be armed for one stopwatch, as a flow. Null means nothing should be.
 *
 * A free function over flows rather than a method, for the same reason
 * [notificationModels][non.finite.time.vortex.notification.notificationModels] is one: everything
 * worth asserting about *when* an alarm is armed can then be tested on the JVM, leaving the class
 * below holding only the `AlarmManager` calls.
 *
 * Emits nothing until [restored] is true, which matters here for a reason the notification does not
 * have: an unrestored engine reports every stopwatch as sitting at zero, so a goal that a running
 * stopwatch passed twenty minutes ago would look unreached and be armed for a moment in the past —
 * which `AlarmManager` fires immediately, alerting a goal the user was told about long since.
 *
 * [nudges] is the answer to the one transition the engine cannot report: **reaching a goal changes
 * nothing about the state.** Elapsed time is derived rather than counted (§1.1), so at the instant a
 * target is passed there is no mutation, no emission, and nothing to re-arm the goal *after* it. The
 * alarm firing is that event, and the receiver reports it by bumping this counter. It is part of the
 * key [distinctUntilChanged] compares rather than of [ArmedGoal], so a nudge always re-arms even when
 * the answer is unchanged — which is what makes an exact-alarm permission granted mid-run take effect
 * (the instant did not move, only the app's ability to hit it).
 *
 * What is deliberately *not* nudged: the passage of time. A dropped alarm therefore costs the goals
 * after it as well as its own, until the next state change re-arms. That is §13.4's bargain stated in
 * full — the alert is best-effort, the fact never is — and the alternative is the tick that §1.1
 * exists to forbid.
 */
internal fun armedGoals(
    restored: Flow<Boolean>,
    states: Flow<Map<StopwatchId, StopwatchState>>,
    goals: Flow<Goals>,
    nudges: Flow<Int>,
    id: StopwatchId,
    timeSource: TimeSource,
): Flow<ArmedGoal?> =
    combine(restored, states, goals, nudges, ::Inputs)
        .filter { it.restored }
        .map { inputs ->
            inputs.nudge to inputs.states[id]?.armedGoal(inputs.goals, timeSource)
        }
        // Keeps a lap — which republishes the state without moving anything a goal depends on — from
        // rewriting an alarm that is already correct. A pause and a resume are *not* deduplicated by
        // this and must not be: `accumulatedMs` has moved in between, so the instant genuinely
        // changed (§13.4).
        .distinctUntilChanged()
        .map { (_, armed) -> armed }

private fun StopwatchState.armedGoal(goals: Goals, timeSource: TimeSource): ArmedGoal? {
    val now = timeSource.elapsedRealtimeMs()
    // Both questions are asked of the same elapsed value rather than of two reads of the clock, so
    // the target and the instant computed for it can never disagree about which goal is next.
    val target = goals.nextUnreachedAt(elapsedMsAt(now)) ?: return null
    val at = nextGoalAlarmElapsedRt(goals, now) ?: return null
    return ArmedGoal(id = id, targetMs = target, atElapsedRt = at)
}

private data class Inputs(
    val restored: Boolean,
    val states: Map<StopwatchId, StopwatchState>,
    val goals: Goals,
    val nudge: Int,
)
