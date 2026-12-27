package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.data.db.GoalReachDao
import non.finite.time.vortex.data.db.GoalReachEntity
import non.finite.time.vortex.data.db.LapDao
import non.finite.time.vortex.data.db.LapEntity
import non.finite.time.vortex.data.db.PairSessionSummary
import non.finite.time.vortex.data.db.RunSummary
import non.finite.time.vortex.data.db.SessionDao
import non.finite.time.vortex.data.db.SessionEntity
import non.finite.time.vortex.data.db.StopwatchDao
import non.finite.time.vortex.data.db.StopwatchEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors

/**
 * The window between process start and the restore landing: nothing may act on the empty engine, the
 * restore has to write into the engine where every other mutation does, and the log has to be
 * listening before anything is let through.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StopwatchRepositoryRestoreTest {

    private val id = StopwatchId.DEFAULT

    /** Same boot as the stored row below: its stopwatch has been running for 30 s. */
    private val clock = FakeTimeSource(elapsedRealtime = 40_000L, wallClock = 1_700_000_040_000L)

    private val stopwatches = FakeStopwatchDao()
    private val sessions = FakeSessionDao()
    private val engine = StopwatchEngine(clock)

    private fun repository(engineContext: kotlin.coroutines.CoroutineContext) = StopwatchRepository(
        engine = engine,
        stopwatchDao = stopwatches,
        sessionDao = sessions,
        lapDao = FakeLapDao(),
        goalReachDao = FakeGoalReachDao(),
        timeSource = clock,
        engineContext = engineContext,
        goalsFor = { Goals.EMPTY },
    )

    /** A stopwatch the previous process left running, with its open segment in the log. */
    private fun storeRunning() {
        stopwatches.rows[id.value] = StopwatchEntity(
            id = id.value,
            accumulatedMs = 0L,
            startedAtElapsedRt = 10_000L,
            bootInstantMs = clock.bootInstantMs(),
            runId = 3L,
            categoryId = null,
            pairSessionId = null,
        )
        sessions.rows += SessionEntity(
            id = 1L,
            stopwatchId = id.value,
            runId = 3L,
            categoryId = null,
            source = "MANUAL",
            startedAtWallMs = 1_700_000_010_000L,
            endedAtWallMs = null,
            durationMs = null,
            pairSessionId = null,
        )
    }

    private fun TestScope.engineDispatcher() = StandardTestDispatcher(testScheduler)

    /**
     * The tile's or the notification's press on a cold start: it arrives while the restore is still
     * reading. Applied straight to the engine, it started a fresh stopwatch that the restore then
     * overwrote with the running one — the press undone, and its `Started` logged nowhere.
     */
    @Test
    fun `a press before the restore lands is applied to the restored stopwatch`() = runTest {
        storeRunning()
        val repository = repository(engineDispatcher())

        repository.startPersisting(backgroundScope)
        repository.whenRestored { engine.toggle(id) }
        runCurrent()

        val state = engine.stateOf(id)
        assertFalse(state.isRunning)
        assertEquals(30_000L, state.accumulatedMs)
        assertEquals(3L, state.runId)
        // The press closed the segment the previous process opened, rather than opening one of its own.
        assertEquals(1, sessions.rows.size)
        assertEquals(30_000L, sessions.rows.single().durationMs)
        // And the snapshot followed it.
        assertEquals(30_000L, stopwatches.rows.getValue(id.value).accumulatedMs)
        assertEquals(null, stopwatches.rows.getValue(id.value).startedAtElapsedRt)
    }

    /**
     * Everything that waits on `restored` — the notification, the tile's redraw — must never see the
     * gate open with a press still held back, or it draws the state the press is about to change.
     */
    @Test
    fun `restored flips only after the held presses have been applied`() = runTest {
        storeRunning()
        val repository = repository(engineDispatcher())
        var runningWhenRestored: Boolean? = null
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.restored.first { it }
            runningWhenRestored = engine.stateOf(id).isRunning
        }

        repository.startPersisting(backgroundScope)
        repository.whenRestored { engine.toggle(id) }
        runCurrent()

        assertEquals(false, runningWhenRestored)
    }

    @Test
    fun `held presses run in the order they were made, and later ones run at once`() = runTest {
        val repository = repository(engineDispatcher())
        val order = mutableListOf<String>()

        repository.startPersisting(backgroundScope)
        repository.whenRestored {
            order += "a"
            // A press that itself goes through the gate, as the tracker's notification button does.
            repository.whenRestored { order += "c" }
        }
        repository.whenRestored { order += "b" }
        assertTrue(order.isEmpty())
        runCurrent()
        assertEquals(listOf("a", "b", "c"), order)

        // Synchronously once open: the tile redraws on the line after its toggle.
        repository.whenRestored { order += "d" }
        assertEquals(listOf("a", "b", "c", "d"), order)
    }

    /**
     * `restored` flipped before the session log subscribed, and `events` keeps no replay: whatever
     * acted the moment it flipped — every surface waits on exactly that — emitted into nothing.
     */
    @Test
    fun `a press made the moment restored flips reaches the session log`() = runTest {
        val repository = repository(engineDispatcher())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.restored.first { it }
            engine.start(id)
        }

        repository.startPersisting(backgroundScope)
        runCurrent()

        assertTrue(engine.stateOf(id).isRunning)
        assertEquals(1, sessions.rows.size)
        assertEquals(id.value, sessions.rows.single().stopwatchId)
    }

    @Test
    fun `the restored stopwatch is not overwritten by the engine's state before the restore`() = runTest {
        storeRunning()
        val stored = stopwatches.rows.getValue(id.value)
        val repository = repository(engineDispatcher())

        repository.startPersisting(backgroundScope)
        runCurrent()

        assertEquals(stored, stopwatches.rows.getValue(id.value))
        assertTrue(engine.stateOf(id).isRunning)
    }

    /**
     * The engine is confined to one thread rather than locked, and the restore was the one write into
     * it from another — the database's. A press inside a `batch` on the main thread at that moment
     * would publish its pre-restore map straight back over the restore.
     */
    @Test
    fun `the restore writes into the engine on the engine's own thread`() = runBlocking {
        storeRunning()
        val engineThread = Executors.newSingleThreadExecutor { Thread(it, "engine") }
        val ioThread = Executors.newSingleThreadExecutor { Thread(it, "io") }
        val scope = CoroutineScope(SupervisorJob() + ioThread.asCoroutineDispatcher())
        try {
            val repository = repository(engineThread.asCoroutineDispatcher())
            var writer: String? = null
            // Unconfined resumes on whichever thread published the change, which is what names it.
            val watcher = launch(Dispatchers.Unconfined) {
                engine.states.first { it.isNotEmpty() }
                writer = Thread.currentThread().name
            }

            repository.startPersisting(scope)
            withTimeout(5_000) { watcher.join() }

            assertTrue(writer, writer!!.startsWith("engine"))
        } finally {
            scope.cancel()
            engineThread.shutdown()
            ioThread.shutdown()
        }
    }
}

private class FakeStopwatchDao : StopwatchDao {
    val rows = linkedMapOf<String, StopwatchEntity>()
    override suspend fun all(): List<StopwatchEntity> = rows.values.toList()
    override suspend fun upsert(stopwatches: List<StopwatchEntity>) {
        stopwatches.forEach { rows[it.id] = it }
    }
}

/** Only what the restore and the log's writer call; the statistics are Room's to check. */
private class FakeSessionDao : SessionDao {
    val rows = mutableListOf<SessionEntity>()

    override suspend fun insert(session: SessionEntity): Long {
        val row = session.copy(id = (rows.maxOfOrNull { it.id } ?: 0L) + 1)
        rows += row
        return row.id
    }

    override suspend fun closeOpenSession(stopwatchId: String, endedAtWallMs: Long, durationMs: Long): Int =
        close(stopwatchId) { it.copy(endedAtWallMs = endedAtWallMs, durationMs = durationMs) }

    override suspend fun abandonOpenSessions(stopwatchId: String, endedAtWallMs: Long): Int =
        close(stopwatchId) { it.copy(endedAtWallMs = endedAtWallMs) }

    override suspend fun openSession(stopwatchId: String): SessionEntity? =
        rows.lastOrNull { it.stopwatchId == stopwatchId && it.endedAtWallMs == null }

    override suspend fun heldMs(stopwatchId: String, runId: Long, pairSessionId: Long?): Long? = null

    private fun close(stopwatchId: String, change: (SessionEntity) -> SessionEntity): Int {
        var n = 0
        rows.replaceAll { row ->
            if (row.stopwatchId == stopwatchId && row.endedAtWallMs == null) change(row).also { n++ } else row
        }
        return n
    }

    override suspend fun lastPairHolder(pairSessionId: Long): String? = TODO()
    override fun recent(limit: Int): Flow<List<SessionEntity>> = TODO()
    override suspend fun lastEndedInterrupted(first: String, second: String, rebuilt: List<String>): Boolean? = TODO()
    override fun measuredBetween(first: String, second: String, fromWallMs: Long, toWallMs: Long): Flow<List<SessionEntity>> = TODO()
    override suspend fun deleteAll(): Int = TODO()
    override fun averageSegmentMs(): Flow<Double?> = TODO()
    override fun averageRunMs(): Flow<Double?> = TODO()
    override fun completedSegmentCount(): Flow<Int> = TODO()
    override fun runCount(): Flow<Int> = TODO()
    override fun totalTrackedMs(): Flow<Long?> = TODO()
    override fun abandonedSegmentCount(): Flow<Int> = TODO()
    override fun averageSegmentMs(stopwatchId: String): Flow<Double?> = TODO()
    override fun totalTrackedMs(stopwatchId: String): Flow<Long?> = TODO()
    override fun runCount(stopwatchId: String): Flow<Int> = TODO()
    override fun pairSessions(): Flow<List<PairSessionSummary>> = TODO()
    override fun runs(): Flow<List<RunSummary>> = TODO()
}

private class FakeLapDao : LapDao {
    override suspend fun forStopwatch(stopwatchId: String): List<LapEntity> = emptyList()
    override suspend fun insert(lap: LapEntity) = Unit
    override suspend fun clear(stopwatchId: String) = Unit
}

private class FakeGoalReachDao : GoalReachDao {
    override suspend fun insert(reach: GoalReachEntity) = Unit
    override fun recent(stopwatchId: String, limit: Int): Flow<List<GoalReachEntity>> = TODO()
    override fun count(stopwatchId: String): Flow<Int> = TODO()
    override suspend fun deleteAll(): Int = TODO()
}
