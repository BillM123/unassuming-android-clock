package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchState

/**
 * The monotonic instant at which this stopwatch's next goal alert is due, or null when there is
 * nothing to arm.
 *
 * **The instant is `elapsedRealtime`, not wall clock.** PLAN §3 originally described stage 5 as
 * firing at a wall-clock moment; §13.3 corrects that. The target is
 *
 * ```
 * startedAtElapsedRt + (targetMs - accumulatedMs)
 * ```
 *
 * which never touches `currentTimeMillis`, and `AlarmManager` takes `ELAPSED_REALTIME_WAKEUP` just
 * as readily as `RTC_WAKEUP`. So goals need no carve-out in §1.1's rule that the two clocks stay
 * apart, and a user editing the date mid-run cannot move a goal.
 *
 * Null in three distinct situations, all of them ordinary rather than exceptional:
 *  - **paused** — a pause cancels the alarm and a resume re-arms it at a *recomputed* instant,
 *    because [StopwatchState.accumulatedMs] has moved in between (§13.4).
 *  - **no goals** — nothing was ever asked for.
 *  - **all goals reached** — the stopwatch runs on past its last target, by §13.1's design.
 *
 * Takes [nowElapsedRt] rather than reading a clock so it stays pure, and so the scheduler arms
 * against exactly the instant it computed. Measuring "next unreached" from the live elapsed value
 * rather than from `accumulatedMs` is what keeps the result strictly in the future: a goal crossed
 * earlier in the *current* segment is already reached, and arming for it would produce an instant in
 * the past, which `AlarmManager` fires immediately — re-alerting a goal the user has already been
 * told about.
 */
fun StopwatchState.nextGoalAlarmElapsedRt(goals: Goals, nowElapsedRt: Long): Long? {
    val startedAt = startedAtElapsedRt ?: return null
    val target = goals.nextUnreachedAt(elapsedMsAt(nowElapsedRt)) ?: return null
    return startedAt + (target - accumulatedMs)
}
