package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TimersTest {

    private val clock = FakeTimeSource()
    private val timers = Timers(StopwatchEngine(clock), clock)

    @Test
    fun `the built-in timers exist before the registry is read`() {
        assertEquals(Timers.BuiltIns.map { it.first }.toSet(), timers.all.value.map { it.id }.toSet())
        assertEquals(listOf(StopwatchId.PAIR_FIRST, StopwatchId.PAIR_SECOND), timers[TimerId.PAIR]!!.counters)
    }

    @Test
    fun `a counter's timer is found through the registry`() {
        assertEquals(TimerId.PAIR, timers.ownerOf(StopwatchId.PAIR_SECOND)?.id)
        assertEquals(TimerId.DEFAULT, timers.ownerOf(StopwatchId.DEFAULT)?.id)
        assertEquals(TimerId.COUNTDOWN, timers.ownerOf(StopwatchId("countdown"))?.id)
        assertNull(timers.ownerOf(StopwatchId("nobody")))
    }

    @Test
    fun `a timer only the registry knows is made, and dropped when it is gone`() {
        val made = TimerId("made-by-user")
        timers.reconcile(Timers.BuiltIns + (made to TimerKind.PAIR))
        val pair = timers[made] as TimerRuntime.Dual
        assertEquals(listOf(StopwatchId("made-by-user-first"), StopwatchId("made-by-user-second")), pair.counters)

        timers.reconcile(Timers.BuiltIns)
        assertNull(timers[made])
    }

    @Test
    fun `a timer that stays keeps its runtime, so a pair holding the baton is not replaced`() {
        val before = timers.dual(TimerId.PAIR)
        timers.reconcile(Timers.BuiltIns + (TimerId("other") to TimerKind.STOPWATCH))
        assertSame(before, timers.dual(TimerId.PAIR))
    }

    @Test
    fun `timers are listed in the registry's order`() {
        val earlier = TimerId("earlier")
        timers.reconcile(listOf(earlier to TimerKind.STOPWATCH) + Timers.BuiltIns)
        assertEquals(earlier, timers.all.value.first { it.kind == TimerKind.STOPWATCH }.id)

        timers.reconcile(Timers.BuiltIns + (earlier to TimerKind.STOPWATCH))
        assertEquals(TimerId.DEFAULT, timers.all.value.first { it.kind == TimerKind.STOPWATCH }.id)
    }

    @Test
    fun `built-ins survive a registry that does not list them yet`() {
        // The tracker's row is only made when tracking is first offered.
        timers.reconcile(Timers.BuiltIns.filter { it.first != TimerId.SCREEN })
        assertTrue(timers[TimerId.SCREEN] is TimerRuntime.Dual)
    }

    // Unlisted for being deleted, not for being unmade yet: then it is not kept, and the first
    // stopwatch is the next one rather than the deleted original.
    @Test
    fun `a deleted built-in is not kept, and is read as gone only once the registry has been`() {
        val other = TimerId("other")
        assertFalse(timers.read.value)
        timers.reconcile(
            Timers.BuiltIns.filter { it.first != TimerId.DEFAULT } + (other to TimerKind.STOPWATCH),
            deleted = setOf(TimerId.DEFAULT),
        )
        assertTrue(timers.read.value)
        assertNull(timers[TimerId.DEFAULT])
        assertEquals(other, timers.all.value.first { it.kind == TimerKind.STOPWATCH }.id)
    }
}
