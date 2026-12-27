package non.finite.time.vortex.data

import android.net.Uri
import androidx.room.withTransaction
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.DefaultAlarmNoticeMs
import non.finite.time.vortex.core.model.Skip
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.model.clamped
import non.finite.time.vortex.core.model.skippingRing
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.db.AlarmDao
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.AlarmGroupDao
import non.finite.time.vortex.data.db.AlarmGroupEntity
import non.finite.time.vortex.data.db.StopwatchDatabase
import non.finite.time.vortex.data.db.TimerDao
import non.finite.time.vortex.data.db.TimerEntity
import java.time.DayOfWeek
import java.time.ZoneId
import java.util.UUID

/** Several writes as one: all of them or none, and no reader sees them half done. May be nested. */
interface Transactions {
    suspend fun <T> run(block: suspend () -> T): T
}

/**
 * The alarms and their groups: every change to one, and the rules of being in a group (PLAN §22).
 *
 * A group holds what its members share — time, days, name, vibration, notice, sums — and a member keeps
 * its own copies underneath, unread, which is what lets a join be undone exactly. A group of one is a
 * plain alarm again.
 *
 * An alarm's sound and photo files follow it: made with it, and let go once nothing plays or shows them.
 *
 * Read through [Settings], like every other setting.
 */
class AlarmStore(
    private val timerDao: TimerDao,
    private val alarmDao: AlarmDao,
    private val groupDao: AlarmGroupDao,
    private val files: TimerFiles,
    private val timeSource: TimeSource,
    private val transactions: Transactions,
) {
    constructor(database: StopwatchDatabase, files: TimerFiles, timeSource: TimeSource) : this(
        database.timerDao(),
        database.alarmDao(),
        database.alarmGroupDao(),
        files,
        timeSource,
        object : Transactions {
            override suspend fun <T> run(block: suspend () -> T): T = database.withTransaction(block)
        },
    )

    // ---- An alarm ----

    /** A new alarm, on, at the end of the registry; null if there is no such time. */
    suspend fun add(hour: Int, minute: Int, days: Set<DayOfWeek> = emptySet()): TimerId? {
        if (hour !in 0..23 || minute !in 0..59) return null
        val id = TimerId.random()
        val now = timeSource.wallClockMs()
        transactions.run {
            timerDao.insertIfAbsent(
                TimerEntity(
                    id = id.value,
                    kind = TimerKind.ALARM.name,
                    name = null,
                    position = timerDao.nextPosition(),
                    createdAtWallMs = now,
                ),
            )
            alarmDao.insert(
                AlarmEntity(
                    timerId = id.value,
                    hour = hour,
                    minute = minute,
                    days = daysMask(days),
                    enabled = true,
                    setAtWallMs = now,
                    ringtone = null,
                    snoozedUntilWallMs = null,
                ),
            )
        }
        return id
    }

    /** The row stays, marked, as any deleted timer's. */
    suspend fun delete(id: TimerId) {
        transactions.run {
            timerDao.markDeleted(id.value, timeSource.wallClockMs())
            alarmDao.groupOf(id.value)?.let { settle(it) }
        }
        forgetFiles(listOfNotNull(alarmDao.get(id.value)))
    }

    /** Of alarms already deleted. */
    private suspend fun forgetFiles(deleted: List<AlarmEntity>) {
        deleted.mapNotNull { it.ringtone }.distinct().forEach { files.releaseUnplayed(it, timerDao) }
        deleted.forEach { files.forgetPhoto(TimerId(it.timerId)) }
    }

    /**
     * Another of this alarm, as [copy], straight before it (PLAN §22): everything copied, colour included,
     * and the two in one group — this one's, or a new one holding what this one has. Before, so the page
     * slid to is this one's, already built; the two are the same. Its sound file and photo are copies of
     * its own, so changing one alarm's never takes the other's. Null if there is no such alarm.
     */
    suspend fun duplicate(id: TimerId, copy: TimerId = TimerId.random()): TimerId? {
        val source = transactions.run {
            val timer = timerDao.get(id.value) ?: return@run null
            val alarm = alarmDao.get(id.value) ?: return@run null
            val group = alarm.groupId ?: UUID.randomUUID().toString().also { group ->
                groupDao.insert(alarm.newGroup(group, timer.name))
                alarmDao.setGroup(alarm.timerId, group)
            }
            timerDao.makeRoomAt(timer.position)
            timerDao.insertIfAbsent(
                timer.copy(id = copy.value, name = null, position = timer.position, createdAtWallMs = timeSource.wallClockMs()),
            )
            alarmDao.insert(alarm.copy(timerId = copy.value, snoozedUntilWallMs = null, winsAtWallMs = null, groupId = group))
            alarm
        } ?: return null
        val sound = source.ringtone?.let { files.copySound(it) }
        if (sound != null && sound != source.ringtone) setSound(copy, sound, source.ringtoneTitle, source.ringtoneArtist)
        files.copyPhoto(id, copy)
        return copy
    }

    /**
     * Its own switch. In a group that is not ringing — switched off, or one-time and spent — on brings
     * the group back with this member alone (PLAN §22): on is "this one rings", not "they all do".
     */
    suspend fun setOn(id: TimerId, on: Boolean) = transactions.run {
        val now = timeSource.wallClockMs()
        val group = alarmDao.groupOf(id.value)?.let { groupDao.get(it) }
        if (on && group != null && !group.rings(now)) {
            alarmDao.members(group.id).forEach { alarmDao.setEnabled(it.timerId, false, now) }
            groupDao.setEnabled(group.id, true, now)
        }
        alarmDao.setEnabled(id.value, on, now)
    }

    /** Setting a time is meaning it: in a group, the group on and this member with it. */
    suspend fun setTime(id: TimerId, hour: Int, minute: Int) {
        if (hour !in 0..23 || minute !in 0..59) return
        val now = timeSource.wallClockMs()
        transactions.run {
            alarmDao.setTime(id.value, hour, minute, now)
            val group = alarmDao.groupOf(id.value) ?: return@run
            groupDao.setTime(group, hour, minute, now)
            alarmDao.clearSnoozes(group)
        }
    }

    suspend fun setDays(id: TimerId, days: Set<DayOfWeek>) {
        val now = timeSource.wallClockMs()
        shared(id, { groupDao.setDays(it, daysMask(days), now) }) { alarmDao.setDays(id.value, daysMask(days), now) }
    }

    suspend fun setVibrate(id: TimerId, vibrate: Boolean) =
        shared(id, { groupDao.setVibrate(it, vibrate) }) { alarmDao.setVibrate(id.value, vibrate) }

    /** The default is stored as null, so changing the default later reaches alarms never touched. */
    suspend fun setNotice(id: TimerId, noticeMs: Long) {
        val stored = noticeMs.takeIf { it != DefaultAlarmNoticeMs }
        shared(id, { groupDao.setNotice(it, stored) }) { alarmDao.setNotice(id.value, stored) }
    }

    suspend fun setMath(id: TimerId, math: AlarmMath) {
        val safe = math.clamped()
        val operations = operationsMask(safe.operations)
        shared(id, { groupDao.setMath(it, safe.on, safe.digits, safe.count, operations) }) {
            alarmDao.setMath(id.value, safe.on, safe.digits, safe.count, operations)
        }
    }

    /** False, with nothing written, if [id] is in no group, and its name so the timer's own. */
    suspend fun setGroupName(id: TimerId, name: String?): Boolean = transactions.run {
        val group = alarmDao.groupOf(id.value) ?: return@run false
        groupDao.setName(group, name)
        true
    }

    /**
     * A sound, with its title and artist as read now, so showing it later reads nothing. Null is the
     * default alarm sound, which is stored without a name: it is the phone's.
     */
    suspend fun setSound(id: TimerId, ringtone: String?, title: String?, artist: String?) {
        val before = transactions.run {
            alarmDao.get(id.value)?.ringtone.also { alarmDao.setRingtone(id.value, ringtone, title, artist) }
        }
        files.releaseUnplayed(before, timerDao)
    }

    /**
     * A photo of the user's own for [id]'s ring screen: [background] and the photo's colour are worn with
     * it, so the screen is one picture. Nothing changes if the photo cannot be read.
     */
    suspend fun setPhoto(id: TimerId, photo: Uri, background: String) {
        val seed = files.keepPhoto(id, photo) ?: return
        transactions.run {
            timerDao.setColour(id.value, seed)
            alarmDao.setBackground(id.value, background)
        }
    }

    suspend fun setRingLook(id: TimerId, look: String?) = alarmDao.setRingLook(id.value, look)

    suspend fun setBackground(id: TimerId, background: String?) = alarmDao.setBackground(id.value, background)

    suspend fun setEffect(id: TimerId, effect: String?) = alarmDao.setEffect(id.value, effect)

    // ---- A ring ----

    /** Rings again at [untilWallMs], besides its own times; see `Alarm.snoozedUntilWallMs`. */
    suspend fun snooze(id: TimerId, untilWallMs: Long) = alarmDao.setSnooze(id.value, untilWallMs)

    /**
     * The ring at [atWallMs] skipped, for each of [alarms] it is the ring of. One transaction, so alarms
     * ringing together are never seen with only some of them skipped.
     */
    suspend fun skipRing(alarms: List<Alarm>, atWallMs: Long, zone: ZoneId = ZoneId.systemDefault()) {
        val now = timeSource.wallClockMs()
        transactions.run {
            // A group's ring is skipped once, on the group: its members keep their own switches.
            val groupsDone = mutableSetOf<String>()
            alarms.forEach { alarm ->
                val skip = alarm.skippingRing(atWallMs, zone)
                val group = alarm.group
                when {
                    skip == null -> Unit
                    skip == Skip.Snooze -> alarmDao.setSnooze(alarm.id.value, null)
                    group != null -> if (groupsDone.add(group)) when (skip) {
                        Skip.Off -> groupDao.setEnabled(group, false, now)
                        is Skip.From -> groupDao.setCountedFrom(group, skip.setAtWallMs)
                        Skip.Snooze -> Unit
                    }
                    skip == Skip.Off -> alarmDao.setEnabled(alarm.id.value, false, now)
                    skip is Skip.From -> alarmDao.setCountedFrom(alarm.id.value, skip.setAtWallMs)
                }
            }
        }
    }

    /**
     * [winner] wins the ring at [atWallMs] of the set [set], or, null, the draw decides it again. One
     * transaction, so the set is never seen with two winners or, mid-change, none.
     */
    suspend fun setWinner(set: List<TimerId>, winner: TimerId?, atWallMs: Long) = transactions.run {
        set.forEach { alarmDao.clearWinner(it.value, atWallMs) }
        if (winner != null) alarmDao.setWinner(winner.value, atWallMs)
    }

    // ---- A group ----

    /**
     * A group's own switch, over its members' (PLAN §22). On again counts its ring from now, as an alarm's,
     * and brings each member back as it was left — every one, if none was left on, or on would ring nothing.
     */
    suspend fun setGroupOn(group: String, on: Boolean) = transactions.run {
        val now = timeSource.wallClockMs()
        groupDao.setEnabled(group, on, now)
        alarmDao.clearSnoozes(group)
        val members = alarmDao.members(group)
        if (on && members.none { it.enabled }) members.forEach { alarmDao.setEnabled(it.timerId, true, now) }
    }

    /** Every member deleted, and the group with them (PLAN §22). */
    suspend fun deleteGroup(group: String) {
        val now = timeSource.wallClockMs()
        val members = transactions.run {
            alarmDao.members(group).also { members ->
                members.forEach { timerDao.markDeleted(it.timerId, now) }
                groupDao.delete(group)
            }
        }
        forgetFiles(members)
    }

    /**
     * Out of its group, if in one — [undoJoin] for a join not settled, which gives it back as it was —
     * and into [to], or none (PLAN §22). One transaction: never seen in neither.
     */
    suspend fun moveToGroup(id: TimerId, to: String?, undoJoin: Boolean) = transactions.run {
        if (alarmDao.groupOf(id.value) != null) {
            if (undoJoin) undoJoin(id) else leaveGroup(id)
        }
        if (to != null) joinGroup(id, to)
    }

    /** Following [group], its own values kept underneath, unread, for [undoJoin]. */
    private suspend fun joinGroup(id: TimerId, group: String) {
        if (groupDao.get(group) != null) alarmDao.setGroup(id.value, group)
    }

    /** As it was before it joined. */
    private suspend fun undoJoin(id: TimerId) {
        val group = alarmDao.groupOf(id.value) ?: return
        alarmDao.setGroup(id.value, null)
        settle(group)
    }

    /** Keeping what it had in the group. */
    private suspend fun leaveGroup(id: TimerId) {
        val group = alarmDao.groupOf(id.value) ?: return
        val shared = groupDao.get(group)
        if (shared == null) alarmDao.setGroup(id.value, null) else takeOut(id.value, shared)
        settle(group)
    }

    private suspend fun takeOut(id: String, group: AlarmGroupEntity) {
        alarmDao.leave(
            id, group.hour, group.minute, group.days, group.setAtWallMs, group.vibrate, group.noticeMs,
            group.mathOn, group.mathDigits, group.mathCount, group.mathOperations, group.enabled,
        )
        timerDao.setName(id, group.name)
    }

    /** A group of one is a plain alarm, and a group of none is gone. */
    private suspend fun settle(group: String) {
        val members = alarmDao.members(group)
        if (members.size > 1) return
        val shared = groupDao.get(group)
        if (shared != null) members.forEach { takeOut(it.timerId, shared) }
        groupDao.delete(group)
    }

    /** One of what a group shares: written to the group if [id] is in one, else to the alarm. */
    private suspend fun shared(id: TimerId, toGroup: suspend (String) -> Unit, toAlarm: suspend () -> Unit) =
        transactions.run {
            val group = alarmDao.groupOf(id.value)
            if (group != null) toGroup(group) else toAlarm()
        }
}
