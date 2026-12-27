package non.finite.time.vortex.core.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.time.TimeSource

/**
 * One timer as the running app holds it: its id and kind, the engine's counters it owns, and for the
 * dual kinds the [DualStopwatch] that drives them. Nothing here holds time; the engine does.
 */
sealed interface TimerRuntime {
    val id: TimerId
    val kind: TimerKind
    val counters: List<StopwatchId> get() = kind.stopwatchIds(id)

    /** A stopwatch: one counter, driven through the engine. */
    class Stopwatch(override val id: TimerId) : TimerRuntime {
        override val kind = TimerKind.STOPWATCH
        val counter: StopwatchId get() = counters.single()
    }

    /** A countdown: one counter, driven through its [CountdownRun]. */
    class Countdown(override val id: TimerId, val countdown: CountdownRun) : TimerRuntime {
        override val kind = TimerKind.COUNTDOWN
    }

    /** A pair or the screen tracker: two counters and the pair's rules over them. */
    class Dual(override val id: TimerId, override val kind: TimerKind, val pair: DualStopwatch) : TimerRuntime {
        /** The second member holds it, running or the last to have run. Read with the engine's states. */
        val secondHolds: Boolean get() = pair.heldBy == pair.second
    }

    /** The clock: an object in the registry that measures nothing. */
    class Clock(override val id: TimerId) : TimerRuntime {
        override val kind = TimerKind.CLOCK
    }

    /** An alarm: it rings at a time of day, so it measures nothing either. */
    class Alarm(override val id: TimerId) : TimerRuntime {
        override val kind = TimerKind.ALARM
    }
}

/**
 * Every timer the app has, built from the registry (PLAN stage 13 step 3).
 *
 * **Seeded with the built-in timers at once**, before the registry has been read, because the service,
 * the tile and the notification's buttons all reach for them synchronously in the first moments of a
 * cold start. Their ids are fixed in code and their rows always exist, so this is the registry's answer
 * known ahead of time rather than a guess. [reconcile] then adds what only the registry knows — timers
 * the user made — and drops those it no longer lists; a built-in is never dropped, since the tracker
 * exists before its row does.
 *
 * Main thread, like the engine.
 */
class Timers(
    private val engine: StopwatchEngine,
    private val timeSource: TimeSource,
    private val builtIns: List<Pair<TimerId, TimerKind>> = BuiltIns,
) {
    private val _all = MutableStateFlow(builtIns.map { (id, kind) -> create(id, kind) })

    /**
     * In the registry's order: the order the overview lists them in. A list rather than a map by id,
     * because a state flow only publishes a value unequal to the last, and two maps of the same timers
     * are equal in any order — a reorder alone was swallowed.
     */
    val all: StateFlow<List<TimerRuntime>> = _all.asStateFlow()

    private val _read = MutableStateFlow(false)

    /**
     * Whether the registry has been read yet. Until then the built-ins stand in for it, a deleted one
     * included — so whatever picks a timer by its place in the list, rather than by id, waits for this.
     */
    val read: StateFlow<Boolean> = _read.asStateFlow()

    operator fun get(id: TimerId): TimerRuntime? = _all.value.firstOrNull { it.id == id }

    /** Whose counter this is. The answer belongs to the registry, not to parsing the counter's id. */
    fun ownerOf(counter: StopwatchId): TimerRuntime? = _all.value.firstOrNull { counter in it.counters }

    fun dual(id: TimerId): DualStopwatch = (get(id) as TimerRuntime.Dual).pair

    /**
     * Brings the set in line with the registry's rows, **in their order**. An existing timer keeps its
     * runtime object, so a pair holding the baton is not swapped for a fresh one under the screen
     * showing it. Built-ins the rows do not list yet keep their place after them — unless [deleted]
     * says the user deleted them, which is the one way a built-in goes.
     */
    fun reconcile(rows: List<Pair<TimerId, TimerKind>>, deleted: Set<TimerId> = emptySet()) {
        val current = _all.value.associateBy { it.id }
        val listed = rows.map { (id, _) -> id }.toSet()
        val next = rows.map { (id, kind) -> current[id] ?: create(id, kind) } +
            builtIns.mapNotNull { (id, _) -> if (id !in listed && id !in deleted) current[id] else null }
        // Equal by identity, element by element, so only a real change publishes.
        _all.value = next
        _read.value = true
    }

    private fun create(id: TimerId, kind: TimerKind): TimerRuntime = when (kind) {
        TimerKind.STOPWATCH -> TimerRuntime.Stopwatch(id)
        TimerKind.COUNTDOWN -> TimerRuntime.Countdown(id, CountdownRun(engine, kind.stopwatchIds(id).single()))
        TimerKind.PAIR, TimerKind.SCREEN -> kind.stopwatchIds(id).let { (first, second) ->
            TimerRuntime.Dual(id, kind, DualStopwatch(engine, timeSource, first, second))
        }
        TimerKind.CLOCK -> TimerRuntime.Clock(id)
        TimerKind.ALARM -> TimerRuntime.Alarm(id)
    }

    companion object {
        /** The timers whose ids are fixed in code. */
        val BuiltIns = listOf(
            TimerId.DEFAULT to TimerKind.STOPWATCH,
            TimerId.PAIR to TimerKind.PAIR,
            TimerId.SCREEN to TimerKind.SCREEN,
            TimerId.CLOCK to TimerKind.CLOCK,
            TimerId.COUNTDOWN to TimerKind.COUNTDOWN,
        )
    }
}
