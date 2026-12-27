package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.DefaultAlarmNoticeMs
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.AlarmGroupEntity
import non.finite.time.vortex.data.db.TimerEntity
import java.time.DayOfWeek
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PLAN §22: what a group shares is read from the group, and what is a member's own from the member. */
class AlarmGroupsTest {
    private fun timer(id: String, position: Int, name: String? = null) =
        TimerEntity(id, "ALARM", name = name, position = position, createdAtWallMs = 0)

    private fun alarm(id: String, group: String? = null, enabled: Boolean = true, look: String? = null) = AlarmEntity(
        id, hour = 6, minute = 30, days = 0, enabled = enabled, setAtWallMs = 1, ringtone = "own-$id",
        snoozedUntilWallMs = null, vibrate = false, ringLook = look, noticeMs = 5, groupId = group,
    )

    private fun group(id: String, enabled: Boolean = true, name: String? = "Morning") = AlarmGroupEntity(
        id, name, hour = 7, minute = 0, days = 0b11111, enabled = enabled, setAtWallMs = 99, vibrate = true,
        noticeMs = null, mathOn = true, mathDigits = 3, mathCount = 2, mathOperations = 1,
    )

    @Test
    fun `a member reads what the group shares and keeps its own costume`() {
        val settings = Settings().withTimers(
            listOf(timer("a", 0)),
            emptyList(),
            listOf(alarm("a", group = "g", look = "pulse")),
            listOf(group("g")),
        )
        val a = settings.alarms.single()
        assertEquals(7, a.hour)
        assertEquals(0, a.minute)
        assertEquals(DayOfWeek.entries.take(5).toSet(), a.days)
        assertEquals(99L, a.setAtWallMs)
        assertTrue(a.vibrate)
        assertEquals(DefaultAlarmNoticeMs, a.noticeMs)
        assertEquals(3, a.math.digits)
        assertTrue(a.math.on)
        assertEquals("own-a", a.ringtone)
        assertEquals("pulse", a.ringLook)
        assertEquals("g", a.group)
    }

    @Test
    fun `a member rings only with both switches on, and keeps its own under a group switched off`() {
        val settings = Settings().withTimers(
            listOf(timer("a", 0), timer("b", 1)),
            emptyList(),
            listOf(alarm("a", group = "g"), alarm("b", group = "g", enabled = false)),
            listOf(group("g", enabled = false)),
        )
        val (a, b) = settings.alarms
        assertFalse(a.on)
        assertTrue(a.ownOn)
        assertFalse(b.on)
        assertFalse(b.ownOn)
        assertFalse(settings.alarmGroups.getValue("g").on)
    }

    @Test
    fun `a group lists its members in the registry's order, deleted ones left out`() {
        val settings = Settings().withTimers(
            listOf(timer("b", 0), timer("a", 1)),
            emptyList(),
            listOf(alarm("a", group = "g"), alarm("b", group = "g"), alarm("gone", group = "g")),
            listOf(group("g")),
        )
        assertEquals(listOf(TimerId("b"), TimerId("a")), settings.alarmGroups.getValue("g").members)
    }

    @Test
    fun `members share the group's name, and its having none hides their own`() {
        val named = Settings().withTimers(
            listOf(timer("a", 0, name = "Old"), timer("b", 1)),
            emptyList(),
            listOf(alarm("a", group = "g"), alarm("b", group = "g")),
            listOf(group("g", name = "Morning")),
        )
        assertEquals(mapOf(TimerId("a") to "Morning", TimerId("b") to "Morning"), named.names)

        val unnamed = Settings().withTimers(
            listOf(timer("a", 0, name = "Old")),
            emptyList(),
            listOf(alarm("a", group = "g")),
            listOf(group("g", name = null)),
        )
        assertTrue(unnamed.names.isEmpty())
    }

    @Test
    fun `an alarm whose group is missing reads as a plain alarm`() {
        val settings = Settings().withTimers(listOf(timer("a", 0, name = "Own")), emptyList(), listOf(alarm("a", group = "lost")))
        val a = settings.alarms.single()
        assertNull(a.group)
        assertEquals(6, a.hour)
        assertEquals("Own", settings.names[TimerId("a")])
        assertTrue(settings.alarmGroups.isEmpty())
    }

    @Test
    fun `a group rings while it is on and, once only, until its ring has passed`() {
        val hour = 60 * 60_000L
        // Set at midnight UTC for 07:00, once.
        val once = group("g").copy(days = 0, setAtWallMs = 0L)
        assertTrue(once.rings(6 * hour, ZoneOffset.UTC))
        assertFalse(once.rings(8 * hour, ZoneOffset.UTC))
        assertFalse(once.copy(enabled = false).rings(6 * hour, ZoneOffset.UTC))
        assertTrue(once.copy(days = 0b1111111).rings(8 * hour, ZoneOffset.UTC))
    }

    @Test
    fun `a new group holds what the alarm had, switched on`() {
        val source = alarm("a", enabled = false).copy(mathOn = true, mathDigits = 4, days = 0b100)
        val made = source.newGroup("g", "Name")
        assertEquals(AlarmGroupEntity("g", "Name", 6, 30, 0b100, true, 1, false, 5, true, 4, AlarmMath().count, source.mathOperations), made)
    }
}
