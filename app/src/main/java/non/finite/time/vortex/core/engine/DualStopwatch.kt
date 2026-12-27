package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource

/**
 * Two stopwatches of which exactly one runs — §9b's "alternating, counts up" kind. PLAN §12.
 *
 * A coordinator *over* [StopwatchEngine] rather than anything inside it. §1.2's engine already holds
 * N stopwatches keyed by id, and a pair is a relationship between two of them: policy, not mechanism.
 * Keeping it out here leaves the engine as the thing that knows how to count and this as the thing
 * that knows about batons — and, like the engine, it has no Android imports and takes its clock by
 * injection (§1.5), so all of it is assertable without a device.
 *
 * Three states: idle (nothing run since the reset), running (exactly one member), and **paused**
 * (neither, with time on the clock), since stopping for now is neither a handover nor the end of the
 * session (PLAN §13c.2). [resume] returns the baton to whoever held it — see [batonHolder] for why that
 * is the one thing here that has to be remembered rather than derived.
 */
class DualStopwatch(
    private val engine: StopwatchEngine,
    private val timeSource: TimeSource,
    val first: StopwatchId,
    val second: StopwatchId,
) {
    init {
        require(first != second) { "A pair needs two different stopwatches, got $first twice" }
    }

    /** Whichever member holds the baton; null before the first start and after a reset. */
    val active: StopwatchId?
        get() = when {
            engine.stateOf(first).isRunning -> first
            engine.stateOf(second).isRunning -> second
            else -> null
        }

    val isIdle: Boolean get() = active == null

    /**
     * Neither member is running, but the pair has time on it — so this is a *pause*, not a fresh
     * pair. Derived, because the two are told apart by the clock rather than by a flag: a reset
     * zeroes both members, so "nothing running and nothing accumulated" is the only way to be idle.
     */
    val isPaused: Boolean
        get() = active == null &&
            (engine.stateOf(first).accumulatedMs > 0L || engine.stateOf(second).accumulatedMs > 0L)

    /**
     * Who gets the baton back on [resume].
     *
     * **The one thing here that cannot be derived**, and it is worth saying why, because everything
     * else in this class is. A pause leaves both members paused with a `heldMs` each, and
     * nothing on either state says which one was set more recently — the engine keeps no ordering
     * between two stopwatches, and it should not have to.
     *
     * Held in memory rather than persisted, and recovered from the session log by [restoreHolder]
     * when the process comes back. That is the same arrangement §12.2 already uses for
     * `heldMs`: the log is where "what happened most recently" lives, and duplicating it into
     * a column would be storing a fact the log already holds.
     *
     * Volatile because the restore lands on a background coroutine while every other write here is
     * on the main thread.
     */
    @Volatile
    private var batonHolder: StopwatchId? = null

    /**
     * The member every surface should be drawing: the one running, or — while paused — the one that
     * last was. Null only before the first start and after a reset.
     *
     * Exists because a pause made "which member is this screen about" a question with no answer in
     * the engine's states. Falling back to [first] the way the idle case does would swap the clock
     * out from under the user the moment they pressed pause, and would have the shade quote a member
     * that was not the one they stopped.
     *
     * Not observable, deliberately: it only ever changes alongside an engine mutation, which every
     * surface is already recomposing on. The one exception is [restoreHolder] at process start, which
     * lands before there is anything on screen to be stale.
     */
    val heldBy: StopwatchId?
        get() = active ?: batonHolder.takeIf { isPaused }

    fun other(member: StopwatchId): StopwatchId = if (member == first) second else first

    /**
     * Hands the baton to [member], pausing whichever member held it.
     *
     * The primitive both other calls are built from, and the one stage 8 will drive directly: a
     * screen event knows *which* member should be running rather than that something should change,
     * and saying so is idempotent in a way that [swap] is not. A missed broadcast then costs the
     * segment boundary it carried, not the alignment of every segment after it.
     *
     * The pause happens before the start so there is never an instant with both members running —
     * anything watching [StopwatchEngine.states] would otherwise see a pair in a state §12.1 says
     * cannot exist. **The ordering alone was not enough**, which is what [StopwatchEngine.batch] is
     * here for: between the pause and the start neither member ran, which §12.1 forbids just as
     * firmly, and observers saw that one too. Ordering fixes what the instants contain; the batch is
     * what stops there being an instant between them at all.
     */
    fun start(member: StopwatchId = first, source: SessionSource = SessionSource.MANUAL) {
        require(member == first || member == second) { "$member is not part of this pair" }
        // **Resuming or taking over?** The difference decides whether this member's held time carries
        // across or starts again (§13c.4), and it has to be read *before* `batonHolder` is written
        // below, which is the line that destroys the evidence.
        val resuming = active == null && batonHolder == member

        // Before the early return, not after: if this member already holds the baton then it is
        // already the answer, and skipping the assignment would only matter the first time a caller
        // asked for the member that was already running.
        batonHolder = member
        if (active == member) return

        // Carry the running member's session tag over to the incoming one, or mint a session when
        // there is nothing to carry (PLAN §12.3). Stamping *both* members on every handover rather
        // than only the one starting is what makes a desynchronised pair heal: a reset that reached
        // one member from the notification leaves the other's tag as the truth, and the next handover
        // puts them back in agreement, instead of quietly filing the two halves of one session apart.
        val previous = active
        // Falling back to the *resting* members' tags is what makes a pause a break rather than an
        // ending (§13c.2). Reading it only off `active` was right while every start followed a
        // handover: with a pause there is no active member to read, so resuming minted a fresh
        // session and filed the two halves of one sitting apart. A reset clears both tags, so a
        // genuinely new session still gets a genuinely new id.
        val session = previous?.let { engine.stateOf(it).pairSessionId }
            ?: engine.stateOf(first).pairSessionId
            ?: engine.stateOf(second).pairSessionId
            ?: newPairSessionId()

        engine.batch {
            previous?.let(engine::pause)
            // A genuine baton take starts the holding over; a resume continues one. Inside the batch
            // so a handover still publishes as a single change (§12.16).
            if (!resuming) engine.clearHeld(member)
            engine.setPairSessionId(first, session)
            engine.setPairSessionId(second, session)
            engine.start(member, source)
        }
    }

    /**
     * A session is identified by the wall-clock instant it began.
     *
     * Not a counter, because a counter needs somewhere durable to live and this needs none: the value
     * is meaningful on its own ("the session that started at 09:14"), it survives process death in
     * the persisted state like any other field, and two pair sessions cannot begin in the same
     * millisecond. A backwards clock correction could in principle repeat one, which would show up as
     * two sessions sharing a group in statistics — visible, harmless, and not worth a counter.
     */
    private fun newPairSessionId(): Long = timeSource.wallClockMs()

    /**
     * Passes the baton to the member that is not running.
     *
     * From idle this starts [first] — which member goes first is a default (§12.1), arbitrary and
     * invisible: nothing downstream distinguishes the pair's members until something names them.
     */
    fun swap(source: SessionSource = SessionSource.MANUAL) {
        // From a *pause*, the other member is the one that was not holding the baton — not `first`.
        // Resuming and swapping are different requests, and a swap out of a pause should hand over
        // rather than quietly restart whoever happened to be running before the break.
        start(active?.let(::other) ?: batonHolder?.let(::other) ?: first, source)
    }

    /**
     * Sets the baton down. Neither member runs; the pair keeps its time and its session (§13c.2).
     *
     * **Not a handover and not a reset**, which is the whole point of it existing: no baton changes
     * hands, no run ends, and `pairSessionId` is untouched, so the segments either side of a pause
     * are still filed under the one session. The log gets a closed segment and nothing else — the
     * same record a handover's first half leaves, because it is the same event.
     *
     * One engine call, so no [StopwatchEngine.batch]: there is no intermediate state to hide. That is
     * the difference from [start] and [reset], which each mutate twice or more and would otherwise
     * publish a pair in a shape its own rules forbid (§12.16).
     */
    fun pause() {
        val holder = active ?: return
        engine.pause(holder)
    }

    /**
     * Hands the baton back to whoever had it when [pause] was called.
     *
     * From idle this starts [first], matching [swap]'s default — there is nothing to return to, so
     * the arbitrary choice is the same arbitrary choice.
     *
     * A no-op while something is already running, rather than a restart: the button that calls this
     * shows *pause* in that state, so arriving here means two events raced and the second one has
     * nothing to do.
     */
    fun resume(source: SessionSource = SessionSource.MANUAL) {
        if (active != null) return
        start(batonHolder ?: first, source)
    }

    /**
     * Seeds [batonHolder] from the session log after a process death.
     *
     * Called once, on restore, with the member that most recently *started* a segment — which is the
     * one that was holding the baton, since a pair runs one member at a time. Null leaves the default
     * in place.
     */
    fun restoreHolder(member: StopwatchId?) {
        if (member == first || member == second) batonHolder = member
    }

    /**
     * Ends the session and zeroes both members. The only way out of the alternation (§12.1).
     *
     * This is the user declaring the thing over, so it is the one moment the log should treat as a
     * boundary — [StopwatchEngine.reset] pauses first, closing the running segment honestly, then
     * bumps the run id (§1.3). Note that a handover does *not* do this: zeroing a display and
     * declaring a run over are different things, and only this is the second one.
     *
     * The pair session ends here too — [StopwatchEngine.reset] clears the tag, so the next start
     * mints a fresh one rather than continuing a session the user has declared finished.
     *
     * Batched for the same reason [start] is, and it is the same fault rather than a similar one:
     * between the two resets the first member is at zero while the second still holds its time, so
     * the pair briefly reads as paused-with-time and the shade posts a notification on its way to
     * having none. [StopwatchEngine.reset] is a batch itself, so this one is wrapped round two.
     */
    fun reset() {
        // The run is over, so there is no baton to return: the next start is a fresh session and
        // takes `first` by the same arbitrary default a never-started pair does.
        batonHolder = null
        engine.batch {
            engine.reset(first)
            engine.reset(second)
        }
    }

    /**
     * [s8g] [reset], for a pair whose run has **already ended on one member**: a reboot, or for the
     * screen tracker a process death (PLAN §16b.3), restores the member that was running fresh on the
     * next run id and leaves the resting one where it was. A plain [reset] would then end the next run
     * on the fresh member too, and the two would carry on one run apart — harmless to anything drawn,
     * but it breaks "one run is one tracking period" for every statistic read by run.
     *
     * So only a member still behind is reset. If neither is, this is a plain [reset].
     */
    fun resetInStep() {
        val firstRun = engine.stateOf(first).runId
        val secondRun = engine.stateOf(second).runId
        if (firstRun == secondRun) return reset()
        batonHolder = null
        engine.reset(if (firstRun < secondRun) first else second)
    }
}

/**
 * What a member of a pair shows. A *display* property, not engine behaviour (§12.2).
 *
 * The engine makes the same calls either way — the handover pauses the other member in both modes —
 * because by the time a member stops, its segment has already reached the session log, and a run's
 * total is the sum of its logged segments regardless of what the screen is reading. That is what
 * keeps this reversible: whether the current segment is the right number to show a user is a question
 * that wants real use to answer, and the answer can change without a migration.
 */
enum class DualDisplay {
    /** The running total. What a stopwatch normally shows. */
    ACCUMULATED,

    /**
     * Only the stretch since this member last took the baton — "you have been on your phone twelve
     * minutes *this time*", which is the number stage 8 exists to put in front of someone. The day's
     * total still exists; it is a question for the session log, not for the clock on screen.
     */
    CURRENT_SEGMENT,
}

/**
 * The value to show for one member, under [mode].
 *
 * [DualDisplay.CURRENT_SEGMENT] is the member's whole holding, since it last took the baton and across
 * any pause in it: [StopwatchState.heldMs] and what is in flight. A resting member reads the holding it
 * has just finished, and one that has not run since the reset reads zero.
 */
fun StopwatchState.dualDisplayMs(mode: DualDisplay, nowElapsedRt: Long): Long = when (mode) {
    DualDisplay.ACCUMULATED -> elapsedMsAt(nowElapsedRt)
    // **Since the baton was taken, not since this segment started** (PLAN §13c.4). The two were the
    // same thing until a pair could be paused; now a holding can contain several segments, and
    // reading only the running one sent the number back to zero on every resume — reporting a break
    // as though the member had just taken over.
    DualDisplay.CURRENT_SEGMENT ->
        (heldMs ?: 0L) +
            (startedAtElapsedRt?.let { (nowElapsedRt - it).coerceAtLeast(0L) } ?: 0L)
}
