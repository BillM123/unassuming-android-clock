package non.finite.time.vortex.ui.alarm

import java.util.Locale
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.TimerId
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmTextTest {

    private fun ms(days: Long = 0, hours: Long = 0, minutes: Long = 0, seconds: Long = 0, millis: Long = 0): Long =
        (((days * 24 + hours) * 60 + minutes) * 60 + seconds) * 1_000L + millis

    private fun alarm(hour: Int, minute: Int = 0) = Alarm(TimerId("a"), hour, minute, setAtWallMs = 0L)

    @Test
    fun `a minute exactly is a minute, and under one says so`() {
        assertEquals(Until.Minutes(1), untilOf(ms(minutes = 1)))
        assertEquals(Until.UnderAMinute, untilOf(ms(seconds = 20)))
        assertEquals(Until.UnderAMinute, untilOf(1L))
        // The ring's own instant, before the next reading has moved on from it.
        assertEquals(Until.UnderAMinute, untilOf(0L))
    }

    @Test
    fun `minutes alone under an hour`() {
        assertEquals(Until.Minutes(2), untilOf(ms(minutes = 2)))
        assertEquals(Until.Minutes(25), untilOf(ms(minutes = 25)))
        assertEquals(Until.Minutes(59), untilOf(ms(minutes = 59)))
    }

    @Test
    fun `a part of a minute counts as a whole one`() {
        // The ring is on the minute and now is not: 24 min 1 s away reads 25, never 24.
        assertEquals(Until.Minutes(25), untilOf(ms(minutes = 24, seconds = 1)))
        assertEquals(Until.Minutes(25), untilOf(ms(minutes = 24, millis = 1)))
        assertEquals(Until.Minutes(2), untilOf(ms(minutes = 1, millis = 1)))
    }

    @Test
    fun `whole hours leave the minutes out`() {
        assertEquals(Until.Hours(1, 0), untilOf(ms(hours = 1)))
        assertEquals(Until.Hours(7, 0), untilOf(ms(hours = 7)))
    }

    @Test
    fun `hours and minutes`() {
        assertEquals(Until.Hours(7, 15), untilOf(ms(hours = 7, minutes = 15)))
        assertEquals(Until.Hours(1, 1), untilOf(ms(hours = 1, minutes = 1)))
        assertEquals(Until.Hours(23, 59), untilOf(ms(hours = 23, minutes = 59)))
    }

    @Test
    fun `rounding up carries into the hour`() {
        assertEquals(Until.Hours(1, 0), untilOf(ms(minutes = 59, seconds = 30)))
        assertEquals(Until.Hours(7, 0), untilOf(ms(hours = 6, minutes = 59, millis = 1)))
    }

    @Test
    fun `a day or more counts days`() {
        assertEquals(Until.Days(1, 0), untilOf(ms(days = 1)))
        assertEquals(Until.Days(2, 0), untilOf(ms(days = 2)))
        assertEquals(Until.Days(2, 3), untilOf(ms(days = 2, hours = 3)))
        assertEquals(Until.Days(6, 23), untilOf(ms(days = 6, hours = 23)))
    }

    @Test
    fun `a day or more drops the minutes`() {
        assertEquals(Until.Days(1, 0), untilOf(ms(days = 1, minutes = 30)))
        assertEquals(Until.Days(2, 3), untilOf(ms(days = 2, hours = 3, minutes = 45)))
    }

    @Test
    fun `rounding up carries into the day`() {
        assertEquals(Until.Days(1, 0), untilOf(ms(hours = 23, minutes = 59, seconds = 1)))
    }

    @Test
    fun `no alarm is dashes in the clock's shape`() {
        assertEquals("--:--" to null, alarmTimeText(null, twentyFour = true, Locale.US))
        assertEquals("-:--" to null, alarmTimeText(null, twentyFour = false, Locale.US))
    }

    @Test
    fun `a 24-hour clock pads the hour and has no marker`() {
        assertEquals("07:05" to null, alarmTimeText(alarm(7, 5), twentyFour = true, Locale.US))
        assertEquals("13:30" to null, alarmTimeText(alarm(13, 30), twentyFour = true, Locale.US))
        assertEquals("00:00" to null, alarmTimeText(alarm(0), twentyFour = true, Locale.US))
        assertEquals("23:59" to null, alarmTimeText(alarm(23, 59), twentyFour = true, Locale.US))
    }

    @Test
    fun `a 12-hour clock leaves the hour unpadded and carries its marker`() {
        assertEquals("7:05" to "AM", alarmTimeText(alarm(7, 5), twentyFour = false, Locale.US))
        assertEquals("1:30" to "PM", alarmTimeText(alarm(13, 30), twentyFour = false, Locale.US))
        assertEquals("11:59" to "PM", alarmTimeText(alarm(23, 59), twentyFour = false, Locale.US))
    }

    @Test
    fun `midnight and noon are twelve under a 12-hour clock`() {
        assertEquals("12:05" to "AM", alarmTimeText(alarm(0, 5), twentyFour = false, Locale.US))
        assertEquals("12:00" to "PM", alarmTimeText(alarm(12), twentyFour = false, Locale.US))
    }
}
