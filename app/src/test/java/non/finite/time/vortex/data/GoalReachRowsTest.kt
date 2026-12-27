package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.SessionEvent
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalReachRowsTest {

    private val goals = Goals.of(5 * 60_000, 10 * 60_000)

    private fun stopped(
        totalElapsedMs: Long,
        segmentDurationMs: Long,
        atWallClockMs: Long = WALL,
        runId: Long = 7L,
    ) = SessionEvent.Stopped(
        stopwatchId = StopwatchId.DEFAULT,
        atWallClockMs = atWallClockMs,
        segmentDurationMs = segmentDurationMs,
        totalElapsedMs = totalElapsedMs,
        runId = runId,
    )

    @Test
    fun `a segment logs the goals it passed through`() {
        // One unbroken stretch from 0 to 12 minutes: both goals crossed.
        val rows = goalReachRows(stopped(totalElapsedMs = 720_000, segmentDurationMs = 720_000), goals)

        assertEquals(listOf(300_000L, 600_000L), rows.map { it.targetMs })
    }

    @Test
    fun `a segment does not re-log a goal an earlier one already crossed`() {
        // Paused at 7 minutes (crossing the 5-minute goal), resumed, paused again at 8.
        val first = goalReachRows(stopped(totalElapsedMs = 420_000, segmentDurationMs = 420_000), goals)
        val second = goalReachRows(stopped(totalElapsedMs = 480_000, segmentDurationMs = 60_000), goals)

        assertEquals(listOf(300_000L), first.map { it.targetMs })
        assertEquals(emptyList<Long>(), second.map { it.targetMs })
    }

    @Test
    fun `the wall-clock label is worked back from the end of the segment`() {
        // Paused at 12 minutes elapsed. The 5-minute goal was passed 7 minutes before that pause.
        val rows = goalReachRows(stopped(totalElapsedMs = 720_000, segmentDurationMs = 720_000), goals)

        assertEquals(WALL - 420_000, rows.first().atWallMs)
        assertEquals(WALL - 120_000, rows.last().atWallMs)
    }

    @Test
    fun `a break between segments does not stretch the label`() {
        // 4 minutes, a long break, then 4 more — the 5-minute goal falls one minute into the second
        // segment, so its label is one minute after that segment started, not after the first.
        val rows = goalReachRows(
            stopped(totalElapsedMs = 480_000, segmentDurationMs = 240_000, atWallClockMs = WALL),
            goals,
        )

        assertEquals(1, rows.size)
        assertEquals(WALL - 180_000, rows.first().atWallMs)
    }

    @Test
    fun `the row is filed under the run the segment belonged to`() {
        val rows = goalReachRows(
            stopped(totalElapsedMs = 720_000, segmentDurationMs = 720_000, runId = 42L),
            goals,
        )

        assertTrue(rows.all { it.runId == 42L && it.stopwatchId == StopwatchId.DEFAULT.value })
    }

    @Test
    fun `no goals means no rows, and no work`() {
        assertEquals(
            emptyList<Long>(),
            goalReachRows(stopped(totalElapsedMs = 720_000, segmentDurationMs = 720_000), Goals.EMPTY)
                .map { it.targetMs },
        )
    }

    @Test
    fun `a goal set below where the run already is still logs, because the run did pass it`() {
        // PLAN §13.4 separates the fact from the announcement: no alarm could have fired for this
        // one, and the row is still correct — the stopwatch went past 5 minutes during the segment.
        val added = Goals.of(5 * 60_000)
        val rows = goalReachRows(stopped(totalElapsedMs = 720_000, segmentDurationMs = 720_000), added)

        assertEquals(listOf(300_000L), rows.map { it.targetMs })
    }

    private companion object {
        const val WALL = 1_700_000_000_000L
    }
}
