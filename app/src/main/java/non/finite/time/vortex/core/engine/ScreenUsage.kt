package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchState
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

// Stage 8, step 4 (PLAN §16, §15): the screen tracker's stretches read over a range of time. Pure —
// the log and the page that feed and show it are elsewhere.

/**
 * One measured stretch of the tracker. [durationMs] is its length, from the monotonic clock;
 * [startWallMs] only places it (§1.1), so its end is always the start plus the length.
 */
data class UsageStretch(val use: ScreenUse, val startWallMs: Long, val durationMs: Long)

/** A range of wall-clock time to read usage over: from [fromWallMs] until [toWallMs]. */
data class UsageRange(val fromWallMs: Long, val toWallMs: Long)

/** What a range held: how long the screen was in use, how long down, and how often it came on. */
data class ScreenUsage(val onMs: Long, val offMs: Long, val turnedOn: Int) {
    companion object {
        val NONE = ScreenUsage(0L, 0L, 0)
    }
}

/**
 * The ranges usage is read over. Calendar ones, not the last so many days: they are named "this".
 * [CUSTOM] is days the user picked ([UsageDays]), which this alone does not say.
 */
enum class UsageSpan { TODAY, WEEK, MONTH, CUSTOM }

/** A run of whole days the user picked, both ends included, as days since the epoch. */
data class UsageDays(val firstEpochDay: Long, val lastEpochDay: Long) {
    fun range(zone: ZoneId): UsageRange = UsageRange(
        fromWallMs = LocalDate.ofEpochDay(firstEpochDay).atStartOfDay(zone).toInstant().toEpochMilli(),
        toWallMs = LocalDate.ofEpochDay(lastEpochDay + 1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
}

/**
 * The [span] that [nowWallMs] falls in, whole: a week or a month reaches past now to its end, which
 * adds nothing, time not yet lived holding no stretches. A week begins on [weekStart], the viewer's.
 * A custom span is [custom]'s days, or today without any.
 */
fun rangeOf(
    span: UsageSpan,
    nowWallMs: Long,
    zone: ZoneId,
    weekStart: DayOfWeek,
    custom: UsageDays? = null,
): UsageRange {
    if (span == UsageSpan.CUSTOM && custom != null) return custom.range(zone)
    val today = Instant.ofEpochMilli(nowWallMs).atZone(zone).toLocalDate()
    val first = when (span) {
        UsageSpan.TODAY, UsageSpan.CUSTOM -> today
        UsageSpan.WEEK -> today.with(TemporalAdjusters.previousOrSame(weekStart))
        UsageSpan.MONTH -> today.withDayOfMonth(1)
    }
    val next = when (span) {
        UsageSpan.TODAY, UsageSpan.CUSTOM -> first.plusDays(1)
        UsageSpan.WEEK -> first.plusWeeks(1)
        UsageSpan.MONTH -> first.plusMonths(1)
    }
    return UsageRange(
        fromWallMs = first.atStartOfDay(zone).toInstant().toEpochMilli(),
        toWallMs = next.atStartOfDay(zone).toInstant().toEpochMilli(),
    )
}

/** The other of Sunday and Monday than the locale's own first day; Monday for any other. */
fun flippedWeekStart(locale: DayOfWeek): DayOfWeek =
    if (locale == DayOfWeek.MONDAY) DayOfWeek.SUNDAY else DayOfWeek.MONDAY

/** How many days the range is, rounded: a day the clocks change in is still one. */
val UsageRange.days: Int get() = ((toWallMs - fromWallMs + DayMs / 2) / DayMs).toInt()

/** A goal of [dailyMs] a day, over this range: so much for each of its days. */
fun UsageRange.goalOf(dailyMs: Long): Long = (dailyMs * days).coerceAtMost(toWallMs - fromWallMs)

/**
 * A range's screen-off goal against what it held so far. [setMs] is the goal as the user set it;
 * [ms] is that goal over only the part of the range something measured, so time nothing measured
 * does not count against it; [untrackedMs] is that time.
 */
data class OffGoal(val setMs: Long, val ms: Long, val untrackedMs: Long, val onPace: Boolean) {
    val adjusted: Boolean get() = ms != setMs
}

/**
 * [dailyMs] over this range, read against [usage] at [nowWallMs].
 *
 * **On pace** is the screen having been off for at least the goal's share of the time measured so
 * far. At the range's end it is the same verdict as reaching [OffGoal.ms], which is why the goal is
 * moved back for untracked time rather than left where it was set: otherwise a range with a gap
 * could end on pace without having got there.
 */
fun UsageRange.offGoal(
    dailyMs: Long,
    usage: ScreenUsage,
    nowWallMs: Long,
    /** False while [usage] is not yet read from this range's own rows, so a shortfall means nothing. */
    untrackedKnown: Boolean = true,
): OffGoal {
    val length = toWallMs - fromWallMs
    val set = goalOf(dailyMs)
    val measured = usage.onMs + usage.offMs
    val lived = (minOf(nowWallMs, toWallMs) - fromWallMs).coerceAtLeast(0L)
    val untracked = if (untrackedKnown) (lived - measured).coerceAtLeast(0L) else 0L
    // Below the smallest step the panel shows, a gap would only put the "adjusted" mark up for
    // nothing: a restart leaves a few seconds unmeasured.
    val counted = if (untracked >= UntrackedFloorMs) untracked else 0L
    val ms = movedBack(set, counted)
    val onPace = usage.offMs >= ms ||
        (measured > 0 && usage.offMs.toDouble() * length >= set.toDouble() * measured)
    return OffGoal(setMs = set, ms = ms, untrackedMs = counted, onPace = onPace)
}

/** [goalMs] over only the part of this range that [untrackedMs] leaves measured. */
fun UsageRange.movedBack(goalMs: Long, untrackedMs: Long): Long {
    val length = toWallMs - fromWallMs
    // In doubles: a long custom range's length squared overflows a Long.
    return (goalMs.toDouble() * (length - untrackedMs) / length).toLong()
}

private const val UntrackedFloorMs = 60_000L

private const val DayMs = 86_400_000L

/**
 * [stretches] read over [range]. A stretch crossing an edge gives the range only the part inside it,
 * which for a day is the split at midnight.
 *
 * **Coming on is counted once per use, not once per stretch.** A use the process died in is several
 * stretches end to end — measured up to the death, rebuilt after it, live again (§16b.3) — and is
 * still the screen coming on once. It belongs to the range it began in.
 */
fun screenUsage(stretches: List<UsageStretch>, range: UsageRange): ScreenUsage {
    var onMs = 0L
    var offMs = 0L
    var turnedOn = 0
    var previous: UsageStretch? = null
    stretches.sortedBy { it.startWallMs }.forEach { stretch ->
        val end = stretch.startWallMs + stretch.durationMs
        val inside = (minOf(end, range.toWallMs) - maxOf(stretch.startWallMs, range.fromWallMs)).coerceAtLeast(0L)
        if (stretch.use == ScreenUse.IN_USE) onMs += inside else offMs += inside

        val before = previous
        val continues = before != null && before.use == ScreenUse.IN_USE &&
            stretch.startWallMs - (before.startWallMs + before.durationMs) <= SameUseMs
        if (stretch.use == ScreenUse.IN_USE && !continues &&
            stretch.startWallMs >= range.fromWallMs && stretch.startWallMs < range.toWallMs
        ) {
            turnedOn++
        }
        previous = stretch
    }
    return ScreenUsage(onMs, offMs, turnedOn)
}

/** A length of time as a share of the range. */
fun UsageRange.shareOf(ms: Long): Float = (ms.toDouble() / (toWallMs - fromWallMs)).toFloat().coerceIn(0f, 1f)

/**
 * The stretch this stopwatch is in the middle of, placed back from now by its length so far; null at
 * rest. The log has no length for it until it ends, so a total read from the log alone lags by it.
 */
fun StopwatchState.liveStretch(use: ScreenUse, nowElapsedRt: Long, nowWallMs: Long): UsageStretch? {
    val since = startedAtElapsedRt ?: return null
    val length = (nowElapsedRt - since).coerceAtLeast(0L)
    return UsageStretch(use, startWallMs = nowWallMs - length, durationMs = length)
}

// How far apart two stretches of use may stand and still be one use. Their ends are a start plus a
// monotonic length while the next start is a wall-clock reading, so they meet only roughly.
private const val SameUseMs = 2_000L
