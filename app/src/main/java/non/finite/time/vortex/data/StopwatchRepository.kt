package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.ScreenUse
import non.finite.time.vortex.core.engine.SessionEvent
import non.finite.time.vortex.core.engine.SessionSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.StopwatchRestore
import non.finite.time.vortex.core.engine.PersistedStopwatch
import non.finite.time.vortex.core.engine.UsageRange
import non.finite.time.vortex.core.engine.UsageStretch
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.Lap
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.db.GoalReachDao
import non.finite.time.vortex.data.db.LapDao
import non.finite.time.vortex.data.db.LapEntity
import non.finite.time.vortex.data.db.SessionDao
import non.finite.time.vortex.data.db.SessionEntity
import non.finite.time.vortex.data.db.StopwatchDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** [s8i] A stretch of a gap, rebuilt after the fact: whose it was, labelled as rebuilt, and when. */
data class RebuiltSegment(
    val stopwatchId: StopwatchId,
    val source: SessionSource,
    val fromWallMs: Long,
    val toWallMs: Long,
)

/**
 * Holds an engine mutation back until the persisted stopwatches are in the engine.
 *
 * Its own type rather than a reference to [StopwatchRepository] so that the screens, which only ever
 * need this one thing from it, do not take the whole persistence layer as a dependency.
 */
fun interface RestoreGate {
    /**
     * Runs [action] now if the restore has landed, otherwise as soon as it does, in the order asked.
     *
     * **Engine thread only** — the main thread in the app — both for the call and for [action].
     */
    fun whenRestored(action: () -> Unit)
}

/**
 * Bridges the pure engine to storage. The engine announces; this listens and writes.
 *
 * Deliberately one-directional: nothing here ever tells the engine what the time is.
 */
class StopwatchRepository(
    private val engine: StopwatchEngine,
    private val stopwatchDao: StopwatchDao,
    private val sessionDao: SessionDao,
    private val lapDao: LapDao,
    private val goalReachDao: GoalReachDao,
    private val timeSource: TimeSource,
    /**
     * Where the engine may be called: the main thread in the app. The engine is confined to one
     * thread rather than locked (see its `pending`), so the restore's one write into it has to go
     * there too, not run on whatever thread the database reads finished on. No default, because the
     * natural one — "wherever the caller is" — is the background thread the database reads run on.
     */
    private val engineContext: CoroutineContext,
    /**
     * This stopwatch's goals, read at the moment a segment ends.
     *
     * A lambda rather than a `SettingsRepository`, for the reason the engine takes a `TimeSource`
     * (PLAN §1.5): it keeps the one thing this class does with goals testable without DataStore, and
     * it stops the persistence layer growing an opinion about where settings live.
     *
     * No default. One that returned no goals would turn a forgotten argument into a feature that
     * silently does nothing, which is the failure this file's other comments keep warning about.
     */
    private val goalsFor: (StopwatchId) -> Goals,
    /**
     * [s8f] Stopwatches driven by events rather than by the user — the screen tracker's members. A
     * process death loses their events, so they restore as a reboot leaves them (see
     * [StopwatchRestore.restore]). Empty by default: every user-driven stopwatch survives a kill.
     */
    private val eventDriven: Set<StopwatchId> = emptySet(),
    /**
     * [s8h] When the previous process died, on the wall clock, or null if the platform cannot say
     * (below API 30, or no record). A lambda for the reason [goalsFor] is one: no Android here.
     */
    private val lastDeathWallMs: () -> Long? = { null },
    /**
     * [s8i] What an event-driven stopwatch's gap held, rebuilt from a record the platform kept, or
     * null when there is no such record to be had (PLAN §16b.3, step 3c). Asked with the stopwatch
     * whose stretch the gap interrupted, so the answer can start from its side. Null is the default
     * and the floor: the gap is then written as one unknown row.
     */
    private val rebuildGap: suspend (StopwatchId, fromWallMs: Long, toWallMs: Long) -> List<RebuiltSegment>? =
        { _, _, _ -> null },
    /**
     * How long the restore took and how much it read. The number that decides whether per-timer
     * readiness is ever worth building (PLAN stage 13 step 3): laps are what would grow it.
     */
    private val onRestored: (report: String) -> Unit = {},
) : RestoreGate {
    val sessions get() = sessionDao
    val laps get() = lapDao
    val goalReaches get() = goalReachDao

    private val _restored = MutableStateFlow(false)

    /**
     * False until [startPersisting] has finished reading state back out of the database.
     *
     * Restoring is asynchronous — it touches Room, so it cannot happen on the main thread — which
     * means that for a short window after process start the engine legitimately holds *no*
     * stopwatches, and is indistinguishable from a user who has none. Anything that would act on that
     * emptiness has to wait for this first.
     *
     * It matters for exactly one caller today, and it is not a hypothetical: a foreground service
     * restarted by the system after the process was killed (PLAN §5.1) starts up, sees an empty
     * engine, concludes there is nothing to show and stops itself — permanently removing the
     * notification of a stopwatch that is, in fact, still running.
     *
     * True also means the session log is listening: a mutation made the instant this flips is
     * recorded. Anything that *mutates* goes through [whenRestored] rather than waiting on this.
     */
    val restored: StateFlow<Boolean> = _restored.asStateFlow()

    /**
     * The screen tracker's measured stretches that overlap [range], as the log has them (PLAN §16
     * step 4). The side is the member's, which a rebuilt row carries as a measured one does. The
     * stretch still running is not here: it has no length until it ends.
     */
    fun screenStretches(inUse: StopwatchId, down: StopwatchId, range: UsageRange): Flow<List<UsageStretch>> =
        sessionDao.measuredBetween(inUse.value, down.value, range.fromWallMs, range.toWallMs).map { rows ->
            rows.mapNotNull { row ->
                val length = row.durationMs ?: return@mapNotNull null
                val use = if (row.stopwatchId == inUse.value) ScreenUse.IN_USE else ScreenUse.DOWN
                UsageStretch(use, startWallMs = row.startedAtWallMs, durationMs = length)
            }
        }

    /** Mutations asked for before the restore landed, oldest first. Engine thread only. */
    private val waiting = ArrayDeque<() -> Unit>()

    /**
     * Queued rather than dropped: a press before the restore was aimed at the real state — the
     * notification's buttons were drawn by the process that died — so it is applied to that state
     * once it is back. Applied to the empty engine instead, a toggle starts a fresh stopwatch that the
     * restore then overwrites, and its `Started` reaches no log because nothing is listening yet.
     */
    override fun whenRestored(action: () -> Unit) {
        if (_restored.value) action() else waiting.addLast(action)
    }

    /** Reads persisted stopwatches back into the engine. Call once, before the UI reads anything. */
    suspend fun restoreInto(engine: StopwatchEngine) {
        val startedMs = timeSource.elapsedRealtimeMs()
        val bootInstant = timeSource.bootInstantMs()
        // The first read opens the database, which every timer waits on whichever goes first; the
        // per-stopwatch reads after it are the part that grows with timers. Timed apart for that.
        val rows = stopwatchDao.all()
        val openedMs = timeSource.elapsedRealtimeMs()
        val persisted = rows.map { row ->
            val lapRows = lapDao.forStopwatch(row.id)
            PersistedStopwatch(
                id = StopwatchId(row.id),
                accumulatedMs = row.accumulatedMs,
                startedAtElapsedRt = row.startedAtElapsedRt,
                bootInstantMs = row.bootInstantMs,
                runId = row.runId,
                laps = lapRows.map { Lap(it.lapIndex, it.atElapsedMs) },
                categoryId = row.categoryId,
                pairSessionId = row.pairSessionId,
                // Recovered from the log rather than from a column of its own (PLAN §12.2): the
                // length of every completed segment is already recorded, so the restorable
                // snapshot does not need a second copy of it. Read here rather than in the
                // engine because the engine does not touch storage, ever (§1.4).
                heldMs = sessionDao.heldMs(row.id, row.runId, row.pairSessionId),
            )
        }
        val readMs = timeSource.elapsedRealtimeMs()
        val restored = persisted.map {
            StopwatchRestore.restore(
                persisted = it,
                currentBootInstantMs = bootInstant,
                survivesProcessDeath = it.id !in eventDriven, // [s8f]
            )
        }

        // [s8h] Before the close below: an event-driven stopwatch killed mid-segment was measured up
        // to the death, so that part is kept and only the rest is left unknown (PLAN §16b.3).
        val deathWallMs = lastDeathWallMs()
        if (deathWallMs != null) {
            persisted.filter { it.id in eventDriven }.forEach { snapshot ->
                val measured = StopwatchRestore.measuredUntilDeath(
                    persisted = snapshot,
                    deathWallMs = deathWallMs,
                    currentBootInstantMs = bootInstant,
                    nowElapsedRt = timeSource.elapsedRealtimeMs(),
                ) ?: return@forEach
                splitAtDeath(snapshot.id, measured)
            }
        }

        // A stopwatch that came back not-running while its log still has an open segment was
        // interrupted by a reboot — [s8f] or, if event-driven, by a process death. Close those rows
        // without a duration rather than leaving the log with segments that never end; a null
        // duration is what "no trustworthy measurement" already means, so every statistic skips it.
        val now = timeSource.wallClockMs()
        restored.filterNot { it.isRunning }.forEach { state ->
            sessionDao.abandonOpenSessions(state.id.value, now)
            if (state.laps.isEmpty()) lapDao.clear(state.id.value)
        }

        val repairedMs = timeSource.elapsedRealtimeMs()
        if (restored.isNotEmpty()) withContext(engineContext) { engine.restore(restored) }
        val doneMs = timeSource.elapsedRealtimeMs()
        onRestored(
            "restored ${persisted.size} stopwatches and ${persisted.sumOf { it.laps.size }} laps in " +
                "${doneMs - startedMs}ms: opening ${openedMs - startedMs}, per-stopwatch reads " +
                "${readMs - openedMs}, repair ${repairedMs - readMs}, into the engine ${doneMs - repairedMs}",
        )
    }

    /**
     * [s8h] Ends this stopwatch's open segment [measuredMs] after it began, and opens an unmeasured
     * one from that instant, which the restore then closes at "now" as it would any interrupted row.
     *
     * The second row is the same stopwatch's, for want of anything truer: which side the gap belongs
     * to is exactly what is unknown, and a null duration already says so to every statistic. It keeps
     * the run and the pair tag of the row it continues — it is still that run, only unobserved.
     * Wall-clock times are labels here, as everywhere: the instant is the start plus the measured
     * length, so the two rows meet exactly.
     */
    private suspend fun splitAtDeath(id: StopwatchId, measuredMs: Long) {
        val open = sessionDao.openSession(id.value) ?: return
        val deathWallMs = open.startedAtWallMs + measuredMs
        sessionDao.closeOpenSession(id.value, endedAtWallMs = deathWallMs, durationMs = measuredMs)

        // [s8i] Rebuilt rows *instead of* the unknown one rather than over it, so the log stays
        // append-only (invariant 3): nothing written is ever taken back. They are closed as written,
        // which leaves no open row for the restore's close below to find. Run and pair tag as the
        // row they continue, for the reason the unknown row keeps them.
        val rebuilt = rebuildGap(id, deathWallMs, timeSource.wallClockMs())
        if (!rebuilt.isNullOrEmpty()) {
            rebuilt.forEach { segment ->
                sessionDao.insert(
                    open.copy(
                        id = 0L,
                        stopwatchId = segment.stopwatchId.value,
                        source = segment.source.name,
                        startedAtWallMs = segment.fromWallMs,
                        endedAtWallMs = segment.toWallMs,
                        durationMs = segment.toWallMs - segment.fromWallMs,
                    ),
                )
            }
            return
        }
        sessionDao.insert(open.copy(id = 0L, startedAtWallMs = deathWallMs, endedAtWallMs = null, durationMs = null))
    }

    /**
     * Starts the two write loops: one turning engine events into session-log rows, one keeping the
     * restorable snapshot up to date.
     */
    fun startPersisting(scope: CoroutineScope) {
        scope.launch {
            // Restore before attaching the writers, so the snapshot loop cannot overwrite stored
            // state with the engine's empty initial map. Nothing can mutate the engine meanwhile:
            // every mutator waits in [whenRestored].
            restoreInto(engine)

            // Attached, and *subscribed*, before the gate opens. `events` has no replay, so an event
            // emitted before the collector subscribes is simply gone — and `launchIn` only schedules
            // the collection, so without the wait the first press after the gate could beat it.
            val listening = CompletableDeferred<Unit>()
            engine.events
                .onSubscription { listening.complete(Unit) }
                .onEach { event -> record(event) }
                .launchIn(this)

            // No such wait here: `states` hands a new subscriber its current value, so a change made
            // before this collector starts is still written, only a moment later.
            engine.states
                .onEach { all -> snapshot(all) }
                .launchIn(this)

            listening.await()
            withContext(engineContext) {
                // Drained before the flag flips, in one turn of the engine's thread, so an action
                // that asks the gate again while draining queues behind the rest rather than jumping
                // ahead, and nothing else on that thread sees the gate open with presses still held.
                while (waiting.isNotEmpty()) waiting.removeFirst()()
                _restored.value = true
            }
        }
    }

    private suspend fun record(event: SessionEvent) {
        when (event) {
            is SessionEvent.Started -> sessionDao.insert(
                SessionEntity(
                    stopwatchId = event.stopwatchId.value,
                    runId = event.runId,
                    categoryId = event.categoryId,
                    source = event.source.name,
                    startedAtWallMs = event.atWallClockMs,
                    endedAtWallMs = null,
                    durationMs = null,
                    pairSessionId = event.pairSessionId,
                ),
            )

            is SessionEvent.Stopped -> {
                sessionDao.closeOpenSession(
                    stopwatchId = event.stopwatchId.value,
                    endedAtWallMs = event.atWallClockMs,
                    durationMs = event.segmentDurationMs,
                )
                // Which goals that stretch passed is worked out from the segment, not watched for.
                // See goalReachRows for why, and for what that costs.
                goalReachRows(event, goalsFor(event.stopwatchId)).forEach { goalReachDao.insert(it) }
            }

            is SessionEvent.LapRecorded -> lapDao.insert(
                LapEntity(
                    stopwatchId = event.stopwatchId.value,
                    runId = event.runId,
                    lapIndex = event.index,
                    atElapsedMs = event.atElapsedMs,
                ),
            )

            is SessionEvent.Reset -> lapDao.clear(event.stopwatchId.value)
        }
    }

    private val snapshots = SnapshotTracker()

    /** Writes the rows this emission changed, in one transaction (a list upsert is one). */
    private suspend fun snapshot(all: Map<StopwatchId, StopwatchState>) {
        val changed = snapshots.changed(all)
        if (changed.isEmpty()) return
        val bootInstant = timeSource.bootInstantMs()
        stopwatchDao.upsert(changed.map { it.toRow(bootInstant) })
    }
}
