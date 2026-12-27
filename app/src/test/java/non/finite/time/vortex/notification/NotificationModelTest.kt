package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The notification's rules, asserted without a device.
 *
 * Driven through a real [StopwatchEngine] rather than hand-built states, so the cases are the ones the
 * app can actually produce — "just reset", "paused mid-run" — rather than states someone imagined.
 */
class NotificationModelTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private val id = StopwatchId.DEFAULT

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
    }

    private fun model(hidden: Boolean = false, obscured: Boolean = false): NotificationModel? =
        engine.stateOf(id).toNotificationModel(
            nowElapsedRt = clock.elapsedRealtimeMs(),
            nowWallMs = clock.wallClockMs(),
            hidden = hidden,
            obscured = obscured,
        )

    @Test
    fun `a fresh stopwatch shows nothing`() {
        assertNull(model())
    }

    @Test
    fun `a stopwatch shows a notification the instant it starts, at zero`() {
        engine.start(id)

        // The case that makes "running and non-zero" wrong: this is evaluated on state change, and
        // the state does not change again until the user presses something. Returning null here means
        // a stopwatch left running never gets a notification at all.
        assertTrue(model() is NotificationModel.Running)
    }

    @Test
    fun `a running stopwatch reports the instant it would have started`() {
        engine.start(id)
        clock.advance(5_000)

        val running = model() as NotificationModel.Running
        assertEquals(clock.wallClockMs() - 5_000, running.originWallMs)
    }

    @Test
    fun `the origin accounts for time spent paused rather than the real start`() {
        engine.start(id)
        clock.advance(3_000)
        engine.pause(id)
        clock.advance(60_000) // a minute of doing something else
        engine.start(id)
        clock.advance(2_000)

        // 5s on the clock, so the chronometer must count from 5s ago — not from 65s ago, when the
        // stopwatch was actually first started.
        val running = model() as NotificationModel.Running
        assertEquals(clock.wallClockMs() - 5_000, running.originWallMs)
    }

    @Test
    fun `a running model does not change as time passes`() {
        engine.start(id)
        clock.advance(1_000)
        val first = model()

        clock.advance(60_000)

        // The property the whole design rests on: nothing re-posts while a stopwatch runs, because
        // there is nothing to update. The system draws the digits from the unchanged origin.
        assertEquals(first, model())
    }

    @Test
    fun `pausing keeps the notification, with a static value`() {
        engine.start(id)
        clock.advance(7_500)
        engine.pause(id)

        // Not null: stopping the service on pause would destroy the notification holding the only
        // resume button, leaving a toggle that works in one direction.
        assertEquals(NotificationModel.Paused(7_500), model())
    }

    @Test
    fun `a paused model does not change as time passes`() {
        engine.start(id)
        clock.advance(7_500)
        engine.pause(id)
        val first = model()

        clock.advance(60_000)

        assertEquals(first, model())
    }

    @Test
    fun `resetting removes the notification`() {
        engine.start(id)
        clock.advance(12_000)
        engine.reset(id)

        assertNull(model())
    }

    @Test
    fun `laps do not change the notification`() {
        engine.start(id)
        clock.advance(1_000)
        val before = model()

        engine.lap(id)
        engine.lap(id)

        // Laps mutate the state but are not drawn here, so they collapse out and the service's
        // distinctUntilChanged never sees them. Otherwise every lap would rebuild the notification.
        assertEquals(before, model())
    }

    @Test
    fun `hidden beats everything`() {
        engine.start(id)
        clock.advance(9_000)
        assertNull(model(hidden = true))

        engine.pause(id)
        assertNull(model(hidden = true))
    }

    @Test
    fun `an obscured stopwatch carries no value at all`() {
        engine.start(id)
        clock.advance(9_000)

        // Not "a Running with a hidden field" — there is nothing in it to leak, and nothing for the
        // system chronometer to be handed (PLAN §11.2).
        assertEquals(NotificationModel.RunningObscured, model(obscured = true))
    }

    @Test
    fun `an obscured run is one notification, however long it lasts`() {
        engine.start(id)
        clock.advance(1_000)
        val early = model(obscured = true)

        clock.advance(3_600_000)

        // The point of the value-free shape: distinctUntilChanged collapses the entire run, so this
        // is posted once and never re-posted. Hiding the time is cheaper than showing it.
        assertEquals(early, model(obscured = true))
    }

    @Test
    fun `pause reveals the time even when obscured`() {
        engine.start(id)
        clock.advance(9_000)
        engine.pause(id)

        // §11.1: pressing pause is what "I want to know now" looks like, so it needs no separate
        // gesture — and the shade has to agree with the screen about that.
        assertEquals(NotificationModel.Paused(9_000L), model(obscured = true))
    }

    @Test
    fun `hidden still beats obscured`() {
        engine.start(id)
        clock.advance(9_000)

        // Two different wishes that happen to share a word: "do not show me this notification"
        // outranks "show it without the number".
        assertNull(model(hidden = true, obscured = true))
    }

    @Test
    fun `changing the wall clock moves the origin, and the measurement survives it`() {
        engine.start(id)
        clock.advance(10_000)
        val before = model() as NotificationModel.Running

        clock.skewWallClock(3_600_000) // an NTP correction, or the user editing the clock

        val after = model() as NotificationModel.Running
        // Documented, accepted tradeoff (PLAN §1.1): setWhen takes wall-clock time and there is no
        // alternative, so the notification's origin moves with the clock...
        assertEquals(before.originWallMs + 3_600_000, after.originWallMs)
        // ...while the value the app actually measures does not, because that is monotonic.
        assertEquals(10_000L, engine.elapsedMs(id))
    }
}
