package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The encoding goals take to disk. Preferences has no map type, so the map is flattened to a set of
 * `id/targetMs` strings; these assert it survives the trip.
 */
class SettingsGoalsTest {

    private val id = StopwatchId.DEFAULT
    private val other = StopwatchId.PAIR_FIRST

    @Test
    fun `a map of goals round-trips`() {
        val goals = mapOf(
            id to Goals.of(300_000, 600_000),
            other to Goals.of(60_000),
        )

        assertEquals(goals, decodeGoals(encodeGoals(goals)))
    }

    @Test
    fun `one entry per goal, not per stopwatch`() {
        val encoded = encodeGoals(mapOf(id to Goals.of(300_000, 600_000)))

        assertEquals(setOf("default/300000", "default/600000"), encoded)
    }

    @Test
    fun `an id containing the separator survives, because the split is at the last one`() {
        // Stage 6 may well derive ids from category names, which are the user's text.
        val awkward = StopwatchId("work/deep focus")
        val goals = mapOf(awkward to Goals.of(1_500_000))

        assertEquals(goals, decodeGoals(encodeGoals(goals)))
    }

    @Test
    fun `an unparseable entry costs one goal, not the settings`() {
        val decoded = decodeGoals(
            setOf("default/300000", "default/not-a-number", "no-separator", "/900000", "default/600000"),
        )

        assertEquals(mapOf(id to Goals.of(300_000, 600_000)), decoded)
    }

    @Test
    fun `a stopwatch whose goals all fail to parse is absent rather than empty`() {
        val decoded = decodeGoals(setOf("default/nope"))

        assertTrue(decoded.isEmpty())
    }

    @Test
    fun `decoding restores the sort, whatever order the set came back in`() {
        // A Preferences string set has no order, so this is the real arrival condition.
        val decoded = decodeGoals(setOf("default/600000", "default/60000", "default/300000"))

        assertEquals(listOf(60_000L, 300_000L, 600_000L), decoded.getValue(id).targetsMs)
    }

    @Test
    fun `no goals encodes to nothing`() {
        assertTrue(encodeGoals(emptyMap()).isEmpty())
        assertTrue(decodeGoals(emptySet()).isEmpty())
    }
}
