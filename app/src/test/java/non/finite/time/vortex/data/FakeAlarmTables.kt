package non.finite.time.vortex.data

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.db.AlarmDao
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.AlarmGroupDao
import non.finite.time.vortex.data.db.AlarmGroupEntity
import non.finite.time.vortex.data.db.TimerDao
import non.finite.time.vortex.data.db.TimerEntity
import java.lang.reflect.Proxy

/** Files by name alone: a sound of ours is one starting "file:", and anything else is another app's. */
class FakeTimerFiles : TimerFiles {
    val released = mutableListOf<String>()
    val photos = mutableSetOf<TimerId>()
    var copyFails = false
    private var copies = 0

    override suspend fun copySound(stored: String): String? = when {
        !stored.startsWith("file:") -> stored
        copyFails -> null
        else -> "$stored-copy${++copies}"
    }

    override suspend fun releaseSound(stored: String) { released += stored }
    override suspend fun keepPhoto(id: TimerId, photo: Uri): Int? = error("needs a real picture")
    override suspend fun copyPhoto(from: TimerId, to: TimerId) { if (from in photos) photos += to }
    override suspend fun forgetPhoto(id: TimerId) { photos -= id }
}

/** The three tables [AlarmStore] writes, in memory, each query as its SQL reads. */
class FakeAlarmTables {
    val timers = linkedMapOf<String, TimerEntity>()
    val alarms = linkedMapOf<String, AlarmEntity>()
    val groups = linkedMapOf<String, AlarmGroupEntity>()

    /** The registry's own rows, deleted ones left out, in its order. */
    val live: List<TimerEntity> get() = timers.values.filter { it.deletedAtWallMs == null }.sortedBy { it.position }

    /** As the app reads them: through [Settings]. */
    val settings: Settings get() = Settings().withTimers(live, emptyList(), alarms.values.toList(), groups.values.toList())

    object NoTransactions : Transactions {
        override suspend fun <T> run(block: suspend () -> T): T = block()
    }

    private fun timer(id: String, change: TimerEntity.() -> TimerEntity) {
        timers.computeIfPresent(id) { _, row -> row.change() }
    }

    private fun alarm(id: String, change: AlarmEntity.() -> AlarmEntity) {
        alarms.computeIfPresent(id) { _, row -> row.change() }
    }

    private fun group(id: String, change: AlarmGroupEntity.() -> AlarmGroupEntity) {
        groups.computeIfPresent(id) { _, row -> row.change() }
    }

    val alarmDao = object : AlarmDao {
        override fun all(): Flow<List<AlarmEntity>> = error("read through settings")
        override suspend fun insert(alarm: AlarmEntity) = check(alarms.put(alarm.timerId, alarm) == null)
        override suspend fun setEnabled(id: String, enabled: Boolean, atWallMs: Long) =
            alarm(id) { copy(enabled = enabled, setAtWallMs = atWallMs, snoozedUntilWallMs = null) }
        override suspend fun setTime(id: String, hour: Int, minute: Int, atWallMs: Long) =
            alarm(id) { copy(hour = hour, minute = minute, enabled = true, setAtWallMs = atWallMs, snoozedUntilWallMs = null) }
        override suspend fun setSnooze(id: String, untilWallMs: Long?) = alarm(id) { copy(snoozedUntilWallMs = untilWallMs) }
        override suspend fun setCountedFrom(id: String, atWallMs: Long) = alarm(id) { copy(setAtWallMs = atWallMs) }
        override suspend fun setWinner(id: String, atWallMs: Long) = alarm(id) { copy(winsAtWallMs = atWallMs) }
        override suspend fun clearWinner(id: String, atWallMs: Long) =
            alarm(id) { if (winsAtWallMs == atWallMs) copy(winsAtWallMs = null) else this }
        override suspend fun setNotice(id: String, noticeMs: Long?) = alarm(id) { copy(noticeMs = noticeMs) }
        override suspend fun setVibrate(id: String, vibrate: Boolean) = alarm(id) { copy(vibrate = vibrate) }
        override suspend fun setRingtone(id: String, ringtone: String?, title: String?, artist: String?) =
            alarm(id) { copy(ringtone = ringtone, ringtoneTitle = title, ringtoneArtist = artist) }
        override suspend fun setRingLook(id: String, look: String?) = alarm(id) { copy(ringLook = look) }
        override suspend fun setBackground(id: String, background: String?) = alarm(id) { copy(background = background) }
        override suspend fun setEffect(id: String, effect: String?) = alarm(id) { copy(effect = effect) }
        override suspend fun setMath(id: String, on: Boolean, digits: Int, count: Int, operations: Int) =
            alarm(id) { copy(mathOn = on, mathDigits = digits, mathCount = count, mathOperations = operations) }
        override suspend fun setDays(id: String, days: Int, atWallMs: Long) = alarm(id) { copy(days = days, setAtWallMs = atWallMs) }
        override suspend fun get(id: String): AlarmEntity? = alarms[id]
        override suspend fun groupOf(id: String): String? = alarms[id]?.groupId
        override suspend fun setGroup(id: String, groupId: String?) = alarm(id) { copy(groupId = groupId) }
        override suspend fun members(groupId: String): List<AlarmEntity> =
            live.mapNotNull { alarms[it.id] }.filter { it.groupId == groupId }
        override suspend fun clearSnoozes(groupId: String) =
            alarms.replaceAll { _, row -> if (row.groupId == groupId) row.copy(snoozedUntilWallMs = null) else row }
        override suspend fun leave(
            id: String, hour: Int, minute: Int, days: Int, setAtWallMs: Long, vibrate: Boolean, noticeMs: Long?,
            mathOn: Boolean, mathDigits: Int, mathCount: Int, mathOperations: Int, groupOn: Boolean,
        ) = alarm(id) {
            copy(
                hour = hour, minute = minute, days = days, setAtWallMs = setAtWallMs, vibrate = vibrate, noticeMs = noticeMs,
                mathOn = mathOn, mathDigits = mathDigits, mathCount = mathCount, mathOperations = mathOperations,
                enabled = enabled && groupOn, groupId = null,
            )
        }
    }

    val groupDao = object : AlarmGroupDao {
        override fun all(): Flow<List<AlarmGroupEntity>> = error("read through settings")
        override suspend fun get(id: String): AlarmGroupEntity? = groups[id]
        override suspend fun insert(group: AlarmGroupEntity) = check(groups.put(group.id, group) == null)
        override suspend fun delete(id: String) { groups.remove(id) }
        override suspend fun setEnabled(id: String, enabled: Boolean, atWallMs: Long) =
            group(id) { copy(enabled = enabled, setAtWallMs = atWallMs) }
        override suspend fun setTime(id: String, hour: Int, minute: Int, atWallMs: Long) =
            group(id) { copy(hour = hour, minute = minute, enabled = true, setAtWallMs = atWallMs) }
        override suspend fun setCountedFrom(id: String, atWallMs: Long) = group(id) { copy(setAtWallMs = atWallMs) }
        override suspend fun setDays(id: String, days: Int, atWallMs: Long) = group(id) { copy(days = days, setAtWallMs = atWallMs) }
        override suspend fun setNotice(id: String, noticeMs: Long?) = group(id) { copy(noticeMs = noticeMs) }
        override suspend fun setVibrate(id: String, vibrate: Boolean) = group(id) { copy(vibrate = vibrate) }
        override suspend fun setMath(id: String, on: Boolean, digits: Int, count: Int, operations: Int) =
            group(id) { copy(mathOn = on, mathDigits = digits, mathCount = count, mathOperations = operations) }
        override suspend fun setName(id: String, name: String?) = group(id) { copy(name = name) }
    }

    /** Of the registry's many queries only those an alarm needs; another fails by name. */
    val timerDao: TimerDao = object : TimerDao by unused() {
        override suspend fun markDeleted(id: String, atWallMs: Long) = timer(id) { copy(deletedAtWallMs = atWallMs) }
        override suspend fun insertIfAbsent(timer: TimerEntity) { timers.putIfAbsent(timer.id, timer) }
        override suspend fun nextPosition(): Int = (timers.values.maxOfOrNull { it.position } ?: -1) + 1
        override suspend fun setColour(id: String, colour: Int?) = timer(id) { copy(colour = colour) }
        override suspend fun setName(id: String, name: String?) = timer(id) { copy(name = name) }
        override suspend fun playing(ringtone: String): Int =
            live.count { it.ringtone == ringtone || alarms[it.id]?.ringtone == ringtone }
        override suspend fun get(id: String): TimerEntity? = timers[id]?.takeIf { it.deletedAtWallMs == null }
        override suspend fun makeRoomAt(position: Int) =
            timers.replaceAll { _, row -> if (row.position >= position) row.copy(position = row.position + 1) else row }
    }

    private inline fun <reified T> unused(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("${method.name} is not faked")
    } as T
}
