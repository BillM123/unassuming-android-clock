package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// [s8b]
@OptIn(ExperimentalCoroutinesApi::class)
class ScreenTrackingTest {

    @Test
    fun `unlocked is in use, locked or dark is down`() {
        assertEquals(ScreenUse.IN_USE, screenUse(interactive = true, locked = false, litCounts = false))
        assertEquals(ScreenUse.DOWN, screenUse(interactive = true, locked = true, litCounts = false))
        assertEquals(ScreenUse.DOWN, screenUse(interactive = false, locked = true, litCounts = false))
    }

    @Test
    fun `with lit counting, a lit lock screen is in use, and dark is still down`() {
        assertEquals(ScreenUse.IN_USE, screenUse(interactive = true, locked = true, litCounts = true))
        assertEquals(ScreenUse.DOWN, screenUse(interactive = false, locked = true, litCounts = true))
    }

    @Test
    fun `a lit screen only counts when told to, and the unlock and the dark always do`() {
        assertNull(ScreenEvent.SCREEN_ON.use(litCounts = false))
        assertEquals(ScreenUse.IN_USE, ScreenEvent.SCREEN_ON.use(litCounts = true))
        assertEquals(ScreenUse.IN_USE, ScreenEvent.USER_PRESENT.use(litCounts = false))
        assertEquals(ScreenUse.DOWN, ScreenEvent.SCREEN_OFF.use(litCounts = true))
    }

    @Test
    fun `following hands the baton and logs the screen as the source, and repeating it does nothing`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)
        val inUse = StopwatchId("screen-first")
        val down = StopwatchId("screen-second")
        val tracker = DualStopwatch(engine, clock, first = inUse, second = down)
        val events = mutableListOf<SessionEvent>()

        runTest(UnconfinedTestDispatcher()) {
            val job = launch { engine.events.toList(events) }

            tracker.follow(ScreenUse.IN_USE)
            clock.advance(5_000)
            tracker.follow(ScreenUse.IN_USE)
            clock.advance(5_000)
            tracker.follow(ScreenUse.DOWN)

            job.cancel()
        }

        assertFalse(engine.stateOf(inUse).isRunning)
        assertTrue(engine.stateOf(down).isRunning)
        assertEquals(10_000L, engine.elapsedMs(inUse))
        assertEquals(
            listOf(SessionSource.SCREEN_ON, SessionSource.SCREEN_OFF),
            events.filterIsInstance<SessionEvent.Started>().map { it.source },
        )
    }

    // ---- [s8i] Rebuilding a gap from the recorded events (PLAN §16b.3, step 3c) ----

    private fun at(ms: Long, event: ScreenEvent) = RecordedScreenEvent(ms, event)

    /** The Redmi's own gap of 2026-10-11, 20:56:58 to 20:58:59, as seconds from its start. */
    @Test
    fun `a gap replays the live rule from the side it interrupted`() {
        val periods = rebuildScreenPeriods(
            heldAtStart = ScreenUse.IN_USE,
            fromWallMs = 0,
            toWallMs = 121_000,
            events = listOf(
                at(60_000, ScreenEvent.SCREEN_OFF),
                at(118_000, ScreenEvent.SCREEN_ON), // lit, locked: not use by default
                at(119_000, ScreenEvent.USER_PRESENT),
            ),
            litCounts = false,
        )
        assertEquals(
            listOf(
                ScreenPeriod(ScreenUse.IN_USE, 0, 60_000),
                ScreenPeriod(ScreenUse.DOWN, 60_000, 119_000),
                ScreenPeriod(ScreenUse.IN_USE, 119_000, 121_000),
            ),
            periods,
        )
    }

    @Test
    fun `with a lit screen counting, the lighting is the handover`() {
        val periods = rebuildScreenPeriods(
            heldAtStart = ScreenUse.DOWN,
            fromWallMs = 0,
            toWallMs = 10_000,
            events = listOf(at(4_000, ScreenEvent.SCREEN_ON), at(5_000, ScreenEvent.USER_PRESENT)),
            litCounts = true,
        )
        assertEquals(
            listOf(ScreenPeriod(ScreenUse.DOWN, 0, 4_000), ScreenPeriod(ScreenUse.IN_USE, 4_000, 10_000)),
            periods,
        )
    }

    @Test
    fun `no events is one stretch on the side that held, not unknown`() {
        assertEquals(
            listOf(ScreenPeriod(ScreenUse.DOWN, 0, 10_000)),
            rebuildScreenPeriods(ScreenUse.DOWN, 0, 10_000, emptyList(), litCounts = false),
        )
    }

    @Test
    fun `events outside the gap, out of order, or repeating a side change nothing`() {
        val periods = rebuildScreenPeriods(
            heldAtStart = ScreenUse.IN_USE,
            fromWallMs = 1_000,
            toWallMs = 9_000,
            events = listOf(
                at(5_000, ScreenEvent.SCREEN_OFF),
                at(500, ScreenEvent.SCREEN_OFF), // before the gap
                at(3_000, ScreenEvent.USER_PRESENT), // already in use
                at(6_000, ScreenEvent.SCREEN_OFF), // already down
                at(9_500, ScreenEvent.USER_PRESENT), // after it
            ),
            litCounts = false,
        )
        assertEquals(
            listOf(ScreenPeriod(ScreenUse.IN_USE, 1_000, 5_000), ScreenPeriod(ScreenUse.DOWN, 5_000, 9_000)),
            periods,
        )
    }
}
