package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * When the *pair's* notification is re-posted, asserted on the flow rather than on a device.
 *
 * [NotificationModelsFlowTest] is the same shape for the single stopwatch; this exists separately
 * because the thing worth asserting here is different. The pair's notification is driven by a second
 * input that is not the stopwatch state at all — the display mode (PLAN §12.2) — and a mode change is
 * therefore the one update the shade can miss entirely while the screen shows it happening.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PairNotificationFlowTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var pair: DualStopwatch
    private lateinit var restored: MutableStateFlow<Boolean>
    private lateinit var suppressed: MutableStateFlow<Boolean>
    private lateinit var display: MutableStateFlow<DualDisplay>

    private val first = StopwatchId.PAIR_FIRST
    private val second = StopwatchId.PAIR_SECOND

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        pair = DualStopwatch(engine, clock, first, second)
        restored = MutableStateFlow(true)
        suppressed = MutableStateFlow(false)
        display = MutableStateFlow(DualDisplay.ACCUMULATED)
    }

    /** Collects everything the flow emits while [body] drives the pair. */
    private fun collecting(body: suspend () -> Unit): List<NotificationModel?> {
        val seen = mutableListOf<NotificationModel?>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch {
                pairNotificationModels(
                    restored = restored,
                    states = engine.states,
                    suppressed = suppressed,
                    display = display,
                    first = first,
                    second = second,
                    timeSource = clock,
                ).toList(seen)
            }
            body()
            job.cancel()
        }
        return seen
    }

    @Test
    fun `switching into reset mode mid-session re-posts with the stretch`() {
        val seen = collecting {
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
            clock.advance(7_000)
            display.value = DualDisplay.CURRENT_SEGMENT
        }

        // The reported bug, as a flow: nothing about the pair's *state* changes when the user presses
        // the mode button, so without the mode as an input here the shade simply kept the running
        // totals it had last posted — the notification showing the pair as if reset mode were off.
        val last = seen.last() as NotificationModel.PairRunning
        assertEquals(clock.wallClockMs() - 7_000L, last.originWallMs)
        assertEquals(30_000L, last.restingMs)
    }

    @Test
    fun `switching back out of reset mode re-posts with the totals`() {
        val seen = collecting {
            display.value = DualDisplay.CURRENT_SEGMENT
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
            clock.advance(7_000)
            display.value = DualDisplay.ACCUMULATED
        }

        val last = seen.last() as NotificationModel.PairRunning
        assertEquals(clock.wallClockMs() - 7_000L, last.originWallMs)
        assertEquals(30_000L, last.restingMs)
    }

    @Test
    fun `flipping the mode and back lands on exactly the notification it started from`() {
        lateinit var afterFirstSwap: NotificationModel

        val seen = collecting {
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
            clock.advance(7_000)
            // The clock is still while the user pokes the button, which is what makes this an
            // equality check rather than an approximation: the pair has not moved, so the model it
            // comes back to has to be the one it left.
            afterFirstSwap = requireNotNull(
                pairNotificationModel(
                    first = engine.stateOf(first),
                    second = engine.stateOf(second),
                    nowElapsedRt = clock.elapsedRealtimeMs(),
                    nowWallMs = clock.wallClockMs(),
                    display = DualDisplay.ACCUMULATED,
                ),
            )
            display.value = DualDisplay.CURRENT_SEGMENT
            display.value = DualDisplay.ACCUMULATED
        }

        assertEquals(afterFirstSwap, seen.last())
    }

    @Test
    fun `a mode change while nothing is running posts nothing`() {
        val seen = collecting {
            display.value = DualDisplay.CURRENT_SEGMENT
            display.value = DualDisplay.ACCUMULATED
        }

        // distinctUntilChanged still earns its keep: an idle pair is null in both modes, so poking
        // the button on a screen with nothing on it does not wake the service up.
        assertEquals(listOf<NotificationModel?>(null), seen)
    }

    @Test
    fun `a handover in reset mode re-posts once, with both numbers reset`() {
        val seen = collecting {
            display.value = DualDisplay.CURRENT_SEGMENT
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
        }

        val last = seen.last() as NotificationModel.PairRunning
        // The incoming member starts its stretch at zero and the outgoing one freezes at what it
        // just ran, which is the pair of numbers reset mode exists to show.
        assertEquals(clock.wallClockMs(), last.originWallMs)
        assertEquals(30_000L, last.restingMs)
        // "re-posts once" is in the name and was never checked, which is how the handover flicker
        // survived a green suite (PLAN §12.13). The count is the assertion: null at rest, the first
        // start, the handover. A fourth emission here is the intermediate one the shade was drawing.
        assertEquals("expected one post per handover, got $seen", 3, seen.size)
    }

    @Test
    fun `a handover never posts the single stopwatch's paused shape`() {
        val seen = collecting {
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
            clock.advance(9_000)
            pair.swap()
            clock.advance(4_000)
            display.value = DualDisplay.CURRENT_SEGMENT
            pair.swap()
        }

        // The flicker itself, as an assertion rather than as a stopwatch held next to a phone. A pair
        // between the first start and the reset always has exactly one member running (§12.1), so
        // Paused is a shape it can only reach through a reboot — and an observer that sees it here is
        // seeing the instant between DualStopwatch.start's pause and its start. Checked in both modes
        // because the fault was never mode-specific; only the numbers it drew were.
        assertTrue(
            "no handover may post Paused, got $seen",
            seen.none { it is NotificationModel.Paused },
        )
    }

    @Test
    fun `a pair reset takes the notification away without posting on the way out`() {
        val seen = collecting {
            pair.start(first)
            clock.advance(30_000)
            pair.swap()
            clock.advance(9_000)
            pair.reset()
        }

        // The same fault at the other end, and the reason DualStopwatch.reset is batched too:
        // resetting the members one at a time leaves the first at zero while the second still holds
        // its time, so the pair reads as paused-with-time and the shade posts a notification on its
        // way to having none.
        assertTrue(
            "a reset may not post Paused on its way out, got $seen",
            seen.none { it is NotificationModel.Paused },
        )
        assertEquals(null, seen.last())
    }

    @Test
    fun `nothing is decided until state has been read back from the database`() {
        restored.value = false

        val seen = collecting {
            pair.start(first)
            clock.advance(5_000)
            display.value = DualDisplay.CURRENT_SEGMENT
        }

        // The restore gate holds for the mode too: a service restarted after a process kill must not
        // conclude from an empty engine that the pair has nothing to show (§12.10).
        assertTrue("expected no emissions before restore, got $seen", seen.isEmpty())
    }
}
