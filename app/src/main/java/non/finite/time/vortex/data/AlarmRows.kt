package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmGroup
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.DefaultAlarmNoticeMs
import non.finite.time.vortex.core.model.MathOperation
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.nextRingWallMs
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.AlarmGroupEntity
import java.time.DayOfWeek
import java.time.ZoneId

/** The alarms and their groups as the app reads them; [AlarmStore] is what writes them. */
internal data class AlarmsRead(
    val alarms: List<Alarm>,
    val groups: Map<String, AlarmGroup>,
    /** A member's name is its group's, the group's having none included. */
    val memberNames: Map<TimerId, String?>,
)

/** [ids] are the registry's alarms in its order: it leaves out the deleted ones, which keep their rows. */
internal fun readAlarms(ids: List<String>, alarmRows: List<AlarmEntity>, groupRows: List<AlarmGroupEntity>): AlarmsRead {
    val groupsById = groupRows.associateBy { it.id }
    val rowsById = alarmRows.associateBy { it.timerId }
    val alarms = ids.mapNotNull { rowsById[it] }.map { row -> row.toAlarm(row.groupId?.let(groupsById::get)) }
    return AlarmsRead(
        alarms = alarms,
        groups = alarms.filter { it.group != null }.groupBy { it.group!! }.mapValues { (id, members) ->
            AlarmGroup(id, groupsById.getValue(id).enabled, members.map { it.id })
        },
        memberNames = alarms.mapNotNull { alarm -> alarm.group?.let { alarm.id to groupsById.getValue(it).name } }.toMap(),
    )
}

/** With [group], what the group shares is read from it (PLAN §22); a group gone missing reads as none. */
private fun AlarmEntity.toAlarm(group: AlarmGroupEntity?) = Alarm(
    id = TimerId(timerId),
    hour = group?.hour ?: hour,
    minute = group?.minute ?: minute,
    days = daysOf(group?.days ?: days),
    on = enabled && group?.enabled != false,
    setAtWallMs = group?.setAtWallMs ?: setAtWallMs,
    ringtone = ringtone,
    snoozedUntilWallMs = snoozedUntilWallMs,
    vibrate = group?.vibrate ?: vibrate,
    ringLook = ringLook,
    background = background,
    effect = effect,
    ringtoneTitle = ringtoneTitle,
    ringtoneArtist = ringtoneArtist,
    noticeMs = (if (group != null) group.noticeMs else noticeMs) ?: DefaultAlarmNoticeMs,
    math = if (group != null) {
        AlarmMath(group.mathOn, group.mathDigits, group.mathCount, operationsOf(group.mathOperations))
    } else {
        AlarmMath(mathOn, mathDigits, mathCount, operationsOf(mathOperations))
    },
    winsAtWallMs = winsAtWallMs,
    group = group?.id,
    ownOn = enabled,
)

/** A new group holding what this alarm has, which it then shares (PLAN §22). */
internal fun AlarmEntity.newGroup(id: String, name: String?) = AlarmGroupEntity(
    id = id,
    name = name,
    hour = hour,
    minute = minute,
    days = days,
    enabled = true,
    setAtWallMs = setAtWallMs,
    vibrate = vibrate,
    noticeMs = noticeMs,
    mathOn = mathOn,
    mathDigits = mathDigits,
    mathCount = mathCount,
    mathOperations = mathOperations,
)

/** Whether the group still has a ring ahead: switched on, and not a one-time group already spent. */
internal fun AlarmGroupEntity.rings(nowWallMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    Alarm(TimerId(id), hour, minute, daysOf(days), on = enabled, setAtWallMs = setAtWallMs)
        .nextRingWallMs(nowWallMs, zone) != null

/** An alarm's sum operations as `AlarmEntity.mathOperations` stores them: a bit each, addition lowest. */
internal fun operationsMask(operations: Set<MathOperation>): Int = operations.fold(0) { mask, op -> mask or (1 shl op.ordinal) }

internal fun operationsOf(mask: Int): Set<MathOperation> = MathOperation.entries.filterTo(mutableSetOf()) { mask and (1 shl it.ordinal) != 0 }

/** An alarm's days as `AlarmEntity.days` stores them: a bit per day, Monday lowest. */
internal fun daysMask(days: Set<DayOfWeek>): Int = days.fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }

internal fun daysOf(mask: Int): Set<DayOfWeek> = DayOfWeek.entries.filterTo(mutableSetOf()) { mask and (1 shl (it.value - 1)) != 0 }
