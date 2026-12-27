package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GoalAlarmTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private val id = StopwatchId.DEFAULT

    private val goals = Goals.of(5_000, 10_000)

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
    }

    private fun alarm(goals: Goals = this.goals): Long? =
        engine.stateOf(id).nextGoalAlarmElapsedRt(goals, clock.elapsedRealtime)

    @Test
    fun `a paused stopwatch arms nothing`() {
        assertNull(alarm())

        engine.start(id)
        clock.advance(1_000)
        engine.pause(id)

        assertNull(alarm())
    }

    @Test
    fun `a running stopwatch arms at the first unreached target`() {
        clock.advance(70_000) // an arbitrary boot age, so the answer cannot be right by coincidence
        engine.start(id)
        clock.advance(1_000)

        // startedAtElapsedRt(70_000) + (5_000 - 0)
        assertEquals(75_000L, alarm())
    }

    @Test
    fun `resuming re-arms at a recomputed instant, not the original one`() {
        engine.start(id)
        clock.advance(2_000)
        engine.pause(id)
        clock.advance(600_000) // a long break; the goal must not fire early on the strength of it
        engine.start(id)

        // 2s is already banked, so the 5s goal is 3s away from the resume, not 5s from the start.
        assertEquals(clock.elapsedRealtime + 3_000, alarm())
    }

    @Test
    fun `a goal crossed within the current segment is not re-armed`() {
        engine.start(id)
        clock.advance(6_000)

        // The 5s goal has been reached mid-segment. Arming for it would give an instant in the past,
        // which AlarmManager fires at once — a second alert for a goal already announced.
        val armed = alarm()
        assertEquals(10_000L, armed)
        assertTrue("alarm must be in the future", armed!! > clock.elapsedRealtime)
    }

    @Test
    fun `nothing is armed past the last goal, and the stopwatch keeps running`() {
        engine.start(id)
        clock.advance(20_000)

        assertNull(alarm())
        assertTrue(engine.stateOf(id).isRunning)
        assertEquals(20_000L, engine.elapsedMs(id))
    }

    @Test
    fun `no goals means no alarm even while running`() {
        engine.start(id)
        clock.advance(5_000)

        assertNull(alarm(Goals.EMPTY))
    }

    @Test
    fun `a reset re-arms the first goal again`() {
        engine.start(id)
        clock.advance(12_000)
        assertNull(alarm())

        engine.reset(id)
        engine.start(id)

        // Nothing cleared a reached mark; elapsed went back to zero and the query answered again.
        assertEquals(clock.elapsedRealtime + 5_000, alarm())
    }

    @Test
    fun `editing the wall clock mid-run cannot move a goal`() {
        engine.start(id)
        clock.advance(1_000)
        val before = alarm()

        clock.skewWallClock(-3 * 60 * 60 * 1000L)

        // PLAN §13.3: the instant is elapsedRealtime throughout, so currentTimeMillis is not in it.
        assertEquals(before, alarm())
    }

    @Test
    fun `a goal on one stopwatch says nothing about another`() {
        engine.start(id)
        clock.advance(1_000)

        assertNull(engine.stateOf(StopwatchId.PAIR_FIRST).nextGoalAlarmElapsedRt(goals, clock.elapsedRealtime))
    }
}
