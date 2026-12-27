package non.finite.time.vortex.core.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Which of the alarms [due] at [atWallMs] rings (PLAN §21): one, never a merge. A set that recurs is
 * shuffled — each of its alarms rings once in every round before any rings twice, and none rings twice
 * running where one round meets the next. Where in the rounds a ring falls is counted from the date,
 * not remembered: the set's days since a fixed date, worked out from the alarms as they are set now.
 */
fun drawFrom(alarms: List<Alarm>, due: List<TimerId>, atWallMs: Long, zone: ZoneId): TimerId? {
    if (due.size <= 1) return due.firstOrNull()
    val set = due.distinct().sortedBy { it.value }
    val members = alarms.filter { it.id in set }
    val day = Instant.ofEpochMilli(atWallMs).atZone(zone).toLocalDate()
    val epochDay = day.toEpochDay()

    // A snooze brings back the alarm that was snoozed, whatever else falls on its minute.
    val snoozed = members.filter { it.snoozedUntilWallMs == atWallMs }.map { it.id }.sortedBy { it.value }
    if (snoozed.isNotEmpty()) return oneOff(snoozed, epochDay)

    members.firstOrNull { it.winsAtWallMs == atWallMs }?.let { return it.id }

    val days = members.takeIf { it.size == set.size && it.all { alarm -> alarm.days.isNotEmpty() } }
        ?.let { setDays(alarms, set, it.first().hour, it.first().minute) }
        .orEmpty()
    val counted = counted(set, days, epochDay)
    return owedTurn(members, set, days, counted, epochDay, zone) ?: counted
}

/**
 * A chosen winner took a ring from the alarm the count gave it to; that alarm is owed one, and gets
 * the winner's next counted turn after it. Derived from the choice alone, so paying it writes nothing.
 * A choice made again before the debt is paid replaces it.
 */
private fun owedTurn(members: List<Alarm>, set: List<TimerId>, days: Set<DayOfWeek>, counted: TimerId, epochDay: Long, zone: ZoneId): TimerId? {
    if (days.isEmpty()) return null
    val winner = members.firstOrNull { it.id == counted } ?: return null
    val wonAt = winner.winsAtWallMs ?: return null
    val wonOn = Instant.ofEpochMilli(wonAt).atZone(zone).toLocalDate().toEpochDay()
    // A turn comes in every round of set days, and a set has at least one a week: older is long paid.
    if (wonOn >= epochDay || epochDay - wonOn > 14L * set.size + 7) return null
    val taken = counted(set, days, wonOn).takeIf { it != winner.id } ?: return null
    // Only the first of the winner's counted turns since: any between has already paid it.
    val paidBefore = (wonOn + 1 until epochDay).any { counted(set, days, it) == winner.id }
    return taken.takeUnless { paidBefore }
}

/** What the count gives [set] on [epochDay], or a one-off pick on a day that is not one of its [days]. */
private fun counted(set: List<TimerId>, days: Set<DayOfWeek>, epochDay: Long): TimerId {
    if (DayOfWeek.THURSDAY.plus(Math.floorMod(epochDay, 7L)) !in days) return oneOff(set, epochDay)
    val count = daysBefore(epochDay, days)
    val seed = seedOf(set)
    if (set.size == 2) return set[Math.floorMod(count + (seed and 1L), 2L).toInt()]
    val round = Math.floorDiv(count, set.size.toLong())
    return roundOrder(set, seed, round)[Math.floorMod(count, set.size.toLong()).toInt()]
}

/**
 * What an alarm page shows of [alarm]'s set: the alarms of its next ring ([members], itself among them;
 * empty while it has none), the others at its time that ring on other days ([elsewhere]), and the one
 * chosen to win that ring, if any.
 */
data class AlarmSet(val atWallMs: Long?, val members: List<TimerId>, val elsewhere: List<TimerId>, val winner: TimerId?)

fun alarmSetOf(alarm: Alarm, alarms: List<Alarm>, nowWallMs: Long, zone: ZoneId): AlarmSet {
    val at = alarm.nextRingWallMs(nowWallMs, zone)
    val members = at?.let { dueAt(alarms, it, zone) }?.takeIf { alarm.id in it }.orEmpty()
    val elsewhere = alarms.filter {
        it.id != alarm.id && it.id !in members && it.hour == alarm.hour && it.minute == alarm.minute &&
            it.nextRingWallMs(nowWallMs, zone) != null
    }.map { it.id }
    val winner = alarms.firstOrNull { it.id in members && it.winsAtWallMs == at }?.id
    return AlarmSet(at, members, elsewhere, winner)
}

/**
 * The weekdays on which exactly [set] rings at [hour]:[minute]: the repeating alarms that are on, at
 * that time, that day, are this set and no other. Weekday 7:00 and daily 7:00 are a set Monday to
 * Friday; at the weekend the daily one rings alone, which is another set.
 */
private fun setDays(alarms: List<Alarm>, set: List<TimerId>, hour: Int, minute: Int): Set<DayOfWeek> {
    val wanted = set.toSet()
    val atThisTime = alarms.filter { it.on && it.days.isNotEmpty() && it.hour == hour && it.minute == minute }
    return DayOfWeek.entries.filterTo(mutableSetOf()) { weekday ->
        atThisTime.filter { weekday in it.days }.mapTo(mutableSetOf()) { it.id } == wanted
    }
}

/** How many of [days] come before [epochDay], from day 0: whole weeks, then what is left of one. */
private fun daysBefore(epochDay: Long, days: Set<DayOfWeek>): Long {
    val weeks = Math.floorDiv(epochDay, 7L)
    val left = Math.floorMod(epochDay, 7L)
    // Day 0, 1970-01-01, was a Thursday, and whole weeks keep every day on its weekday.
    return weeks * days.size + (0 until left).count { DayOfWeek.THURSDAY.plus(it) in days }
}

/**
 * [set] shuffled for [round], with its first two swapped if it would open with the alarm the round
 * before closed on. From three alarms up the swap never moves the last, so one round's fix is never
 * another's cause.
 */
private fun roundOrder(set: List<TimerId>, seed: Long, round: Long): List<TimerId> {
    val order = shuffled(set, mix(seed xor mix(round)))
    if (order.first() == shuffled(set, mix(seed xor mix(round - 1))).last()) {
        order[0] = order[1].also { order[1] = order[0] }
    }
    return order
}

/** A ring that does not recur: one pick, fixed by the set and the date. */
private fun oneOff(set: List<TimerId>, epochDay: Long): TimerId =
    set[Math.floorMod(mix(seedOf(set) xor mix(epochDay)), set.size.toLong()).toInt()]

/** Fisher–Yates on its own numbers, so a library's shuffle changing in an update cannot reorder a set. */
private fun shuffled(set: List<TimerId>, seed: Long): MutableList<TimerId> {
    val order = set.toMutableList()
    for (i in order.lastIndex downTo 1) {
        val j = Math.floorMod(mix(seed + i), (i + 1).toLong()).toInt()
        order[i] = order[j].also { order[j] = order[i] }
    }
    return order
}

private fun seedOf(set: List<TimerId>): Long = set.fold(SeedStart) { acc, id -> mix(acc xor id.value.hashCode().toLong()) }

/** SplitMix64's finaliser. */
private fun mix(value: Long): Long {
    var z = value + -7046029254386353131L
    z = (z xor (z ushr 30)) * -4658895280553007687L
    z = (z xor (z ushr 27)) * -7723592293110705685L
    return z xor (z ushr 31)
}

private const val SeedStart = 0x2545F4914F6CDD1DL
