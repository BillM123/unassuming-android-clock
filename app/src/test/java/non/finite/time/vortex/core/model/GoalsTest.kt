package non.finite.time.vortex.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalsTest {

    @Test
    fun `targets come back ascending however they went in`() {
        assertEquals(listOf(1_000L, 5_000L, 9_000L), Goals.of(9_000, 1_000, 5_000).targetsMs)
    }

    @Test
    fun `a duplicate target is absorbed`() {
        assertEquals(listOf(5_000L), Goals.of(5_000, 5_000, 5_000).targetsMs)
    }

    @Test
    fun `non-positive targets are dropped rather than rejected`() {
        // Stored goals come back in through here, so one corrupt row costs one goal, not the app.
        assertEquals(listOf(3_000L), Goals.of(0, -1_000, 3_000).targetsMs)
    }

    @Test
    fun `a goal is reached at exactly its target`() {
        val goals = Goals.of(5_000)

        assertEquals(0, goals.reachedCountAt(4_999))
        assertEquals(1, goals.reachedCountAt(5_000))
        assertEquals(1, goals.reachedCountAt(5_001))
    }

    @Test
    fun `next unreached skips the one standing exactly at the boundary`() {
        val goals = Goals.of(5_000, 10_000)

        assertEquals(5_000L, goals.nextUnreachedAt(4_999))
        // Reached, not pending: the alert has already happened, so the next alarm is the later one.
        assertEquals(10_000L, goals.nextUnreachedAt(5_000))
        assertEquals(10_000L, goals.nextUnreachedAt(9_999))
    }

    @Test
    fun `past the last goal there is nothing left to arm`() {
        val goals = Goals.of(5_000, 10_000)

        assertNull(goals.nextUnreachedAt(10_000))
        assertNull(goals.nextUnreachedAt(600_000))
        // And the stopwatch is still perfectly valid up there — reaching a goal does not end a run.
        assertEquals(2, goals.reachedCountAt(600_000))
    }

    @Test
    fun `reached count is a prefix count`() {
        val goals = Goals.of(5_000, 10_000, 15_000)

        assertEquals(0, goals.reachedCountAt(0))
        assertEquals(1, goals.reachedCountAt(5_000))
        assertEquals(2, goals.reachedCountAt(14_999))
        assertEquals(3, goals.reachedCountAt(15_000))
    }

    @Test
    fun `last reached is the ring's lower bound`() {
        val goals = Goals.of(5_000, 10_000)

        assertNull(goals.lastReachedAt(4_999))
        assertEquals(5_000L, goals.lastReachedAt(7_000))
        assertEquals(10_000L, goals.lastReachedAt(12_000))
    }

    @Test
    fun `reached is derived, so a reset un-reaches everything`() {
        val goals = Goals.of(5_000)
        assertEquals(1, goals.reachedCountAt(6_000))

        // No mark to clear: a reset takes elapsed back to zero and the query answers differently.
        assertEquals(0, goals.reachedCountAt(0))
        assertEquals(5_000L, goals.nextUnreachedAt(0))
    }

    @Test
    fun `a crossing belongs to the segment that ended on it, and only that one`() {
        val goals = Goals.of(5_000, 10_000)

        // Ran 0 -> 5s, paused exactly on the goal, resumed and ran 5s -> 12s.
        assertEquals(listOf(5_000L), goals.crossedBetween(0, 5_000))
        assertEquals(listOf(10_000L), goals.crossedBetween(5_000, 12_000))
    }

    @Test
    fun `one long segment crosses several goals in order`() {
        assertEquals(
            listOf(5_000L, 10_000L, 15_000L),
            Goals.of(15_000, 5_000, 10_000).crossedBetween(0, 20_000),
        )
    }

    @Test
    fun `a segment that crosses nothing produces nothing`() {
        val goals = Goals.of(5_000, 10_000)

        assertEquals(emptyList<Long>(), goals.crossedBetween(6_000, 9_000))
        assertEquals(emptyList<Long>(), goals.crossedBetween(12_000, 30_000))
        // A zero-length segment: start and pause with nothing in between.
        assertEquals(emptyList<Long>(), goals.crossedBetween(5_000, 5_000))
    }

    @Test
    fun `an empty set answers every query without special-casing`() {
        assertTrue(Goals.EMPTY.isEmpty)
        assertNull(Goals.EMPTY.nextUnreachedAt(0))
        assertNull(Goals.EMPTY.lastReachedAt(999_999))
        assertEquals(0, Goals.EMPTY.reachedCountAt(999_999))
    }
}
