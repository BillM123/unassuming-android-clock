package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.dualDisplayMs
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.DefaultAddStepMs
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState

/**
 * Everything the stopwatch notification needs to render, and nothing else.
 *
 * This exists as a separate type from [StopwatchState] for two reasons:
 *
 *  - **It is the whole decision, in a file with no Android imports.** When the notification appears,
 *    when it disappears, and which of the two shapes it takes are rules that can be asserted by plain
 *    JUnit rather than by holding a phone.
 *  - **It is what stops the notification re-posting.** The service maps state to this and applies
 *    `distinctUntilChanged`, so anything the state carries but the notification does not draw — laps,
 *    above all — collapses away instead of causing a re-post. A lap every few seconds would otherwise
 *    rebuild the notification for no visible change.
 *
 * A sealed type rather than one class with nullable fields: [Running] must be rendered with the
 * system chronometer and [Paused] cannot be, and making that a compile-time distinction means the
 * renderer cannot pick the wrong one.
 */
sealed interface NotificationModel {

    /**
     * A running stopwatch, rendered by the *system* chronometer.
     *
     * [originWallMs] is the wall-clock instant the stopwatch would have started at had it never been
     * paused — `now - elapsed`. Handed to `setWhen`, with `setUsesChronometer(true)`, it makes the
     * system render and update the digits itself, in its own process. That is why a running stopwatch
     * costs no wakeups and no battery: exactly the same "store an origin, derive the display" trick as
     * [StopwatchState] itself, applied to a surface we do not draw.
     *
     * Note there is no elapsed value here. There is deliberately nothing for us to keep up to date.
     *
     * This is the one sanctioned place where the two clocks meet (PLAN §1.1). The measurement is and
     * stays monotonic; it is converted to a wall-clock origin only at the moment of posting, because
     * `setWhen` takes wall-clock and there is no alternative API. The cost is that if the clock is
     * changed or corrected mid-run, the *notification* drifts while the app's own value stays exactly
     * right. Re-posting on `ACTION_TIME_CHANGED` would fix it if it ever proves annoying.
     */
    data class Running(val originWallMs: Long) : NotificationModel

    /**
     * A paused stopwatch with something on the clock.
     *
     * Static text: there is nothing counting, so there is nothing for a chronometer to count. This is
     * why the notification has two shapes rather than one.
     */
    data class Paused(val elapsedMs: Long) : NotificationModel

    /**
     * A running stopwatch the user has asked not to be shown the time for (stage 7, PLAN §11).
     *
     * **It carries no value at all**, which is the point rather than an omission. There is nothing to
     * keep up to date and nothing that could leak: the chronometer is off, the text is a fixed
     * `??:??`, and `distinctUntilChanged` collapses the entire run into one post. Hiding the time
     * makes the notification *cheaper* than showing it.
     *
     * Only ever running. Pause reveals the time (§11.1), so a paused stopwatch is [Paused] whether or
     * not its clock is obscured — pressing pause is what "I want to know now" looks like.
     */
    data object RunningObscured : NotificationModel

    /**
     * A dual stopwatch (PLAN §12.4). One member holds the baton and the other is resting.
     *
     * The chronometer trick applies whenever this shape is drawn at all: [originWallMs] belongs to
     * whichever member is running, and one always is.
     *
     * ~~A pair has no both-paused state (§12.1), so unlike the single stopwatch this shape has no
     * paused counterpart.~~ **It does as of §13c.2** — the pair can be stopped for now, and the shade
     * falls back to [Paused] exactly as the single stopwatch's does. What is still true, and is the
     * part worth defending, is that *a handover* never passes through that fallback. It did for the
     * first five days this type existed: the shade showed the one-number layout for 35-50ms on every
     * swap, until [StopwatchEngine.batch][non.finite.time.vortex.core.engine.StopwatchEngine.batch]
     * made the handover one published change (PLAN §12.13). Unwrap that and the flicker returns,
     * indistinguishable from a pause nobody asked for.
     *
     * [restingMs] is the other member's value, and it is safe to draw as static text precisely
     * because that member is not counting. The notification is re-posted once per handover, not once
     * per second — the same bargain as the single stopwatch, since the only moving number is the one
     * the system is drawing for us.
     *
     * **Both values are read under the pair's display mode** (§12.2), so in reset mode the origin is
     * the current stretch rather than the running total and [restingMs] is the stretch the other
     * member just finished. Posting the accumulated reading while the screen showed the stretch was
     * the shade reporting a mode the user had switched off — the same two numbers everywhere is the
     * rule, and this shape is one of the two places that can break it.
     *
     * The fourth shape. §12.4 notes the pressure this puts on the sealed hierarchy: obscured × pair
     * would make a fifth, at which point being obscured is better expressed as a field than as a
     * shape. Not yet — the pair has nowhere to store a per-member symbol-clock flag (§12.6), so the
     * combination cannot arise.
     */
    data class PairRunning(
        val originWallMs: Long,
        val restingMs: Long,
        /**
         * Which reading the two numbers are, carried so the text can *say* which it is.
         *
         * A number without its unit is the fault §12.14 fixed, one level up: "other at 40:12" and
         * "other rested 40:12" are different claims, and drawing the first while the mode means the
         * second is the same misreport as posting the wrong number outright. Here it changes only the
         * wording — the values are already correct for the mode by the time they reach this — which is
         * why it is a field on the shape rather than a fifth shape (§12.4).
         */
        val display: DualDisplay,
    ) : NotificationModel

    /**
     * [s8b] The screen tracker, tracking (PLAN §16). Its own shape rather than a [PairRunning], for
     * the reason the tracker is its own kind: what it says ("Screen on") and what its button does
     * (stop tracking, which is a reset) both differ, and a shape is what makes the builder decide.
     *
     * There is no paused counterpart: the tracker is either tracking or off, and off posts nothing.
     */
    data class ScreenRunning(
        /** Which side holds the baton: true for "screen on" (in use), false for "screen off". */
        val screenOn: Boolean,
        val originWallMs: Long,
        /** The other side's reading, or null while it has nothing to report yet — same rule as the page. */
        val restingMs: Long?,
        val display: DualDisplay,
        /**
         * [s8d] Stage 7 on the side holding the baton (PLAN §16b.2). A field rather than a fifth shape:
         * §12.4 said obscured belongs in a field once the shapes multiply, and the tracker's resting
         * line is drawn the same either way — hidden or not, only the running number changes.
         */
        val obscured: Boolean = false,
        /** [s8j] Posted on the channel allowed to pop up (PLAN §16b.4). Which post actually does is [alert]. */
        val popUp: Boolean = false,
        /**
         * [s8j] This model opens a screen-on stretch, and so is the one the pop-up is for. A field
         * rather than worked out where it is posted, because "opens" needs the model before it, which
         * only the controller's flow has. One model, not one post: the service re-posts unchanged
         * models whenever *another* kind changes, and alerts for a given one only once.
         */
        val alert: Boolean = false,
    ) : NotificationModel

    /**
     * A running countdown, drawn by the system counting down to [endsAtWallMs]: [Running]'s trick in
     * the other direction, the same one meeting of the two clocks. Hidden, [endsAtWallMs] is zeroed:
     * when it finishes is what is left in other words, so the model holds nothing to leak.
     */
    data class CountdownRunning(
        val endsAtWallMs: Long,
        val obscured: Boolean = false,
        /** What its add-time button adds, which is also what the button says. */
        val addStepMs: Long = DefaultAddStepMs,
    ) : NotificationModel

    /** A paused countdown with time left. Static, as [Paused] is. */
    data class CountdownPaused(val remainingMs: Long, val addStepMs: Long = DefaultAddStepMs) : NotificationModel
}

/**
 * What a countdown's ongoing notification should say, or null for none.
 *
 *  - **running with time left** → [NotificationModel.CountdownRunning]
 *  - **paused with time left** → [NotificationModel.CountdownPaused]
 *  - **at zero or past it** → nothing: the alarm takes over. The system's countdown would otherwise
 *    carry on below zero, and nothing in the engine changes at zero to say so, which is why the alarm
 *    firing nudges the controller.
 *  - **idle, or hidden** → nothing
 */
fun countdownNotificationModel(
    state: StopwatchState,
    plan: CountdownPlan,
    nowElapsedRt: Long,
    nowWallMs: Long,
    hidden: Boolean = false,
    /** Stage 7 while running. Pausing reveals, as on the stopwatch. */
    obscured: Boolean = false,
): NotificationModel? {
    if (hidden) return null
    val addStepMs = plan.addStepMs
    val elapsed = state.elapsedMsAt(nowElapsedRt)
    val remaining = plan.remainingMs(elapsed)
    return when {
        plan.isFinished(elapsed) -> null
        state.isRunning && obscured ->
            NotificationModel.CountdownRunning(endsAtWallMs = 0L, obscured = true, addStepMs = addStepMs)
        state.isRunning -> NotificationModel.CountdownRunning(endsAtWallMs = nowWallMs + remaining, addStepMs = addStepMs)
        state.accumulatedMs > 0L -> NotificationModel.CountdownPaused(remainingMs = remaining, addStepMs = addStepMs)
        else -> null
    }
}

/**
 * [s8b] What the screen tracker's notification should say, or null when it is not tracking.
 *
 * **Not suppressed by the notification setting or by a swipe**, unlike the other two. This is the
 * notification holding the foreground service up, and the service is what keeps the screen events
 * arriving — hiding it would quietly stop the tracking it reports on. Android's own per-channel
 * controls are where the user turns it down.
 */
fun screenNotificationModel(
    first: StopwatchState,
    second: StopwatchState,
    nowElapsedRt: Long,
    nowWallMs: Long,
    display: DualDisplay,
    obscured: Boolean = false, // [s8d]
    popUp: Boolean = false, // [s8j]
): NotificationModel? {
    val active = when {
        first.isRunning -> first
        second.isRunning -> second
        else -> return null
    }
    val resting = if (active === first) second else first
    return NotificationModel.ScreenRunning(
        screenOn = active === first,
        // [s8d] Zeroed under a hidden clock, so the model does not change as time passes either way
        // and nothing downstream holds the number it must not draw.
        originWallMs = if (obscured) 0L else nowWallMs - active.dualDisplayMs(display, nowElapsedRt),
        restingMs = resting.dualDisplayMs(display, nowElapsedRt)
            .takeIf { resting.accumulatedMs > 0L },
        display = display,
        obscured = obscured,
        popUp = popUp,
    )
}

/**
 * [s8j] [current], marked as the one to pop up for if it opens a screen-on stretch (PLAN §16b.4).
 *
 * Opens means the side before it was "off": a handover into use, which is an unlock (or a lit screen,
 * with that setting). **Nothing before it is not an opening** — tracking just switched on, or the
 * process just came back — because then the stretch that "ended" is not one the user lived through
 * as phone-down, and a pop-up announcing it would be noise. Anything other than the tracker's model
 * passes through untouched.
 */
fun markScreenPopUp(previous: NotificationModel?, current: NotificationModel?): NotificationModel? {
    val now = current as? NotificationModel.ScreenRunning ?: return current
    val before = previous as? NotificationModel.ScreenRunning
    return now.copy(alert = now.popUp && now.screenOn && before != null && !before.screenOn)
}

/**
 * Whether the stopwatch behind this notification is running.
 *
 * Exists so that callers ask *that* rather than testing for [NotificationModel.Running] and getting
 * the obscured case wrong by omission — the toggle button's icon and label both depend on it, and
 * both would be silently backwards for a hidden stopwatch.
 */
val NotificationModel.isRunning: Boolean
    get() = this is NotificationModel.Running ||
        this is NotificationModel.RunningObscured ||
        this is NotificationModel.PairRunning ||
        this is NotificationModel.ScreenRunning || // [s8b]
        this is NotificationModel.CountdownRunning

/**
 * The notification this stopwatch should be showing, or `null` for "none".
 *
 * The rule, in full:
 *
 *  - **running** → shown, always, whatever the value
 *  - **paused with time on the clock** → shown, so the user has a resume button to come back to
 *  - **at zero** (fresh, or just reset) → nothing
 *  - **hidden by the user** → nothing, regardless of the above
 *
 * "Running, always" rather than the more obvious "running *and* non-zero" is load-bearing, and the
 * difference is not cosmetic. This function is evaluated when the *state changes*, not on a timer, and
 * a stopwatch is at exactly zero at the instant it starts. Requiring a non-zero value would return
 * `null` for that emission — and the next emission is whenever the user next presses something, so the
 * notification would never appear at all for a stopwatch left running. Zero-while-paused is still
 * nothing, which is what "gone at reset" actually needs.
 *
 * [hidden] is passed in rather than read from anywhere because dismissal is a transient wish rather
 * than a setting; the controller owns it. Keeping it in the signature keeps the *whole* rule in one
 * testable place instead of splitting half of it into the service.
 *
 * [obscured] is a different thing entirely and is named apart from [hidden] on purpose: one is "do not
 * show me this notification", the other is "show it, but not the number". Two hidden things one
 * argument apart would be a trap.
 */
fun StopwatchState.toNotificationModel(
    nowElapsedRt: Long,
    nowWallMs: Long,
    hidden: Boolean = false,
    obscured: Boolean = false,
): NotificationModel? {
    if (hidden) return null
    val elapsed = elapsedMsAt(nowElapsedRt)
    return when {
        isRunning && obscured -> NotificationModel.RunningObscured
        isRunning -> NotificationModel.Running(originWallMs = nowWallMs - elapsed)
        elapsed > 0L -> NotificationModel.Paused(elapsedMs = elapsed)
        else -> null
    }
}

/**
 * The notification a dual stopwatch should be showing, or `null` for "none" (PLAN §12.4).
 *
 * The rule is shorter than the single stopwatch's, because §12.1 removed a case rather than adding
 * one: between the first start and the reset exactly one member runs, so "running" is the ordinary
 * state and there is no paused-with-time to handle *during* a session.
 *
 *  - **one member running** → [NotificationModel.PairRunning], always, whatever the values
 *  - **neither running, but time on the clock** → [NotificationModel.Paused]. An ordinary state as of
 *    §13c.2's pause, where it used to be reachable only after a reboot interrupted a session (§12.3).
 *    Which number it carries depends on the mode — see the branch itself.
 *  - **both at zero** → nothing
 *  - **hidden by the user** → nothing
 *
 * Every number here is read under [display], so the shade and the screen quote the same two values
 * in both modes. They did not, before: the pair's notification was built straight from
 * [StopwatchState.elapsedMsAt] whatever the mode said, so switching a session into reset mode moved
 * the clock on screen and left the shade counting the running total beside it.
 *
 * No `obscured` parameter, unlike [toNotificationModel]. Stage 7's flag is per-instance (§11.3) and a
 * pair has two instances with nowhere yet to store two flags (§12.6), so the combination cannot be
 * asked for. When it can, this grows the parameter rather than a new shape — see
 * [NotificationModel.PairRunning].
 */
fun pairNotificationModel(
    first: StopwatchState,
    second: StopwatchState,
    nowElapsedRt: Long,
    nowWallMs: Long,
    hidden: Boolean = false,
    /**
     * Which reading of each member to draw (PLAN §12.2).
     *
     * Passed in rather than defaulted away at the call sites that have it: the mode is the user's,
     * and a notification quoting the other mode's number is the bug this parameter exists to close.
     * Defaulted here only so the shape of the rule stays readable in tests that do not care.
     */
    display: DualDisplay = DualDisplay.ACCUMULATED,
    /**
     * Which member holds the baton, including while the pair is paused
     * ([DualStopwatch.heldBy][non.finite.time.vortex.core.engine.DualStopwatch.heldBy]).
     *
     * Only consulted when neither member is running — while one is, the states say which. Null is the
     * honest answer for a pair that has not run since its reset, and for a session a reboot
     * interrupted, where the holder genuinely is not known any more.
     */
    heldBy: StopwatchId? = null,
): NotificationModel? {
    if (hidden) return null

    val active = when {
        first.isRunning -> first
        second.isRunning -> second
        else -> null
    }

    if (active != null) {
        val resting = if (active === first) second else first
        return NotificationModel.PairRunning(
            originWallMs = nowWallMs - active.dualDisplayMs(display, nowElapsedRt),
            restingMs = resting.dualDisplayMs(display, nowElapsedRt),
            display = display,
        )
    }

    // Neither member is running. **This used to be reachable only through a reboot** — and the
    // comment that stood here said so, and warned that the sum below would be meaningless in
    // CURRENT_SEGMENT mode if anything ever made the branch ordinary. §13c.2's pause did exactly
    // that, and the warning was right: after a pause both members can carry a `heldMs`, so
    // summing them adds a stretch that has just finished to one that finished several handovers ago.
    //
    // The fix is to answer the question each mode is actually asking, which needs [heldBy] because
    // the states alone cannot say who was running:
    //
    //  - **ACCUMULATED** wants the pair's total, and the sum is exactly that. Both members' running
    //    totals, added, under a mode where every member's number is a total.
    //  - **CURRENT_SEGMENT** wants the stretch the user just stopped, which belongs to one member and
    //    is not a sum of anything.
    //
    // The batch (PLAN §12.13) is still what keeps a *handover* from flickering through here, and
    // that claim is unchanged — what has changed is that arriving here is no longer evidence of a
    // bug.
    val holder = heldBy?.let { if (it == first.id) first else second }
    val paused = when {
        display == DualDisplay.CURRENT_SEGMENT && holder != null ->
            holder.dualDisplayMs(display, nowElapsedRt)

        else -> first.dualDisplayMs(display, nowElapsedRt) +
            second.dualDisplayMs(display, nowElapsedRt)
    }
    return if (paused > 0L) NotificationModel.Paused(elapsedMs = paused) else null
}
