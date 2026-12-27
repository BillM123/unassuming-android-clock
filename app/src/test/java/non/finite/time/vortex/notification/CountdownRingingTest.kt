package non.finite.time.vortex.notification

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class CountdownRingingTest {

    private val a = TimerId("a")
    private val b = TimerId("b")
    private val aCounter = StopwatchId("a-counter")
    private val bCounter = StopwatchId("b-counter")
    private val countdowns = listOf(a to aCounter, b to bCounter)

    /** Running since [startedAt], so at [NOW] it is [NOW] - [startedAt] in. */
    private fun running(id: StopwatchId, startedAt: Long) = StopwatchState(id, startedAtElapsedRt = startedAt)

    private val settings = Settings(durations = mapOf(a to MINUTE, b to MINUTE))

    @Test
    fun `short of zero, nothing rings`() {
        val states = mapOf(aCounter to running(aCounter, NOW - MINUTE + 1))
        assertEquals(emptyList<RingingCountdown>(), ringingCountdowns(countdowns, states, settings, NOW))
    }

    @Test
    fun `at zero it rings, and the one that got there last comes first`() {
        val states = mapOf(
            aCounter to running(aCounter, NOW - MINUTE - 30_000),
            bCounter to running(bCounter, NOW - MINUTE - 5_000),
        )
        assertEquals(listOf(b, a), ringingCountdowns(countdowns, states, settings, NOW).map { it.timer })
    }

    @Test
    fun `alerting once, reset, or given up, it does not ring`() {
        val states = mapOf(aCounter to running(aCounter, NOW - 2 * MINUTE))
        assertEquals(emptyList<RingingCountdown>(), ringingCountdowns(countdowns, states, settings.copy(singleAlertIds = setOf(a)), NOW))
        assertEquals(emptyList<RingingCountdown>(), ringingCountdowns(countdowns, mapOf(aCounter to StopwatchState(aCounter)), settings, NOW))
        // Rings for a minute past zero, and it is two minutes in.
        assertEquals(emptyList<RingingCountdown>(), ringingCountdowns(countdowns, states, settings.copy(ringForMs = MINUTE), NOW))
    }

    @Test
    fun `time added past where it is takes it off zero`() {
        val states = mapOf(aCounter to running(aCounter, NOW - 2 * MINUTE))
        val extended = settings.copy(extras = mapOf(a to 2 * MINUTE))
        assertEquals(emptyList<RingingCountdown>(), ringingCountdowns(countdowns, states, extended, NOW))
    }

    private companion object {
        const val MINUTE = 60_000L
        const val NOW = 10_000_000L
    }
}
