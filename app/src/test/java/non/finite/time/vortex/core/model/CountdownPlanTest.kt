package non.finite.time.vortex.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountdownPlanTest {

    private val plan = CountdownPlan(lengthMs = 60_000L, addStepMs = 10_000L, ringForMs = 30_000L)

    @Test
    fun `it rings from zero until it gives up, and is finished from then on`() {
        assertFalse(plan.isFinished(59_999L))
        assertTrue(plan.isRinging(60_000L))
        assertTrue(plan.isRinging(89_999L))
        assertFalse(plan.isRinging(90_000L))
        assertTrue(plan.isFinished(90_000L))
    }

    @Test
    fun `alerting once it never rings, so there is nothing to give up`() {
        val once = plan.copy(ringsUntilStopped = false)
        assertFalse(once.isRinging(60_000L))
        assertNull(once.giveUpMs)
        assertEquals(Goals.of(60_000L), once.instants)
    }

    @Test
    fun `ringing for 0 goes on until stopped`() {
        assertTrue(plan.copy(ringForMs = 0L).isRinging(Long.MAX_VALUE))
    }

    @Test
    fun `time added counts from zero, or from now once past it`() {
        assertEquals(70_000L, plan.withTimeAdded(20_000L).targetMs)
        assertEquals(190_000L, plan.withTimeAdded(180_000L).targetMs)
        assertEquals(80_000L, plan.withTimeAdded(20_000L).withTimeAdded(20_000L).targetMs)
    }
}
