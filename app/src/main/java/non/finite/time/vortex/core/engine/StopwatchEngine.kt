package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.Lap
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.time.TimeSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The whole timekeeping core. Knows nothing about Android, storage, notifications or UI, which is
 * what makes it testable in milliseconds.
 *
 * Holds a *map* of stopwatches rather than a single one — see [StopwatchId] for why.
 */
class StopwatchEngine(
    private val timeSource: TimeSource,
) {
    private val _states = MutableStateFlow<Map<StopwatchId, StopwatchState>>(emptyMap())
    val states: StateFlow<Map<StopwatchId, StopwatchState>> = _states.asStateFlow()

    /**
     * Fire-and-forget announcements for the persistence layer.
     *
     * `extraBufferCapacity` with the default `BufferOverflow.SUSPEND` lets [tryEmit] succeed without
     * a coroutine. A user cannot press buttons fast enough to fill 64 slots before the collector
     * drains them.
     */
    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    /**
     * Mutations made inside an open [batch], not yet published to [states]. Null when none is open.
     *
     * Not thread-safe, and deliberately not made so: every mutator here is called from the main
     * thread — the screen, the notification's receiver, the tile — and `_states.update`'s atomicity
     * was never protecting against a second writer, only against a lost update from a re-entrant one.
     * A background writer would be a new claim about this class and should be made explicitly rather
     * than implied by a lock nobody asked for.
     */
    private var pending: Map<StopwatchId, StopwatchState>? = null
    private var batchDepth = 0

    /**
     * Applies several mutations as **one** published change to [states] (PLAN §12.13).
     *
     * A general primitive rather than the pair-shaped `handover(from, to)` it was tempting to write:
     * batons are policy and belong to [DualStopwatch], while the engine is mechanism, and every
     * observer benefits rather than only the one that complained. What went wrong without it: a
     * handover is four mutations, and anything mapping [states] to a rendering saw the instant
     * between `pause` and `start` where *neither* member of a pair was running — a state §12.1 says
     * cannot exist. The shade drew it, for 35-50ms, as the single stopwatch's paused layout.
     *
     * [SessionEvent]s are **not** batched, and that is not an oversight: the log genuinely wants both
     * the `Stopped` and the `Started` of a handover, since they are two real gestures bounding two
     * real segments (§1.3). Only the *published state* is one change; the history stays two.
     *
     * Nests, because it has to: [reset] calls [pause] internally, so a caller wrapping a reset would
     * otherwise flush halfway through one. Only the outermost exit publishes.
     *
     * Publishes in a `finally`. If [block] throws partway, the events it already emitted have gone to
     * the log, and dropping the matching state would leave the two disagreeing — a worse failure than
     * the partial update, and a silent one.
     */
    fun <T> batch(block: () -> T): T {
        batchDepth++
        try {
            return block()
        } finally {
            batchDepth--
            if (batchDepth == 0) {
                pending?.let { _states.value = it }
                pending = null
            }
        }
    }

    /**
     * The current state, including anything an open [batch] has not published yet.
     *
     * Reading [pending] first is what keeps a batch composable rather than a trap: [DualStopwatch]
     * asks `active` between its own calls, and against the published map it would still see the
     * member it just paused as running.
     */
    fun stateOf(id: StopwatchId): StopwatchState =
        (pending ?: _states.value)[id] ?: StopwatchState(id)

    /** Elapsed time right now. Pure read; does not mutate anything. */
    fun elapsedMs(id: StopwatchId): Long =
        stateOf(id).elapsedMsAt(timeSource.elapsedRealtimeMs())

    fun start(id: StopwatchId, source: SessionSource = SessionSource.MANUAL) {
        val now = timeSource.elapsedRealtimeMs()
        var started = false
        var runId = 0L
        var categoryId: String? = null
        var pairSessionId: Long? = null
        update(id) { current ->
            if (current.isRunning) {
                current
            } else {
                started = true
                runId = current.runId
                categoryId = current.categoryId
                pairSessionId = current.pairSessionId
                current.copy(startedAtElapsedRt = now)
            }
        }
        if (started) {
            _events.tryEmit(
                SessionEvent.Started(
                    id,
                    timeSource.wallClockMs(),
                    source,
                    runId,
                    categoryId,
                    pairSessionId,
                ),
            )
        }
    }

    fun pause(id: StopwatchId) {
        val now = timeSource.elapsedRealtimeMs()
        var segmentMs: Long? = null
        var total = 0L
        var runId = 0L
        update(id) { current ->
            val startedAt = current.startedAtElapsedRt
            if (startedAt == null) {
                current
            } else {
                val segment = (now - startedAt).coerceAtLeast(0L)
                segmentMs = segment
                total = current.accumulatedMs + segment
                runId = current.runId
                current.copy(
                    accumulatedMs = total,
                    startedAtElapsedRt = null,
                    // **Accumulated, not replaced.** This is "how long since the baton was taken",
                    // not "how long the last segment was", and the difference is a pause: a pair
                    // that stops and starts again is still in the same holding, so the stretch has
                    // to carry across the break rather than restart at zero (PLAN §13c.4). A genuine
                    // handover is what clears it, and only [clearHeld] does that — see there for why
                    // the engine cannot work it out for itself.
                    //
                    // Recorded here rather than at either caller because every pause produces a
                    // segment, including the one inside reset() and the one a handover makes (§12.2).
                    heldMs = (current.heldMs ?: 0L) + segment,
                )
            }
        }
        segmentMs?.let { segment ->
            _events.tryEmit(
                SessionEvent.Stopped(id, timeSource.wallClockMs(), segment, total, runId),
            )
        }
    }

    /**
     * Forgets how long this stopwatch has been holding something, so the next stretch starts from
     * zero (PLAN §13c.4).
     *
     * **The engine cannot work this out for itself**, which is why it is a call rather than a rule.
     * `heldMs` accumulates across pauses on purpose — a stopwatch that stops and starts again is
     * still in the same holding — and the only thing that ends a holding is a *handover*, which is a
     * relationship between two stopwatches and therefore [DualStopwatch]'s business, not the
     * engine's. Same division as [setPairSessionId]: the engine keeps the value, the pair knows what
     * it means.
     *
     * A reset clears it too, but by zeroing the whole state rather than through here.
     */
    fun clearHeld(id: StopwatchId) {
        update(id) { it.copy(heldMs = null) }
    }

    /**
     * Tags this stopwatch as part of a pair session, or clears the tag.
     *
     * The engine stores the value and copies it into [SessionEvent.Started]; it never reads it and
     * nothing in here changes behaviour because of it. Pairing is a relationship between two
     * stopwatches, which is [DualStopwatch]'s business, not the engine's (PLAN §12.1).
     */
    fun setPairSessionId(id: StopwatchId, pairSessionId: Long?) {
        update(id) { current -> current.copy(pairSessionId = pairSessionId) }
    }

    fun toggle(id: StopwatchId) {
        if (stateOf(id).isRunning) pause(id) else start(id)
    }

    /**
     * Ends the current run and clears the stopwatch.
     *
     * Reset is how a user says "that thing is over" — it is the only way to begin a new one — so it
     * closes the run rather than silently throwing it away. The segments logged under the old run id
     * stay in the log; only the live state is cleared.
     *
     * A [batch], so no one sees it paused with its time on the way to zero.
     */
    fun reset(id: StopwatchId) = batch {
        // Pause first so a running segment is closed properly in the session log instead of being
        // left dangling with no end.
        pause(id)
        val total = elapsedMs(id)
        var endedRunId = 0L
        update(id) { current ->
            endedRunId = current.runId
            current.copy(
                accumulatedMs = 0L,
                startedAtElapsedRt = null,
                laps = emptyList(),
                runId = current.runId + 1,
                // Cleared even though pause() has just set it: the run it belonged to is over, and a
                // stretch from a finished run is not this one's last stretch. Without this a reset
                // mode display would come back from zero still quoting the previous session.
                heldMs = null,
                // Reset is the user saying the thing is over, and a pair session is part of what is
                // over (PLAN §12.1). Clearing it here rather than in DualStopwatch means a reset
                // arriving from a surface that has never heard of pairs — the notification already
                // has one — cannot leave a stale tag behind for later rows to be filed under.
                pairSessionId = null,
            )
        }
        _events.tryEmit(SessionEvent.Reset(id, timeSource.wallClockMs(), endedRunId, total))
        Unit
    }

    /**
     * Marks the current elapsed time. No-op while paused — a lap taken on a stopped stopwatch would
     * duplicate the previous one and mean nothing.
     */
    fun lap(id: StopwatchId): Lap? {
        val now = timeSource.elapsedRealtimeMs()
        var recorded: Lap? = null
        var runId = 0L
        update(id) { current ->
            if (!current.isRunning) {
                current
            } else {
                val lap = Lap(index = current.laps.size + 1, atElapsedMs = current.elapsedMsAt(now))
                recorded = lap
                runId = current.runId
                current.copy(laps = current.laps + lap)
            }
        }
        recorded?.let { lap ->
            _events.tryEmit(
                SessionEvent.LapRecorded(
                    id,
                    timeSource.wallClockMs(),
                    runId,
                    lap.index,
                    lap.atElapsedMs,
                ),
            )
        }
        return recorded
    }

    /** Replaces in-memory state wholesale. Used once at startup by the restore path. */
    fun restore(states: List<StopwatchState>) {
        // Wholesale replacement and an open batch cannot both be right: this ignores `pending`, and
        // the batch would then publish the pre-restore map straight back over it. Checked rather than
        // handled because there is no sensible meaning to give it — restoring mid-handover is a bug
        // at the caller, and the failure without this line is a stopwatch silently reverting.
        check(batchDepth == 0) { "restore() cannot run inside a batch" }
        _states.value = states.associateBy { it.id }
    }

    private inline fun update(id: StopwatchId, transform: (StopwatchState) -> StopwatchState) {
        // Inside a batch this accumulates without publishing; batch() does that on the way out. The
        // two paths are kept apart rather than unified through `pending` because the uncontended one
        // is every mutation the app makes outside a handover, and it should stay a single atomic
        // write to the StateFlow.
        if (batchDepth > 0) {
            val all = pending ?: _states.value
            val current = all[id] ?: StopwatchState(id)
            pending = all + (id to transform(current))
        } else {
            _states.update { all ->
                val current = all[id] ?: StopwatchState(id)
                all + (id to transform(current))
            }
        }
    }
}
