package non.finite.time.vortex.core.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import non.finite.time.vortex.core.model.StopwatchState
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StopwatchEngineTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private val id = StopwatchId.DEFAULT

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
    }

    @Test
    fun `starts at zero`() {
        assertEquals(0L, engine.elapsedMs(id))
        assertFalse(engine.stateOf(id).isRunning)
    }

    @Test
    fun `running stopwatch accrues time without anything ticking`() {
        engine.start(id)
        clock.advance(1_500)

        assertEquals(1_500L, engine.elapsedMs(id))
        assertTrue(engine.stateOf(id).isRunning)
        // Nothing incremented a counter; the value is derived from the clock on read.
        assertEquals(0L, engine.stateOf(id).accumulatedMs)
    }

    @Test
    fun `paused stopwatch does not accrue time`() {
        engine.start(id)
        clock.advance(2_000)
        engine.pause(id)
        clock.advance(10_000)

        assertEquals(2_000L, engine.elapsedMs(id))
    }

    @Test
    fun `resuming accumulates across segments`() {
        engine.start(id)
        clock.advance(1_000)
        engine.pause(id)
        clock.advance(5_000)
        engine.start(id)
        clock.advance(3_000)

        assertEquals(4_000L, engine.elapsedMs(id))
    }

    @Test
    fun `wall clock jumping does not affect elapsed time`() {
        engine.start(id)
        clock.advance(1_000)
        // User sets their clock back an hour, or DST ends.
        clock.skewWallClock(-3_600_000)
        clock.advance(1_000)

        assertEquals(2_000L, engine.elapsedMs(id))
    }

    @Test
    fun `starting an already running stopwatch is a no-op`() {
        engine.start(id)
        clock.advance(1_000)
        engine.start(id)
        clock.advance(1_000)

        assertEquals(2_000L, engine.elapsedMs(id))
    }

    @Test
    fun `pausing an already paused stopwatch is a no-op`() {
        engine.start(id)
        clock.advance(1_000)
        engine.pause(id)
        engine.pause(id)

        assertEquals(1_000L, engine.elapsedMs(id))
    }

    @Test
    fun `reset clears time and laps and stops`() {
        engine.start(id)
        clock.advance(5_000)
        engine.lap(id)
        engine.reset(id)

        assertEquals(0L, engine.elapsedMs(id))
        assertFalse(engine.stateOf(id).isRunning)
        assertTrue(engine.stateOf(id).laps.isEmpty())
    }

    @Test
    fun `laps record elapsed time and their own splits`() {
        engine.start(id)
        clock.advance(1_000)
        engine.lap(id)
        clock.advance(2_500)
        engine.lap(id)

        val laps = engine.stateOf(id).laps
        assertEquals(2, laps.size)
        assertEquals(1_000L, laps[0].atElapsedMs)
        assertEquals(3_500L, laps[1].atElapsedMs)
        assertEquals(2_500L, laps[1].splitMs(laps[0]))
    }

    @Test
    fun `lap on a paused stopwatch is refused`() {
        engine.start(id)
        clock.advance(1_000)
        engine.pause(id)

        assertNull(engine.lap(id))
        assertTrue(engine.stateOf(id).laps.isEmpty())
    }

    /**
     * Pause and reset mean different things to a user. Pausing is a break inside the thing you are
     * doing; resetting is how you declare it over and start a new one. The log has to record which
     * gesture was used, without deciding what it means.
     */
    @Test
    fun `pausing keeps the same run, resetting starts a new one`() {
        engine.start(id)
        clock.advance(1_000)
        engine.pause(id)
        clock.advance(500)
        engine.start(id)

        assertEquals(0L, engine.stateOf(id).runId)

        engine.reset(id)
        engine.start(id)

        assertEquals(1L, engine.stateOf(id).runId)
    }

    @Test
    fun `a run totals its segments and ignores the gaps between them`() {
        engine.start(id)
        clock.advance(2_000)
        engine.pause(id)
        clock.advance(1_000)
        engine.start(id)
        clock.advance(3_000)

        // Total across both segments of the run, ignoring the gap between them.
        assertEquals(5_000L, engine.elapsedMs(id))
        engine.reset(id)
        assertEquals(0L, engine.elapsedMs(id))
        assertEquals(1L, engine.stateOf(id).runId)
    }

    @Test
    fun `run ids are tracked per stopwatch`() {
        val other = StopwatchId("other")

        engine.start(id)
        engine.reset(id)
        engine.reset(id)

        assertEquals(2L, engine.stateOf(id).runId)
        assertEquals(0L, engine.stateOf(other).runId)
    }

    // ---- The last completed segment (PLAN §12.2). Kept for display; never measured from. ----

    @Test
    fun `a fresh stopwatch has no last segment`() {
        assertNull(engine.stateOf(id).heldMs)

        engine.start(id)
        clock.advance(5_000)

        // Still none while the first stretch is in flight: it has not completed.
        assertNull(engine.stateOf(id).heldMs)
    }

    @Test
    fun `held time accumulates across a pause rather than restarting`() {
        engine.start(id)
        clock.advance(4_000)
        engine.pause(id)
        clock.advance(10_000)
        engine.start(id)
        clock.advance(3_000)
        engine.pause(id)

        assertEquals(7_000L, engine.elapsedMs(id))
        // **This used to assert 3_000**, back when the field meant "the last segment". It means "how
        // long since the holding began" as of PLAN §13c.4, and the difference is exactly the bug that
        // change fixed: a paused pair resumed and its reset-mode reading went back to zero, reporting
        // a break as though the member had just taken the baton. Only a handover ends a holding, and
        // only clearHeld says so.
        assertEquals(7_000L, engine.stateOf(id).heldMs)
    }

    @Test
    fun `clearing the held time starts the next stretch from zero`() {
        engine.start(id)
        clock.advance(4_000)
        engine.pause(id)

        engine.clearHeld(id)
        engine.start(id)
        clock.advance(3_000)
        engine.pause(id)

        // The accumulated total is untouched — clearing says "a new holding starts here", not "forget
        // what this stopwatch has measured".
        assertEquals(7_000L, engine.elapsedMs(id))
        assertEquals(3_000L, engine.stateOf(id).heldMs)
    }

    @Test
    fun `resetting clears the last segment along with everything else`() {
        engine.start(id)
        clock.advance(4_000)

        // reset() pauses first (§1.3), so this also proves the pause inside it does not leave the
        // stretch behind for the next run to quote.
        engine.reset(id)

        assertNull(engine.stateOf(id).heldMs)
        assertEquals(0L, engine.elapsedMs(id))
    }

    @Test
    fun `the last segment belongs to the stopwatch that ran, not to the engine`() {
        val other = StopwatchId("other")

        engine.start(id)
        clock.advance(4_000)
        engine.pause(id)

        assertEquals(4_000L, engine.stateOf(id).heldMs)
        assertNull(engine.stateOf(other).heldMs)
    }

    @Test
    fun `concurrent stopwatches are independent`() {
        val screenOn = StopwatchId("screen-on")
        val screenOff = StopwatchId("screen-off")

        engine.start(screenOn)
        clock.advance(1_000)
        engine.start(screenOff)
        clock.advance(2_000)
        engine.pause(screenOn)
        clock.advance(4_000)

        assertEquals(3_000L, engine.elapsedMs(screenOn))
        assertEquals(6_000L, engine.elapsedMs(screenOff))
        assertEquals(0L, engine.elapsedMs(id))
    }

    // The shade draws what it sees: paused with time on it was a notification on the way to none.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a reset while running is one change, never seen paused on the way`() = runTest {
        engine.start(id)
        clock.advance(5_000L)
        val seen = mutableListOf<StopwatchState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.states.collect { seen += it.getValue(id) }
        }
        engine.reset(id)
        assertEquals(listOf(true, false), seen.map { it.isRunning })
        assertTrue(seen.last().isIdle)
    }
}
