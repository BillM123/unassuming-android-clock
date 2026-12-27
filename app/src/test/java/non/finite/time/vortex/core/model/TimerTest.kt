package non.finite.time.vortex.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

// [s13]
class TimerTest {

    /**
     * The test that matters: the timers that already exist must own exactly the counters already in
     * the session log. If this fails, stage 13 has orphaned the user's history.
     */
    @Test
    fun `existing timers derive the counter ids already in the log`() {
        assertEquals(listOf(StopwatchId.DEFAULT), TimerKind.STOPWATCH.stopwatchIds(TimerId.DEFAULT))
        assertEquals(
            listOf(StopwatchId.PAIR_FIRST, StopwatchId.PAIR_SECOND),
            TimerKind.PAIR.stopwatchIds(TimerId.PAIR),
        )
    }

    @Test
    fun `a stopwatch owns one counter and a pair two, first then second`() {
        val id = TimerId("x")
        assertEquals(listOf(StopwatchId("x")), TimerKind.STOPWATCH.stopwatchIds(id))
        assertEquals(
            listOf(StopwatchId("x-first"), StopwatchId("x-second")),
            TimerKind.PAIR.stopwatchIds(id),
        )
    }

    @Test
    fun `fresh ids do not repeat`() {
        assertNotEquals(TimerId.random(), TimerId.random())
    }

    /** Step 2 stores the kind by name; a rename here is a migration, and this is what says so. */
    @Test
    fun `kind names are the persisted ones`() {
        assertEquals(listOf("STOPWATCH", "PAIR", "SCREEN", "CLOCK", "COUNTDOWN", "ALARM"), TimerKind.entries.map { it.name }) // [s8] [clock]
    }

    @Test
    fun `an alarm owns no counters`() {
        assertEquals(emptyList<StopwatchId>(), TimerKind.ALARM.stopwatchIds(TimerId("a")))
    }

    @Test
    fun `a countdown owns one counter, sharing its id, and is not a stopwatch to the user`() {
        assertEquals(listOf(StopwatchId("countdown")), TimerKind.COUNTDOWN.stopwatchIds(TimerId.COUNTDOWN))
        assertEquals(TimerFamily.COUNTDOWN, TimerKind.COUNTDOWN.family)
    }

    // [clock]
    @Test
    fun `the clock owns no counters`() {
        assertEquals(emptyList<StopwatchId>(), TimerKind.CLOCK.stopwatchIds(TimerId.CLOCK))
    }

    // [s8]
    @Test
    fun `the screen tracker is a dual, with its counters derived the way a pair's are`() {
        assertEquals(TimerFamily.DUAL, TimerKind.SCREEN.family)
        assertEquals(TimerFamily.DUAL, TimerKind.PAIR.family)
        assertEquals(TimerFamily.SINGLE, TimerKind.STOPWATCH.family)
        assertEquals(
            listOf(StopwatchId("screen-first"), StopwatchId("screen-second")),
            TimerKind.SCREEN.stopwatchIds(TimerId.SCREEN),
        )
    }
}
