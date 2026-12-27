package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.SessionSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountdownNotificationModelTest {

    private val clock = FakeTimeSource()
    private val engine = StopwatchEngine(clock)
    private val id = StopwatchId("countdown")
    private val duration = 60_000L

    private fun model(hidden: Boolean = false, obscured: Boolean = false) = countdownNotificationModel(
        state = engine.stateOf(id),
        plan = CountdownPlan(lengthMs = duration),
        nowElapsedRt = clock.elapsedRealtimeMs(),
        nowWallMs = clock.wallClockMs(),
        hidden = hidden,
        obscured = obscured,
    )

    @Test
    fun `a hidden countdown carries no finish time, and pausing reveals what is left`() {
        engine.start(id, SessionSource.TIMER)
        clock.advance(20_000L)
        assertEquals(NotificationModel.CountdownRunning(endsAtWallMs = 0L, obscured = true), model(obscured = true))
        engine.pause(id)
        assertEquals(NotificationModel.CountdownPaused(remainingMs = 40_000L), model(obscured = true))
    }

    @Test
    fun `idle shows nothing`() {
        assertNull(model())
    }

    @Test
    fun `running counts down to the instant it reaches zero, which does not move as time passes`() {
        engine.start(id, SessionSource.TIMER)
        clock.advance(20_000L)
        val end = clock.wallClockMs() + 40_000L
        assertEquals(NotificationModel.CountdownRunning(endsAtWallMs = end), model())
        clock.advance(5_000L)
        assertEquals(NotificationModel.CountdownRunning(endsAtWallMs = end), model())
    }

    @Test
    fun `paused shows what is left`() {
        engine.start(id, SessionSource.TIMER)
        clock.advance(15_000L)
        engine.pause(id)
        assertEquals(NotificationModel.CountdownPaused(remainingMs = 45_000L), model())
    }

    @Test
    fun `at zero the ongoing notification gives way to the alarm`() {
        engine.start(id, SessionSource.TIMER)
        clock.advance(duration)
        assertNull(model())
        clock.advance(10_000L)
        assertNull(model())
    }

    @Test
    fun `hidden shows nothing`() {
        engine.start(id, SessionSource.TIMER)
        assertNull(model(hidden = true))
    }
}
