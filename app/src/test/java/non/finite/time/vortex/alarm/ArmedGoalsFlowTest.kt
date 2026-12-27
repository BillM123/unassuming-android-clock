package non.finite.time.vortex.alarm

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * When a goal alarm is armed, cancelled and re-armed — asserted on the flow, with no `AlarmManager`
 * anywhere near it.
 *
 * `GoalAlarmTest` already covers the arithmetic of *which instant*. What is checked here is the part
 * that has no visible symptom until someone is waiting on an alert that never comes: an alarm armed
 * against a stopwatch the database has not described yet, an alarm not re-armed after the one before
 * it fired, or an alarm rewritten sixty times by something that did not move it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArmedGoalsFlowTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var restored: MutableStateFlow<Boolean>
    private lateinit var goals: MutableStateFlow<Goals>
    private lateinit var nudges: MutableStateFlow<Int>
    private val id = StopwatchId.DEFAULT

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        restored = MutableStateFlow(true)
        goals = MutableStateFlow(Goals.of(10_000L))
        nudges = MutableStateFlow(0)
    }

    /** Collects everything the flow emits while [body] drives the engine, the clock and the settings. */
    private fun collecting(body: suspend () -> Unit): List<ArmedGoal?> {
        val seen = mutableListOf<ArmedGoal?>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch {
                armedGoals(restored, engine.states, goals, nudges, id, clock).toList(seen)
            }
            body()
            job.cancel()
        }
        return seen
    }

    @Test
    fun `nothing is armed until state has been read back from the database`() {
        restored.value = false

        val seen = collecting {
            engine.start(id)
            clock.advance(5_000)
        }

        // The failure this prevents is not a missing alarm but a wrong one: an unrestored engine puts
        // every stopwatch at zero, so a run already past its goal would arm for an instant in the
        // past, which AlarmManager fires immediately.
        assertTrue("expected no emissions before restore, got $seen", seen.isEmpty())
    }

    @Test
    fun `starting arms the first unreached goal`() {
        goals.value = Goals.of(5_000L, 9_000L)

        val seen = collecting { engine.start(id) }

        assertEquals(ArmedGoal(id, targetMs = 5_000L, atElapsedRt = 5_000L), seen.last())
    }

    @Test
    fun `pausing disarms and resuming re-arms at a recomputed instant`() {
        val seen = collecting {
            engine.start(id)
            clock.advance(4_000)
            engine.pause(id)
            clock.advance(60_000)
            engine.start(id)
        }

        assertNull("a paused stopwatch has nothing to wake for", seen[seen.size - 2])
        // Not 10_000: six seconds of the goal remain, and they are measured from the new segment's
        // start. Re-arming at the original instant would fire it 56 seconds early.
        assertEquals(ArmedGoal(id, targetMs = 10_000L, atElapsedRt = 70_000L), seen.last())
    }

    @Test
    fun `a lap does not rewrite the alarm`() {
        val seen = collecting {
            engine.start(id)
            clock.advance(1_000)
            engine.lap(id)
            clock.advance(1_000)
            engine.lap(id)
        }

        // A lap republishes the state without moving anything a goal depends on. Two binder calls per
        // lap is not a crisis, but an alarm rewritten by something that did not change it is a claim
        // the code should not be making.
        assertEquals(listOf(null, ArmedGoal(id, 10_000L, 10_000L)), seen)
    }

    @Test
    fun `reaching a goal arms the next one, and only the alarm can say so`() {
        goals.value = Goals.of(5_000L, 9_000L)

        val seen = collecting {
            engine.start(id)
            clock.advance(5_000)
            nudges.value++
        }

        // Three emissions, and the middle one is the point: crossing the 5-second target produced
        // nothing of its own. Elapsed time is derived rather than counted, so passing a goal mutates
        // nothing and publishes nothing — without the nudge the 9-second goal is never armed at all.
        assertEquals(
            listOf(null, ArmedGoal(id, 5_000L, 5_000L), ArmedGoal(id, 9_000L, 9_000L)),
            seen,
        )
    }

    @Test
    fun `a nudge re-arms even when the answer has not changed`() {
        val seen = collecting {
            engine.start(id)
            nudges.value++
        }

        // The exact-alarm permission granted mid-run: the instant did not move, only the app's
        // ability to hit it, so this emission is the whole mechanism for upgrading an inexact alarm.
        val armed = ArmedGoal(id, 10_000L, 10_000L)
        assertEquals(listOf(null, armed, armed), seen)
    }

    @Test
    fun `a goal added mid-run is armed without touching the stopwatch`() {
        goals.value = Goals.EMPTY

        val seen = collecting {
            engine.start(id)
            clock.advance(3_000)
            goals.value = Goals.of(10_000L)
        }

        assertTrue("no goals means nothing to wake for", seen.dropLast(1).all { it == null })
        assertEquals(ArmedGoal(id, targetMs = 10_000L, atElapsedRt = 10_000L), seen.last())
        assertTrue("setting a goal must not disturb the run", engine.stateOf(id).isRunning)
    }

    @Test
    fun `a goal deleted mid-run disarms`() {
        val seen = collecting {
            engine.start(id)
            goals.value = Goals.EMPTY
        }

        assertNull(seen.last())
    }

    @Test
    fun `nothing is armed past the last goal`() {
        goals.value = Goals.of(5_000L)

        val seen = collecting {
            engine.start(id)
            clock.advance(6_000)
            nudges.value++
        }

        // The stopwatch runs on — reaching a goal alerts and does nothing else (PLAN §13.1) — but
        // there is nothing left to wake for.
        assertNull(seen.last())
        assertTrue(engine.stateOf(id).isRunning)
    }

    @Test
    fun `a reset disarms, and starting again arms the first goal afresh`() {
        goals.value = Goals.of(5_000L, 9_000L)

        val seen = collecting {
            engine.start(id)
            clock.advance(6_000)
            engine.reset(id)
            engine.start(id)
        }

        // Reached is derived, so a reset un-reaches every goal with nothing to clear (§13.9a) — which
        // is why the first target is back rather than the one that was pending when the run ended.
        assertEquals(ArmedGoal(id, targetMs = 5_000L, atElapsedRt = 11_000L), seen.last())
        assertTrue("the reset itself must disarm", seen.any { it == null })
    }

    @Test
    fun `another stopwatch's run arms nothing here`() {
        val seen = collecting {
            engine.start(StopwatchId.PAIR_FIRST)
            clock.advance(20_000)
        }

        assertEquals(listOf(null), seen)
    }
}
