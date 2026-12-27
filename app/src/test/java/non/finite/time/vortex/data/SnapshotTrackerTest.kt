package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.PersistedStopwatch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.StopwatchRestore
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The snapshot loop's choice of what to write, driven by a real engine so that what counts as one
 * emission is the engine's — a batch included — rather than the test's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SnapshotTrackerTest {

    private val a = StopwatchId("a")
    private val b = StopwatchId("b")
    private val c = StopwatchId("c")

    private val clock = FakeTimeSource()
    private val engine = StopwatchEngine(clock)
    private val tracker = SnapshotTracker()

    /** The ids each emission would write, in emission order, collected as the repository does. */
    private val writes = mutableListOf<Set<StopwatchId>>()

    private fun collecting(block: suspend () -> Unit) = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.states.collect { all -> writes += tracker.changed(all).map { it.id }.toSet() }
        }
        block()
    }

    private fun restoreThree() =
        engine.restore(listOf(StopwatchState(a), StopwatchState(b), StopwatchState(c, accumulatedMs = 5_000)))

    @Test
    fun `the first emission after a restore writes every stopwatch`() {
        restoreThree()
        collecting {
            assertEquals(listOf(setOf(a, b, c)), writes)
        }
    }

    @Test
    fun `an empty first emission writes nothing and the restore after it writes everything`() = collecting {
        restoreThree()
        assertEquals(listOf(emptySet(), setOf(a, b, c)), writes)
    }

    @Test
    fun `a change to one stopwatch writes only that one`() {
        restoreThree()
        collecting {
            writes.clear()
            engine.start(a)
            clock.advance(1_000)
            engine.pause(b) // not running: no state change, no emission
            engine.pause(a)

            assertEquals(listOf(setOf(a), setOf(a)), writes)
        }
    }

    @Test
    fun `a lap changes the state but not the row, so it writes nothing`() {
        restoreThree()
        collecting {
            engine.start(a)
            writes.clear()
            clock.advance(1_000)
            engine.lap(a)

            assertEquals(1, engine.stateOf(a).laps.size)
            assertEquals(listOf(emptySet<StopwatchId>()), writes)
        }
    }

    @Test
    fun `a batched handover is one emission writing both members and nothing else`() {
        restoreThree()
        val pair = DualStopwatch(engine, clock, first = a, second = b)
        collecting {
            pair.start(a)
            clock.advance(1_000)
            writes.clear()
            pair.start(b)

            assertEquals(listOf(setOf(a, b)), writes)
        }
    }

    @Test
    fun `a stopwatch that leaves the map is forgotten, so coming back unchanged writes it again`() {
        restoreThree()
        collecting {
            engine.restore(listOf(StopwatchState(a), StopwatchState(c, accumulatedMs = 5_000)))
            engine.restore(listOf(StopwatchState(a), StopwatchState(b), StopwatchState(c, accumulatedMs = 5_000)))

            assertEquals(listOf(setOf(a, b, c), emptySet(), setOf(b)), writes)
        }
    }

    @Test
    fun `the row written at start restores a run that nothing has touched since`() {
        restoreThree()
        var row: PersistedStopwatch? = null
        runTest {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                engine.states.collect { all ->
                    tracker.changed(all).filter { it.id == a }.forEach { state ->
                        val written = state.toRow(clock.bootInstantMs())
                        row = PersistedStopwatch(
                            id = a,
                            accumulatedMs = written.accumulatedMs,
                            startedAtElapsedRt = written.startedAtElapsedRt,
                            bootInstantMs = written.bootInstantMs,
                            runId = written.runId,
                        )
                    }
                }
            }
            engine.start(a)
            clock.advance(30_000)
            // Others change while it runs; none of that rewrites a's row.
            engine.start(b)
            clock.advance(10_000)
            engine.pause(b)
        }

        // Process killed and restarted 20 seconds later, same boot.
        clock.advance(20_000)
        val restored = StopwatchRestore.restore(row!!, clock.bootInstantMs())

        assertTrue(restored.isRunning)
        assertEquals(60_000L, restored.elapsedMsAt(clock.elapsedRealtimeMs()))
    }

    @Test
    fun `a row carries a boot instant only while running`() {
        assertNull(StopwatchState(a, accumulatedMs = 1_000).toRow(bootInstantMs = 42L).bootInstantMs)
        assertEquals(42L, StopwatchState(a, startedAtElapsedRt = 7L).toRow(bootInstantMs = 42L).bootInstantMs)
    }
}
