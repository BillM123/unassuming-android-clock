package non.finite.time.vortex.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ring, as arithmetic (PLAN §13b.1).
 *
 * Worth testing rather than eyeballing because the two behaviours the ring has — a jumping sweep
 * before the last goal, a drifting one after it — are supposed to be *the same expression*. A
 * regression here looks like a ring that is subtly wrong for minutes at a time rather than one that
 * is obviously broken.
 */
class GoalProgressTest {

    private val minute = 60_000L

    private fun ring(goals: Goals, elapsedMs: Long) = goals.progressAt(elapsedMs)

    @Test
    fun `no goals means no ring`() {
        // The one real special case: the formula would give a permanently full ring meaning nothing.
        assertNull(ring(Goals.EMPTY, 0L))
        assertNull(ring(Goals.EMPTY, 90 * minute))
    }

    // The clock shows the ring by whether there are goals, without asking the time.
    @Test
    fun `with goals there is a ring at every moment`() {
        val goals = Goals.of(60_000L, 300_000L)
        listOf(-1L, 0L, 1L, 59_999L, 60_000L, 300_000L, 9_000_000L).forEach { elapsed ->
            assertTrue("$elapsed", ring(goals, elapsed) != null)
        }
    }

    @Test
    fun `the sweep is the next goal, and fills toward it`() {
        val goals = Goals.of(5 * minute, 10 * minute)

        assertEquals(0f, ring(goals, 0L)!!.filled, 0.001f)
        assertEquals(0.5f, ring(goals, (2.5 * minute).toLong())!!.filled, 0.001f)
        assertEquals(0.998f, ring(goals, 5 * minute - 1_000)!!.filled, 0.01f)
    }

    @Test
    fun `nothing is reached-coloured before the first goal`() {
        val goals = Goals.of(5 * minute, 10 * minute)

        assertEquals(0f, ring(goals, 4 * minute)!!.reachedSplit, 0.001f)
    }

    @Test
    fun `reaching a goal rebases the sweep and puts the split at the old target`() {
        val goals = Goals.of(5 * minute, 10 * minute)
        val at = ring(goals, 5 * minute)!!

        // The scroll-back §13b.1 describes: the sweep becomes 10 minutes, so the ring that was full
        // is now half full — and all of what remains is reached-coloured.
        assertEquals(0.5f, at.filled, 0.001f)
        assertEquals(0.5f, at.reachedSplit, 0.001f)
    }

    @Test
    fun `past the last goal the ring is full forever and the split drifts`() {
        val goals = Goals.of(10 * minute)

        // `filled` is elapsed/elapsed. There is no "after the last goal" mode; this is the same
        // expression with the sweep having become a clock rather than a constant.
        assertEquals(1f, ring(goals, 10 * minute)!!.filled, 0.001f)
        assertEquals(1f, ring(goals, 40 * minute)!!.filled, 0.001f)

        assertEquals(1f, ring(goals, 10 * minute)!!.reachedSplit, 0.001f)
        assertEquals(0.5f, ring(goals, 20 * minute)!!.reachedSplit, 0.001f)
        assertEquals(0.25f, ring(goals, 40 * minute)!!.reachedSplit, 0.001f)
    }

    @Test
    fun `the reached colour approaches zero without ever arriving`() {
        val goals = Goals.of(minute)
        val afterADay = ring(goals, 24 * 60 * minute)!!

        // A hyperbola, not a decay. However long the run goes on there is always some arc saying a
        // goal was met, which is the property that lets the "after the last goal" case share the
        // formula instead of needing a renderer of its own.
        assertTrue("expected a positive split, got ${afterADay.reachedSplit}", afterADay.reachedSplit > 0f)
        assertTrue(afterADay.reachedSplit < 0.001f)
    }

    @Test
    fun `earlier reaches are marked relative to the last one`() {
        val goals = Goals.of(5 * minute, 10 * minute, 15 * minute)
        val at = ring(goals, 12 * minute)!!

        // Relative to the split rather than to the sweep, so the marks ride the same animation the
        // split does instead of jumping while the arc glides. 5 minutes is half of the 10 the split
        // sits at; multiplied out at draw time that is 5/15 of the sweep, which is where it belongs.
        assertEquals(listOf(0.5f), at.reachedMarkRatios)
        assertEquals(10f / 15f, at.reachedSplit, 0.001f)
        assertEquals(5f / 15f, at.reachedSplit * at.reachedMarkRatios.single(), 0.001f)
    }

    @Test
    fun `the most recent reach gets no mark of its own`() {
        val goals = Goals.of(5 * minute, 10 * minute)

        // It is the colour boundary already; a tick there would draw the same fact twice.
        assertEquals(emptyList<Float>(), ring(goals, 6 * minute)!!.reachedMarkRatios)
        assertEquals(listOf(0.5f), ring(goals, 11 * minute)!!.reachedMarkRatios)
    }

    @Test
    fun `a reset takes the ring back to empty with nothing to clear`() {
        val goals = Goals.of(5 * minute, 10 * minute)
        val afterReset = ring(goals, 0L)!!

        // Reached is derived (§13.9a), so this needs no un-marking step — it is the same call with a
        // smaller number.
        assertEquals(0f, afterReset.filled, 0.001f)
        assertEquals(0f, afterReset.reachedSplit, 0.001f)
        assertEquals(emptyList<Float>(), afterReset.reachedMarkRatios)
    }

    @Test
    fun `the split never runs ahead of the fill`() {
        val goals = Goals.of(minute, 2 * minute, 3 * minute)

        // Cheap invariant, and the one that would show up as a reached arc sticking out past the end
        // of the ring if the two ever disagreed about the sweep.
        for (second in 0..250) {
            val at = ring(goals, second * 1_000L)!!
            assertTrue(
                "split ${at.reachedSplit} > filled ${at.filled} at ${second}s",
                at.reachedSplit <= at.filled + 0.0001f,
            )
        }
    }
}
