package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The dual stopwatch's notification rule (PLAN §12.4), asserted without a device.
 *
 * Driven through a real [DualStopwatch] for the reason [NotificationModelTest] gives: the states are
 * the ones the app can produce rather than ones someone imagined — and for a pair that matters more,
 * since §12.1 makes several otherwise-plausible states unreachable.
 */
class PairNotificationModelTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var pair: DualStopwatch

    private val first = StopwatchId.PAIR_FIRST
    private val second = StopwatchId.PAIR_SECOND

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        pair = DualStopwatch(engine, clock, first, second)
    }

    private fun model(
        hidden: Boolean = false,
        display: DualDisplay = DualDisplay.ACCUMULATED,
    ): NotificationModel? =
        pairNotificationModel(
            first = engine.stateOf(first),
            second = engine.stateOf(second),
            nowElapsedRt = clock.elapsedRealtimeMs(),
            nowWallMs = clock.wallClockMs(),
            hidden = hidden,
            display = display,
            heldBy = pair.heldBy,
        )

    @Test
    fun `an untouched pair shows nothing`() {
        assertNull(model())
    }

    @Test
    fun `a running pair is drawn by the chronometer, from the running member's origin`() {
        pair.start(first)
        clock.advance(30_000)

        val shown = model()
        assertTrue("expected PairRunning, got $shown", shown is NotificationModel.PairRunning)
        shown as NotificationModel.PairRunning

        // The origin is "when this member would have started had it never paused" — the same trick
        // the single stopwatch uses, applied to whichever member holds the baton.
        assertEquals(clock.wallClockMs() - 30_000L, shown.originWallMs)
        assertEquals(0L, shown.restingMs)
    }

    @Test
    fun `the resting member's value is the one written as text`() {
        pair.start(first)
        clock.advance(30_000)
        pair.swap()
        clock.advance(5_000)

        val shown = model() as NotificationModel.PairRunning

        // second is running now, so first is the number in the text and second is the one the system
        // is counting. Getting these the wrong way round would draw a frozen clock and a ticking
        // string, which is exactly the battery cost the chronometer exists to avoid.
        assertEquals(30_000L, shown.restingMs)
        assertEquals(clock.wallClockMs() - 5_000L, shown.originWallMs)
    }

    @Test
    fun `a pair notification always counts as running`() {
        pair.start(first)

        // There is no paused pair mid-session (§12.1), so a Pause-shaped button would never be right.
        assertTrue(model()!!.isRunning)
    }

    @Test
    fun `handing the baton over does not stop the notification`() {
        pair.start(first)
        clock.advance(1_000)
        repeat(4) {
            pair.swap()
            clock.advance(1_000)
            assertTrue(
                "the pair went quiet mid-session",
                model() is NotificationModel.PairRunning,
            )
        }
    }

    @Test
    fun `a reset takes the notification away`() {
        pair.start(first)
        clock.advance(10_000)

        pair.reset()

        assertNull(model())
    }

    @Test
    fun `an interrupted session falls back to the pair's total`() {
        // Only reachable through a reboot (§12.3): a session cannot otherwise have time on it with
        // neither member running. The swap button is what resumes from here.
        pair.start(first)
        clock.advance(30_000)
        pair.swap()
        clock.advance(20_000)
        engine.pause(second)

        val shown = model()
        assertEquals(NotificationModel.Paused(elapsedMs = 50_000L), shown)
    }

    // ---- Reset mode (PLAN §12.2). The shade has to quote the mode the user is in. ----

    @Test
    fun `reset mode counts the current stretch, not the running total`() {
        pair.start(first)
        clock.advance(30_000)
        pair.swap()
        clock.advance(5_000)
        pair.swap()
        clock.advance(7_000)

        val shown = model(display = DualDisplay.CURRENT_SEGMENT) as NotificationModel.PairRunning

        // first has 37s on it in total and 7s in this stretch. The chronometer counts up from the
        // origin handed to it, so an accumulated origin here is a shade counting 37s while the
        // screen counts 7 — the notification reporting a mode the user switched off.
        assertEquals(clock.wallClockMs() - 7_000L, shown.originWallMs)
        assertEquals(5_000L, shown.restingMs)
    }

    @Test
    fun `the same pair in accumulated mode quotes the totals instead`() {
        pair.start(first)
        clock.advance(30_000)
        pair.swap()
        clock.advance(5_000)
        pair.swap()
        clock.advance(7_000)

        val shown = model(display = DualDisplay.ACCUMULATED) as NotificationModel.PairRunning

        assertEquals(clock.wallClockMs() - 37_000L, shown.originWallMs)
        assertEquals(5_000L, shown.restingMs)
    }

    @Test
    fun `the resting value in reset mode is the stretch that member just finished`() {
        pair.start(first)
        clock.advance(30_000)
        pair.swap()
        clock.advance(4_000)
        pair.swap()
        clock.advance(9_000)
        pair.swap()
        clock.advance(1_000)

        val shown = model(display = DualDisplay.CURRENT_SEGMENT) as NotificationModel.PairRunning

        // first held the baton for 30s and then 9s; the 9 is the one that answers "how long was it
        // on this time". Its total of 39s is the other mode's number, and zero — what this used to
        // be before the engine kept the stretch — was nobody's.
        assertEquals(9_000L, shown.restingMs)
        assertEquals(clock.wallClockMs() - 1_000L, shown.originWallMs)
    }

    @Test
    fun `a pair that has only just started reads zero in both modes`() {
        pair.start(first)

        val reset = model(display = DualDisplay.CURRENT_SEGMENT) as NotificationModel.PairRunning
        val accumulated = model(display = DualDisplay.ACCUMULATED) as NotificationModel.PairRunning

        // Zero is the true answer here rather than a missing one, and §12.4's "running, always"
        // still holds: the notification appears at the instant of the start, at 00:00.
        assertEquals(clock.wallClockMs(), reset.originWallMs)
        assertEquals(0L, reset.restingMs)
        // The two *numbers* agree, which is what this test is about. The models themselves no longer
        // do: PairRunning carries the mode so the text can name the reading, so these two differ by
        // the word they would draw — "other at 0:00" against "other rested 0:00" — while agreeing on
        // every value. Comparing the whole object here would assert the wording never varies, which
        // is the opposite of what the field is for.
        assertEquals(accumulated.originWallMs, reset.originWallMs)
        assertEquals(accumulated.restingMs, reset.restingMs)
    }

    @Test
    fun `a reset takes the notification away in reset mode too`() {
        pair.start(first)
        clock.advance(10_000)
        pair.swap()
        clock.advance(10_000)

        pair.reset()

        // The stretch each member had just finished is gone with the run, so there is nothing left
        // for the pair to be showing. A stale stretch here would keep a dead notification alive.
        assertNull(model(display = DualDisplay.CURRENT_SEGMENT))
    }

    @Test
    fun `hiding it shows nothing, whatever the pair is doing`() {
        pair.start(first)
        clock.advance(10_000)

        assertNull(model(hidden = true))
    }

    // --- A paused pair (PLAN §13c.2) ----------------------------------------------------------

    @Test
    fun `a paused pair shows the pair's total in accumulated mode`() {
        pair.start(first)
        clock.advance(4_000)
        pair.swap()
        clock.advance(6_000)
        pair.pause()

        // Both members' totals, added. Under a mode where every member's number is a running total,
        // the sum is the pair's — which is what it has always claimed to be here.
        assertEquals(NotificationModel.Paused(elapsedMs = 10_000L), model())
    }

    @Test
    fun `a paused pair shows the stopped stretch in reset mode, not a sum of two`() {
        pair.start(first)
        clock.advance(4_000)
        pair.swap()
        clock.advance(6_000)
        pair.pause()

        // **The regression this test exists for.** Both members now carry a `lastSegmentMs`, so the
        // old summing branch would report 10s here — a stretch that has just finished added to one
        // that finished a handover ago, which measures nothing that happened. The answer reset mode
        // is asking for is the stretch the user just stopped: the second member's six seconds.
        assertEquals(
            NotificationModel.Paused(elapsedMs = 6_000L),
            model(display = DualDisplay.CURRENT_SEGMENT),
        )
    }

    @Test
    fun `a paused pair does not count while it is paused`() {
        pair.start(first)
        clock.advance(4_000)
        pair.pause()
        clock.advance(60_000)

        assertEquals(NotificationModel.Paused(elapsedMs = 4_000L), model())
    }

    @Test
    fun `resuming goes back to the running shape`() {
        pair.start(second)
        clock.advance(4_000)
        pair.pause()
        pair.resume()

        val resumed = model()
        assertTrue("expected the pair layout back, got $resumed", resumed is NotificationModel.PairRunning)
    }
}
