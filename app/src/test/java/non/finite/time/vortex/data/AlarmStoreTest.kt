package non.finite.time.vortex.data

import kotlinx.coroutines.test.runTest
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.db.TimerEntity
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of changing an alarm and of being in a group (PLAN §22), over tables in memory. */
class AlarmStoreTest {
    private val tables = FakeAlarmTables()
    private val time = FakeTimeSource()
    private val files = FakeTimerFiles()
    private val store = AlarmStore(tables.timerDao, tables.alarmDao, tables.groupDao, files, time, FakeAlarmTables.NoTransactions)

    private val everyDay = DayOfWeek.entries.toSet()

    private val TimerId.read: Alarm get() = tables.settings.alarms.first { it.id == this }
    private suspend fun alarm(hour: Int = 7) = store.add(hour, 0, everyDay)!!

    /** An alarm and its duplicate, so in one group. */
    private suspend fun pair(): Pair<TimerId, TimerId> = alarm().let { it to store.duplicate(it)!! }

    @Test
    fun `a duplicate stands before its source, in one group with it`() = runTest {
        val first = alarm()
        val source = alarm()
        val copy = store.duplicate(source)!!
        assertEquals(listOf(first, copy, source), tables.settings.alarms.map { it.id })
        assertNull(first.read.group)
        assertEquals(listOf(copy, source), tables.settings.alarmGroups.values.single().members)
        assertNull(store.duplicate(TimerId("none")))
    }

    @Test
    fun `what a group shares is changed for all, and the rest for one`() = runTest {
        val (a, b) = pair()
        store.setTime(a, 9, 30)
        store.setDays(a, setOf(DayOfWeek.MONDAY))
        store.setVibrate(a, false)
        store.setNotice(a, 1234)
        store.setMath(a, AlarmMath(on = true, digits = 3))
        store.setRingLook(a, "pulse")
        store.setSound(a, "sound", "Title", null)
        val other = b.read
        assertEquals(9 to 30, other.hour to other.minute)
        assertEquals(setOf(DayOfWeek.MONDAY), other.days)
        assertFalse(other.vibrate)
        assertEquals(1234L, other.noticeMs)
        assertEquals(3, other.math.digits)
        assertNull(other.ringLook)
        assertNull(other.ringtone)
    }

    @Test
    fun `leaving keeps what it had in the group, and the one left is a plain alarm`() = runTest {
        val (a, b) = pair()
        store.setTime(a, 9, 30)
        assertTrue(store.setGroupName(a, "Morning"))
        store.moveToGroup(a, to = null, undoJoin = false)
        listOf(a, b).forEach {
            assertNull(it.read.group)
            assertEquals(9, it.read.hour)
            assertEquals("Morning", tables.settings.names[it])
        }
        assertTrue(tables.groups.isEmpty())
    }

    @Test
    fun `leaving a group switched off is leaving switched off`() = runTest {
        val (a, b) = pair()
        store.setGroupOn(a.read.group!!, false)
        assertTrue(a.read.ownOn)
        store.moveToGroup(a, to = null, undoJoin = false)
        assertFalse(a.read.ownOn)
        assertFalse(b.read.ownOn)
    }

    @Test
    fun `a join undone gives the alarm back exactly`() = runTest {
        val (member, _) = pair()
        val group = member.read.group!!
        val joiner = alarm(hour = 5)
        val before = joiner.read
        store.moveToGroup(joiner, to = group, undoJoin = false)
        assertEquals(7, joiner.read.hour)
        store.setTime(member, 11, 0)
        store.moveToGroup(joiner, to = null, undoJoin = true)
        assertEquals(before, joiner.read)
        assertEquals(group, member.read.group)
    }

    @Test
    fun `moving straight to another group leaves the first settled`() = runTest {
        val (a, b) = pair()
        val (c, _) = pair()
        store.setTime(c, 10, 0)
        store.moveToGroup(a, to = c.read.group, undoJoin = false)
        assertEquals(10, a.read.hour)
        assertNull(b.read.group)
        store.moveToGroup(a, to = "gone", undoJoin = false)
        assertNull(a.read.group)
    }

    @Test
    fun `a member switched on in a group switched off brings it back alone`() = runTest {
        val (a, b) = pair()
        store.setGroupOn(a.read.group!!, false)
        store.setOn(a, true)
        assertTrue(a.read.on)
        assertFalse(b.read.on)
        store.setOn(b, true)
        assertTrue(a.read.on && b.read.on)
    }

    @Test
    fun `a group switched on brings back the members left on, or all if none was`() = runTest {
        val (a, b) = pair()
        val group = a.read.group!!
        store.setOn(a, false)
        store.setGroupOn(group, false)
        store.setGroupOn(group, true)
        assertEquals(false to true, a.read.on to b.read.on)
        store.setOn(b, false)
        store.setGroupOn(group, false)
        store.setGroupOn(group, true)
        assertTrue(a.read.on && b.read.on)
    }

    @Test
    fun `deleting down to one member ends the group, and deleting the group deletes them all`() = runTest {
        val (a, b) = pair()
        store.setTime(a, 9, 0)
        store.delete(a)
        assertEquals(listOf(b), tables.settings.alarms.map { it.id })
        assertNull(b.read.group)
        assertEquals(9, b.read.hour)

        store.duplicate(b)
        store.deleteGroup(b.read.group!!)
        assertTrue(tables.settings.alarms.isEmpty())
        assertTrue(tables.groups.isEmpty())
    }

    @Test
    fun `setting a time switches on and drops snoozes, and no such time changes nothing`() = runTest {
        val (a, b) = pair()
        store.snooze(b, 5_000)
        store.setOn(a, false)
        store.setTime(a, 8, 0)
        assertTrue(a.read.on)
        assertNull(b.read.snoozedUntilWallMs)
        store.setTime(a, 24, 0)
        assertEquals(8, a.read.hour)
        assertNull(store.add(7, 60))
    }

    @Test
    fun `one winner at a time, for that ring only`() = runTest {
        val (a, b) = pair()
        store.setWinner(listOf(a, b), a, 100)
        store.setWinner(listOf(a, b), b, 100)
        assertEquals(null to 100L, a.read.winsAtWallMs to b.read.winsAtWallMs)
        store.setWinner(listOf(a, b), null, 200)
        assertEquals(100L, b.read.winsAtWallMs)
        store.setWinner(listOf(a, b), null, 100)
        assertNull(b.read.winsAtWallMs)
    }

    @Test
    fun `a sound replaced is let go, and one set again is not`() = runTest {
        val a = alarm()
        store.setSound(a, "file:1", "One", null)
        store.setSound(a, "file:1", "Renamed", null)
        assertTrue(files.released.isEmpty())
        store.setSound(a, null, null, null)
        assertEquals(listOf("file:1"), files.released)
    }

    @Test
    fun `a duplicate plays a copy of its own, named as the first`() = runTest {
        val a = alarm()
        files.photos += a
        store.setSound(a, "file:1", "One", "Artist")
        val b = store.duplicate(a)!!
        assertEquals("file:1-copy1", b.read.ringtone)
        assertEquals("One" to "Artist", b.read.ringtoneTitle to b.read.ringtoneArtist)
        assertTrue(b in files.photos)
        store.delete(a)
        assertEquals(listOf("file:1"), files.released)
        assertEquals(setOf(b), files.photos)
    }

    @Test
    fun `a sound two alarms play is let go with the last of them, however they go`() = runTest {
        // Another app's file is shared, and so is one of ours that could not be copied.
        files.copyFails = true
        listOf("content:shared", "file:shared").forEach { sound ->
            files.released.clear()
            val a = alarm()
            store.setSound(a, sound, "Shared", null)
            val b = store.duplicate(a)!!
            assertEquals(sound, b.read.ringtone)
            store.setSound(a, "other", null, null)
            assertTrue(files.released.isEmpty())
            store.setSound(a, sound, "Shared", null)
            files.released.clear()
            store.deleteGroup(a.read.group!!)
            assertEquals(listOf(sound), files.released)
        }
    }

    @Test
    fun `a sound a countdown plays too outlives the alarm`() = runTest {
        val a = alarm()
        store.setSound(a, "content:shared", null, null)
        tables.timers["timer"] = TimerEntity("timer", "COUNTDOWN", null, position = 9, createdAtWallMs = 0, ringtone = "content:shared")
        store.delete(a)
        assertTrue(files.released.isEmpty())
    }

    @Test
    fun `a group name is written only for an alarm in one`() = runTest {
        val plain = alarm()
        assertFalse(store.setGroupName(plain, "Name"))
        val (a, b) = pair()
        assertTrue(store.setGroupName(a, "Name"))
        assertEquals("Name", tables.settings.names[b])
        assertNotEquals("Name", tables.settings.names[plain])
    }
}
