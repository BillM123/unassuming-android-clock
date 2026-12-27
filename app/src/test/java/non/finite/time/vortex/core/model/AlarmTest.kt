package non.finite.time.vortex.core.model

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmTest {

    private val london = ZoneId.of("Europe/London")

    /** 2026-03-02 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = 3, zone: ZoneId = london): Long =
        LocalDateTime.of(2026, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun alarm(
        hour: Int,
        minute: Int = 0,
        days: Set<DayOfWeek> = emptySet(),
        setAt: Long = at(2, 12),
        on: Boolean = true,
        id: String = "a",
    ) = Alarm(TimerId(id), hour, minute, days, on, setAtWallMs = setAt)

    @Test
    fun `a one-time alarm rings at the first time after it was set`() {
        assertEquals(at(2, 18), alarm(18).nextRingWallMs(at(2, 12), london))
        // Set at noon for 07:00: that is tomorrow's.
        assertEquals(at(3, 7), alarm(7).nextRingWallMs(at(2, 12), london))
    }

    @Test
    fun `a one-time alarm is spent once its ring has passed, missed or not`() {
        assertNull(alarm(18).nextRingWallMs(at(2, 18), london))
        // A day later its time comes round again, but it was for the day it was set for.
        assertNull(alarm(18).nextRingWallMs(at(3, 17), london))
    }

    @Test
    fun `switched on again it counts from then`() {
        assertEquals(at(4, 18), alarm(18, setAt = at(4, 9)).nextRingWallMs(at(4, 9), london))
    }

    @Test
    fun `a repeating alarm rings on its next day`() {
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        // Monday at noon: Monday's 07:00 is behind, so Wednesday's.
        assertEquals(at(4, 7), alarm(7, days = weekdays).nextRingWallMs(at(2, 12), london))
        // Wednesday after it: next Monday.
        assertEquals(at(9, 7), alarm(7, days = weekdays).nextRingWallMs(at(4, 7), london))
    }

    @Test
    fun `one day a week, and it is that day after the time, rings a week on`() {
        assertEquals(at(9, 7), alarm(7, days = setOf(DayOfWeek.MONDAY)).nextRingWallMs(at(2, 8), london))
    }

    @Test
    fun `an alarm that is off rings nowhere`() {
        assertNull(alarm(18, on = false).nextRingWallMs(at(2, 12), london))
        assertNull(alarm(7, days = DayOfWeek.entries.toSet(), on = false).nextRingWallMs(at(2, 12), london))
    }

    @Test
    fun `a time the clocks skip rings as they come out of the gap`() {
        // 2026-03-29, 01:00 GMT becomes 02:00 BST: 01:30 never happens, and 02:30 BST is the instant.
        val ring = alarm(1, 30, setAt = at(28, 12)).nextRingWallMs(at(28, 12), london)
        assertEquals(LocalDateTime.of(2026, 3, 29, 1, 30).toInstant(ZoneOffset.UTC).toEpochMilli(), ring)
    }

    @Test
    fun `a time the clocks pass twice rings once, at the first`() {
        // 2026-10-25, 02:00 BST becomes 01:00 GMT: 01:30 happens at 00:30 UTC and again at 01:30 UTC.
        val daily = alarm(1, 30, days = DayOfWeek.entries.toSet())
        val first = LocalDateTime.of(2026, 10, 25, 0, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(first, daily.nextRingWallMs(at(24, 12, month = 10), london))
        // After ringing at the first, the next is Monday's, not the repeat an hour on.
        assertEquals(at(26, 1, 30, month = 10), daily.nextRingWallMs(first, london))
    }

    @Test
    fun `the ring follows the zone the phone is in now`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val daily = alarm(7, days = DayOfWeek.entries.toSet())
        assertEquals(at(3, 7, zone = tokyo), daily.nextRingWallMs(at(2, 12, zone = tokyo), tokyo))
    }

    @Test
    fun `a snooze rings before the alarm's own next time`() {
        val snoozed = alarm(7, days = DayOfWeek.entries.toSet()).copy(snoozedUntilWallMs = at(3, 7, 10))
        assertEquals(at(3, 7, 10), snoozed.nextRingWallMs(at(3, 7), london))
        // Past it, the snooze is over and the alarm's own times are left.
        assertEquals(at(4, 7), snoozed.nextRingWallMs(at(3, 7, 10), london))
    }

    @Test
    fun `the next ring is the soonest, with every alarm set for that minute`() {
        val alarms = listOf(alarm(9, id = "late"), alarm(8, id = "early"), alarm(8, id = "also"), alarm(7, on = false, id = "off"))
        assertEquals(AlarmRing(at(3, 8), listOf(TimerId("early"), TimerId("also"))), nextRing(alarms, at(2, 23), london))
        assertNull(nextRing(emptyList(), at(2, 23), london))
    }

    @Test
    fun `what is due at a ring is what was armed for it`() {
        val alarms = listOf(alarm(8, id = "eight"), alarm(9, id = "nine"))
        assertEquals(listOf(TimerId("eight")), dueAt(alarms, at(3, 8), london))
        // Edited away since it was armed: nothing rings.
        assertEquals(emptyList<TimerId>(), dueAt(alarms, at(3, 8, 30), london))
    }

    @Test
    fun `skipping a repeat counts from it, so the next ring is the one after`() {
        val daily = alarm(7, days = DayOfWeek.entries.toSet())
        val skip = daily.skippingRing(at(3, 7), london)
        assertEquals(Skip.From(at(3, 7)), skip)
        val skipped = daily.copy(setAtWallMs = (skip as Skip.From).setAtWallMs)
        assertEquals(at(4, 7), skipped.nextRingWallMs(at(2, 22), london))
    }

    @Test
    fun `skipping a snooze drops only the snooze, and a one-time ring switches it off`() {
        val snoozed = alarm(7, days = DayOfWeek.entries.toSet()).copy(snoozedUntilWallMs = at(2, 12, 10))
        assertEquals(Skip.Snooze, snoozed.skippingRing(at(2, 12, 10), london))
        assertEquals(Skip.Off, alarm(18).skippingRing(at(2, 18), london))
        // Not its ring: nothing to skip.
        assertNull(alarm(18).skippingRing(at(2, 19), london))
    }
}
