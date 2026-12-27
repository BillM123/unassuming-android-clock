package non.finite.time.vortex.core.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * One alarm: a time of day, and the days it repeats on (PLAN §18.4.C).
 *
 * **The one thing scheduled in wall time.** "Wake me at 7:00" names a time of day, not a duration, so
 * §1.1 — durations are monotonic — does not reach it; nothing here measures anything. Every instant is
 * worked out on read, in whatever zone the phone is in by then, so a zone or daylight-saving change
 * moves nothing that was stored.
 */
data class Alarm(
    val id: TimerId,
    val hour: Int,
    val minute: Int,
    /** Empty: it rings once. */
    val days: Set<DayOfWeek> = emptySet(),
    val on: Boolean = true,
    /**
     * When it was last switched on or changed. A one-time alarm rings at the first [hour]:[minute] after
     * this, and once that has passed it is spent — derived, like a goal's reached, so nothing has to
     * write it off after ringing, and one missed with the phone off cannot ring a day late instead.
     *
     * A repeating alarm rings only after it too, which is how one ring is skipped: this moves to the
     * skipped ring ([skippingRing]), so the next is the one after. The price is the one-time alarm's
     * already: a clock set back past this skips rings until it catches up.
     */
    val setAtWallMs: Long,
    /** A sound's URI, or null for the default alarm sound. */
    val ringtone: String? = null,
    /** Snoozed: rings again at this instant, as well as at its own times. */
    val snoozedUntilWallMs: Long? = null,
    val vibrate: Boolean = true,
    /** How its ring screen's ring looks, by key; null is the default look. */
    val ringLook: String? = null,
    /** Its ring screen's background, by key; null is the default, the phone's own light or dark. */
    val background: String? = null,
    /** What moves over that background, by key; null is nothing. */
    val effect: String? = null,
    /** [ringtone]'s title and artist as read when it was picked; null if not read yet, or untitled. */
    val ringtoneTitle: String? = null,
    val ringtoneArtist: String? = null,
    /** How long before its ring the next-alarm notice shows. */
    val noticeMs: Long = DefaultAlarmNoticeMs,
    val math: AlarmMath = AlarmMath(),
    /**
     * Chosen to win the draw of its set's ring at this instant (PLAN §21). Kept after that ring, since
     * the turn it took from the drawn alarm is paid back from it ([drawFrom]).
     */
    val winsAtWallMs: Long? = null,
    /**
     * Its group (PLAN §22), or null. A member's shared fields — time, days, [setAtWallMs], [vibrate],
     * [noticeMs], [math] — are the group's, and [on] is whether it rings: its own switch and the group's.
     */
    val group: String? = null,
    /** Its own switch, which a group switched off keeps for when it is on again. Outside a group, [on]. */
    val ownOn: Boolean = on,
)

/** An alarm group (PLAN §22): its own switch, and its members in the registry's order. */
data class AlarmGroup(val id: String, val on: Boolean, val members: List<TimerId>)

/**
 * A day: the notice's Dismiss can then skip tomorrow's ring but never one days ahead. The short one
 * is the stock clock's.
 */
const val DefaultAlarmNoticeMs = 24 * 60 * 60_000L
const val ShortAlarmNoticeMs = 2 * 60 * 60_000L

/** The soonest instant any alarm rings at, after [afterWallMs], and every alarm ringing then. */
data class AlarmRing(val atWallMs: Long, val ids: List<TimerId>)

/** When this alarm next rings after [afterWallMs], or null if it is off or spent. */
fun Alarm.nextRingWallMs(afterWallMs: Long, zone: ZoneId): Long? {
    if (!on) return null
    val own = if (days.isEmpty()) {
        occurrenceAfter(setAtWallMs, zone).takeIf { it > afterWallMs }
    } else {
        occurrenceAfter(maxOf(afterWallMs, setAtWallMs), zone)
    }
    val snooze = snoozedUntilWallMs?.takeIf { it > afterWallMs }
    return listOfNotNull(own, snooze).minOrNull()
}

/** What skipping this alarm's ring at [atWallMs] leaves to store, or null for a ring that is not its. */
sealed interface Skip {
    /** The ring was a snooze: dropped, and its own times stand. */
    data object Snooze : Skip

    /** Its one ring: switched off, as a stock clock's dismissed alarm is. */
    data object Off : Skip

    /** One of its repeats: counted from that ring, so the next is the one after. */
    data class From(val setAtWallMs: Long) : Skip
}

fun Alarm.skippingRing(atWallMs: Long, zone: ZoneId): Skip? {
    if (nextRingWallMs(atWallMs - 1, zone) != atWallMs) return null
    return when {
        snoozedUntilWallMs == atWallMs -> Skip.Snooze
        days.isEmpty() -> Skip.Off
        else -> Skip.From(atWallMs)
    }
}

/** The next ring of all of them. Alarms set for the same minute ring together, as one. */
fun nextRing(alarms: List<Alarm>, afterWallMs: Long, zone: ZoneId): AlarmRing? {
    val next = alarms.mapNotNull { alarm -> alarm.nextRingWallMs(afterWallMs, zone)?.let { alarm.id to it } }
    val at = next.minOfOrNull { it.second } ?: return null
    return AlarmRing(at, next.filter { it.second == at }.map { it.first })
}

/** The alarms whose ring is [atWallMs], as the alarm that fired for it finds them. */
fun dueAt(alarms: List<Alarm>, atWallMs: Long, zone: ZoneId): List<TimerId> =
    nextRing(alarms, atWallMs - 1, zone)?.takeIf { it.atWallMs == atWallMs }?.ids.orEmpty()

/**
 * The first [Alarm.hour]:[Alarm.minute] on one of its days strictly after [afterWallMs].
 *
 * `ZonedDateTime.of` settles both daylight-saving cases the way a stock clock does: a time the clocks
 * skip rings as they come out of the gap, and a time they pass twice rings at the first.
 */
private fun Alarm.occurrenceAfter(afterWallMs: Long, zone: ZoneId): Long {
    val from = Instant.ofEpochMilli(afterWallMs).atZone(zone).toLocalDate()
    val time = LocalTime.of(hour, minute)
    // Eight days, not seven: today's may be behind us, and its weekday's next is a week on.
    return (0L..7L).firstNotNullOf { offset ->
        val date = from.plusDays(offset)
        if (days.isNotEmpty() && date.dayOfWeek !in days) return@firstNotNullOf null
        ZonedDateTime.of(date, time, zone).toInstant().toEpochMilli().takeIf { it > afterWallMs }
    }
}
