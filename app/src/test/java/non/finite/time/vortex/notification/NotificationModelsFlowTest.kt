package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * When the notification appears and disappears, asserted on the flow rather than on a device.
 *
 * The rules being checked here are the ones with no visible symptom until they are wrong in the
 * user's hands: a notification that never arrives after a process kill, or one that comes back
 * uninvited after being swiped away.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationModelsFlowTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var restored: MutableStateFlow<Boolean>
    private lateinit var hidden: MutableStateFlow<Boolean>
    private lateinit var obscured: MutableStateFlow<Boolean>
    private val id = StopwatchId.DEFAULT

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        restored = MutableStateFlow(true)
        hidden = MutableStateFlow(false)
        obscured = MutableStateFlow(false)
    }

    /** Collects everything the flow emits while [body] drives the engine. */
    private fun collecting(body: suspend () -> Unit): List<NotificationModel?> {
        val seen = mutableListOf<NotificationModel?>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch {
                notificationModels(restored, engine.states, hidden, obscured, id, clock)
                    .toList(seen)
            }
            body()
            job.cancel()
        }
        return seen
    }

    @Test
    fun `nothing is decided until state has been read back from the database`() {
        restored.value = false

        val seen = collecting {
            engine.start(id)
            clock.advance(5_000)
        }

        // The case this exists for: a service restarted after a process kill must not conclude from
        // an empty engine that there is nothing running and delete a live stopwatch's notification.
        assertTrue("expected no emissions before restore, got $seen", seen.isEmpty())
    }

    @Test
    fun `the first emission after restore reflects what was restored`() {
        restored.value = false
        engine.start(id)
        clock.advance(30_000)

        val seen = collecting { restored.value = true }

        assertEquals(1, seen.size)
        assertTrue(seen.single() is NotificationModel.Running)
    }

    @Test
    fun `a run emits once per gesture and not once per lap`() {
        val seen = collecting {
            engine.start(id)     // -> Running
            clock.advance(1_000)
            engine.lap(id)       // nothing: not drawn
            clock.advance(1_000)
            engine.lap(id)       // nothing
            engine.pause(id)     // -> Paused
            engine.reset(id)     // -> null
        }

        // The initial null is the fresh stopwatch before it was ever started.
        assertEquals(
            listOf(null, NotificationModel.Running(clock.wallClockMs() - 2_000), null),
            listOf(seen.first(), seen[1], seen.last()),
        )
        assertEquals(4, seen.size)
    }

    @Test
    fun `hiding removes the notification without touching the stopwatch`() {
        val afterHide = collecting {
            engine.start(id)
            clock.advance(4_000)
            hidden.value = true
        }

        assertEquals(null, afterHide.last())
        // The stopwatch is entirely unaffected — swipe is a display gesture, not a control.
        assertTrue(engine.stateOf(id).isRunning)
        assertEquals(4_000L, engine.elapsedMs(id))
    }

    @Test
    fun `un-hiding brings the same running notification back`() {
        val seen = collecting {
            engine.start(id)
            clock.advance(4_000)
            hidden.value = true
            clock.advance(60_000)
            hidden.value = false
        }

        val running = seen.last() as NotificationModel.Running
        // Not a fresh origin: the chronometer must resume counting from the true elapsed time, not
        // from the moment the notification came back.
        assertEquals(clock.wallClockMs() - 64_000, running.originWallMs)
    }

    @Test
    fun `hiding the time mid-run re-posts the notification without it`() {
        val seen = collecting {
            engine.start(id)
            clock.advance(4_000)
            obscured.value = true
        }

        // The setting is toggled in the app, and the shade has to follow — otherwise a user who
        // hides the clock is still showing it to anyone who pulls down from the lock screen.
        assertTrue(
            "expected the visible notification before the obscured one, got $seen",
            seen.any { it is NotificationModel.Running },
        )
        assertEquals(NotificationModel.RunningObscured, seen.last())
    }

    @Test
    fun `revealing the time mid-run restores the true origin`() {
        val seen = collecting {
            engine.start(id)
            obscured.value = true
            clock.advance(64_000)
            obscured.value = false
        }

        val running = seen.last() as NotificationModel.Running
        // The same trap as un-hiding: the time carried on while it was not being drawn, so the
        // chronometer has to come back at 1:04 rather than at zero.
        assertEquals(clock.wallClockMs() - 64_000, running.originWallMs)
    }
}
