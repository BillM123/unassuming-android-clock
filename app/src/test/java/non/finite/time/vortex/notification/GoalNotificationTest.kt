package non.finite.time.vortex.notification

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a goal alert is allowed to say.
 *
 * Small, and here because this is where stage 5 meets stage 7: the alert is the loudest surface in
 * the app and the only one that arrives uninvited, so it is the worst place to leak a time the user
 * asked not to see.
 */
class GoalNotificationTest {

    @Test
    fun `the target is drawn coarsely, without hundredths`() {
        assertEquals("25:00", goalAlertTime(25 * 60_000L, obscured = false))
        assertEquals("1:30:00", goalAlertTime(90 * 60_000L, obscured = false))
    }

    @Test
    fun `a hidden clock hides the target too`() {
        assertEquals("??:??", goalAlertTime(25 * 60_000L, obscured = true))
    }

    @Test
    fun `the target is drawn, not the elapsed time`() {
        // Not an assertion about a value so much as about the signature: there is no elapsed
        // parameter to get wrong. A late alarm therefore announces the goal it was armed for rather
        // than whatever the clock had reached by the time it arrived.
        assertEquals("05:00", goalAlertTime(targetMs = 5 * 60_000L, obscured = false))
    }
}
