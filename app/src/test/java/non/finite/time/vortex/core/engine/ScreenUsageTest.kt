package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ScreenUsageTest {

    private val zone = ZoneId.of("Europe/Athens")

    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun stretch(use: ScreenUse, from: String, minutes: Long) =
        UsageStretch(use, startWallMs = at(from), durationMs = minutes * MINUTE)

    private fun today(now: Long) = rangeOf(UsageSpan.TODAY, now, zone, DayOfWeek.MONDAY)
    private fun day(text: String) = today(at(text))

    @Test
    fun `a day runs from midnight to midnight`() {
        assertEquals(UsageRange(at("2026-11-14T00:00"), at("2026-11-15T00:00")), day("2026-11-14T13:30"))
        assertEquals(day("2026-11-14T13:30"), day("2026-11-14T00:00"))
    }

    @Test
    fun `a day the clocks change in is 23 or 25 hours long`() {
        val spring = day("2026-03-29T12:00")
        assertEquals(23 * HOUR, spring.toWallMs - spring.fromWallMs)
        val autumn = day("2026-10-25T12:00")
        assertEquals(25 * HOUR, autumn.toWallMs - autumn.fromWallMs)
    }

    @Test
    fun `each side is summed apart`() {
        val usage = screenUsage(
            listOf(
                stretch(ScreenUse.IN_USE, "2026-11-14T09:00", 10),
                stretch(ScreenUse.DOWN, "2026-11-14T09:10", 50),
                stretch(ScreenUse.IN_USE, "2026-11-14T10:00", 5),
            ),
            day("2026-11-14T12:00"),
        )
        assertEquals(ScreenUsage(onMs = 15 * MINUTE, offMs = 50 * MINUTE, turnedOn = 2), usage)
    }

    @Test
    fun `a stretch across midnight gives each day its own part`() {
        val late = listOf(stretch(ScreenUse.IN_USE, "2026-11-13T23:30", 60))
        assertEquals(30 * MINUTE, screenUsage(late, day("2026-11-13T12:00")).onMs)
        assertEquals(30 * MINUTE, screenUsage(late, day("2026-11-14T12:00")).onMs)
    }

    @Test
    fun `a use belongs to the day it began in`() {
        val late = listOf(stretch(ScreenUse.IN_USE, "2026-11-13T23:30", 60))
        assertEquals(1, screenUsage(late, day("2026-11-13T12:00")).turnedOn)
        assertEquals(0, screenUsage(late, day("2026-11-14T12:00")).turnedOn)
    }

    @Test
    fun `a stretch outside the range counts for nothing`() {
        val yesterday = listOf(
            stretch(ScreenUse.IN_USE, "2026-11-13T09:00", 10),
            stretch(ScreenUse.DOWN, "2026-11-13T09:10", 20),
        )
        assertEquals(ScreenUsage.NONE, screenUsage(yesterday, day("2026-11-14T12:00")))
    }

    @Test
    fun `stretches of use end to end are the screen coming on once`() {
        // Measured up to the process's death, rebuilt after it, live again.
        val usage = screenUsage(
            listOf(
                stretch(ScreenUse.IN_USE, "2026-11-14T09:00", 10),
                stretch(ScreenUse.IN_USE, "2026-11-14T09:10", 3),
                stretch(ScreenUse.IN_USE, "2026-11-14T09:13", 2),
            ),
            day("2026-11-14T12:00"),
        )
        assertEquals(ScreenUsage(onMs = 15 * MINUTE, offMs = 0L, turnedOn = 1), usage)
    }

    @Test
    fun `use again after time unaccounted for is the screen coming on again`() {
        // Tracking switched off for an hour between them: nothing measured, and not one use.
        val usage = screenUsage(
            listOf(
                stretch(ScreenUse.IN_USE, "2026-11-14T09:00", 10),
                stretch(ScreenUse.IN_USE, "2026-11-14T10:10", 5),
            ),
            day("2026-11-14T12:00"),
        )
        assertEquals(2, usage.turnedOn)
    }

    @Test
    fun `the order the stretches come in does not matter`() {
        val stretches = listOf(
            stretch(ScreenUse.IN_USE, "2026-11-14T09:10", 3),
            stretch(ScreenUse.DOWN, "2026-11-14T08:00", 60),
            stretch(ScreenUse.IN_USE, "2026-11-14T09:00", 10),
        )
        assertEquals(
            ScreenUsage(onMs = 13 * MINUTE, offMs = 60 * MINUTE, turnedOn = 1),
            screenUsage(stretches, day("2026-11-14T12:00")),
        )
    }

    @Test
    fun `the running stretch is placed back from now by its length`() {
        val running = StopwatchState(StopwatchId("screen-first"), startedAtElapsedRt = 1_000L)
        assertEquals(
            UsageStretch(ScreenUse.IN_USE, startWallMs = at("2026-11-14T09:00") - 4_000L, durationMs = 4_000L),
            running.liveStretch(ScreenUse.IN_USE, nowElapsedRt = 5_000L, nowWallMs = at("2026-11-14T09:00")),
        )
    }

    @Test
    fun `a stopwatch at rest has no running stretch`() {
        val resting = StopwatchState(StopwatchId("screen-second"), accumulatedMs = 9_000L)
        assertNull(resting.liveStretch(ScreenUse.DOWN, nowElapsedRt = 5_000L, nowWallMs = 0L))
    }

    @Test
    fun `a week begins on the viewer's first day`() {
        // 2026-11-14 is a Saturday.
        val now = at("2026-11-14T13:30")
        assertEquals(
            UsageRange(at("2026-11-09T00:00"), at("2026-11-16T00:00")),
            rangeOf(UsageSpan.WEEK, now, zone, DayOfWeek.MONDAY),
        )
        assertEquals(
            UsageRange(at("2026-11-08T00:00"), at("2026-11-15T00:00")),
            rangeOf(UsageSpan.WEEK, now, zone, DayOfWeek.SUNDAY),
        )
        assertEquals(
            UsageRange(at("2026-11-14T00:00"), at("2026-11-21T00:00")),
            rangeOf(UsageSpan.WEEK, now, zone, DayOfWeek.SATURDAY),
        )
    }

    @Test
    fun `a month runs from its first day to the next one's`() {
        assertEquals(
            UsageRange(at("2026-11-01T00:00"), at("2026-12-01T00:00")),
            rangeOf(UsageSpan.MONTH, at("2026-11-14T13:30"), zone, DayOfWeek.MONDAY),
        )
        assertEquals(
            UsageRange(at("2026-12-01T00:00"), at("2027-01-01T00:00")),
            rangeOf(UsageSpan.MONTH, at("2026-12-31T23:59"), zone, DayOfWeek.MONDAY),
        )
    }

    @Test
    fun `a week sums its days and counts each use once`() {
        val usage = screenUsage(
            listOf(
                stretch(ScreenUse.IN_USE, "2026-11-08T23:50", 20),
                stretch(ScreenUse.IN_USE, "2026-11-10T09:00", 10),
                stretch(ScreenUse.DOWN, "2026-11-10T09:10", 50),
                stretch(ScreenUse.IN_USE, "2026-11-13T10:00", 5),
            ),
            rangeOf(UsageSpan.WEEK, at("2026-11-14T13:30"), zone, DayOfWeek.MONDAY),
        )
        // Sunday's use gives the week its ten minutes past midnight, and is not the week's to count.
        assertEquals(ScreenUsage(onMs = 25 * MINUTE, offMs = 50 * MINUTE, turnedOn = 2), usage)
    }

    @Test
    fun `picked days are a range from the first one's midnight to past the last`() {
        val days = UsageDays(
            firstEpochDay = LocalDate.parse("2026-11-03").toEpochDay(),
            lastEpochDay = LocalDate.parse("2026-11-09").toEpochDay(),
        )
        val range = UsageRange(at("2026-11-03T00:00"), at("2026-11-10T00:00"))
        assertEquals(range, days.range(zone))
        assertEquals(range, rangeOf(UsageSpan.CUSTOM, at("2026-11-14T13:30"), zone, DayOfWeek.MONDAY, days))
        assertEquals(7, range.days)
    }

    @Test
    fun `a custom span with no days picked is today`() {
        val now = at("2026-11-14T13:30")
        assertEquals(today(now), rangeOf(UsageSpan.CUSTOM, now, zone, DayOfWeek.MONDAY))
    }

    @Test
    fun `a daily goal is as many times itself as the range has days`() {
        assertEquals(16 * HOUR, day("2026-11-14T12:00").goalOf(16 * HOUR))
        assertEquals(7 * 16 * HOUR, rangeOf(UsageSpan.WEEK, at("2026-11-14T12:00"), zone, DayOfWeek.MONDAY).goalOf(16 * HOUR))
        assertEquals(30 * 16 * HOUR, rangeOf(UsageSpan.MONTH, at("2026-11-14T12:00"), zone, DayOfWeek.MONDAY).goalOf(16 * HOUR))
        // A 23-hour day is one day, and its goal cannot be more than it holds.
        val spring = day("2026-03-29T12:00")
        assertEquals(1, spring.days)
        assertEquals(23 * HOUR, spring.goalOf(23 * HOUR + 30 * MINUTE))
    }

    @Test
    fun `a flipped week begins on the other of Sunday and Monday`() {
        assertEquals(DayOfWeek.SUNDAY, flippedWeekStart(DayOfWeek.MONDAY))
        assertEquals(DayOfWeek.MONDAY, flippedWeekStart(DayOfWeek.SUNDAY))
        assertEquals(DayOfWeek.MONDAY, flippedWeekStart(DayOfWeek.SATURDAY))
    }

    @Test
    fun `a share is a length against the whole range`() {
        val range = day("2026-11-14T12:00")
        assertEquals(0.25f, range.shareOf(6 * HOUR))
        assertEquals(1f, range.shareOf(30 * HOUR))
    }

    @Test
    fun `on pace is the goal's share of the time measured so far`() {
        val range = day("2026-11-14T12:00")
        val now = at("2026-11-14T06:00")
        // A 16h goal is two thirds of the day; six hours measured, four of them off, is two thirds.
        val even = range.offGoal(16 * HOUR, ScreenUsage(onMs = 2 * HOUR, offMs = 4 * HOUR, turnedOn = 3), now)
        assertEquals(true, even.onPace)
        assertEquals(false, even.adjusted)
        val behind = range.offGoal(16 * HOUR, ScreenUsage(onMs = 2 * HOUR + MINUTE, offMs = 4 * HOUR - MINUTE, turnedOn = 3), now)
        assertEquals(false, behind.onPace)
        // Nothing measured is nothing to judge.
        assertEquals(false, range.offGoal(16 * HOUR, ScreenUsage.NONE, range.fromWallMs).onPace)
    }

    @Test
    fun `untracked time moves the goal back by its share of the range`() {
        val range = day("2026-11-14T12:00")
        // Six hours lived, three measured: an eighth of the day untracked takes an eighth off.
        val gap = range.offGoal(16 * HOUR, ScreenUsage(onMs = HOUR, offMs = 2 * HOUR, turnedOn = 1), at("2026-11-14T06:00"))
        assertEquals(3 * HOUR, gap.untrackedMs)
        assertEquals(14 * HOUR, gap.ms)
        assertEquals(16 * HOUR, gap.setMs)
        assertEquals(true, gap.adjusted)
        // Under a minute is a restart, not a gap.
        val blip = range.offGoal(16 * HOUR, ScreenUsage(onMs = HOUR, offMs = 5 * HOUR - 30_000L, turnedOn = 1), at("2026-11-14T06:00"))
        assertEquals(0L, blip.untrackedMs)
        assertEquals(false, blip.adjusted)
    }

    @Test
    fun `at a range's end on pace and reaching the moved-back goal agree`() {
        val range = day("2026-11-14T12:00")
        val after = range.toWallMs + HOUR
        // Twenty hours measured, four untracked: the goal is 16h of 20/24, 13h 20m.
        val short = range.offGoal(16 * HOUR, ScreenUsage(onMs = 7 * HOUR, offMs = 13 * HOUR, turnedOn = 9), after)
        assertEquals(13 * HOUR + 20 * MINUTE, short.ms)
        assertEquals(false, short.onPace)
        val there = range.offGoal(16 * HOUR, ScreenUsage(onMs = 6 * HOUR + 40 * MINUTE, offMs = 13 * HOUR + 20 * MINUTE, turnedOn = 9), after)
        assertEquals(true, there.onPace)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
