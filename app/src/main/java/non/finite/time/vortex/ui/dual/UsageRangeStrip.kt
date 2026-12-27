package non.finite.time.vortex.ui.dual

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.core.engine.UsageDays
import non.finite.time.vortex.core.engine.UsageSpan
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import non.finite.time.vortex.ui.colour.StripList
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.countdown.StepChip
import non.finite.time.vortex.ui.countdown.StepChipWidth
import non.finite.time.vortex.ui.layout.ToggleTile

/**
 * The range the tracker's totals are read over and how to change it; null is none, with neither the
 * totals nor the ring shown. Provided by its page.
 */
class UsageSpanChoice(
    val span: UsageSpan?,
    val onSet: (UsageSpan?) -> Unit,
    /** The days last picked on the calendar, which the custom chip offers back. */
    val custom: UsageDays?,
    /** Picks days and reads them: the range becomes the custom one. */
    val onSetCustom: (UsageDays) -> Unit,
    /** For the calendar: its first column, and the last day that can be picked. */
    val weekStart: DayOfWeek,
    val today: () -> LocalDate,
)

val LocalUsageSpan = compositionLocalOf<UsageSpanChoice?> { null }

/** What the panel calls the range. */
@Composable
internal fun usageHeading(span: UsageSpan, custom: UsageDays?): String = when (span) {
    UsageSpan.TODAY -> stringResource(R.string.tracker_range_today)
    UsageSpan.WEEK -> stringResource(R.string.tracker_range_this_week)
    UsageSpan.MONTH -> stringResource(R.string.tracker_range_this_month)
    UsageSpan.CUSTOM -> custom?.let(::daysLabel) ?: stringResource(R.string.tracker_range_today)
}

/** "9 Nov 2026", "3 – 9 Nov 2026", "28 Oct – 3 Nov 2026": what the two ends share is said once. */
private fun daysLabel(days: UsageDays): String {
    val first = LocalDate.ofEpochDay(days.firstEpochDay)
    val last = LocalDate.ofEpochDay(days.lastEpochDay)
    return when {
        first == last -> last.format(DayMonthYear)
        first.year != last.year -> "${first.format(DayMonthYear)} – ${last.format(DayMonthYear)}"
        first.month != last.month -> "${first.format(DayMonth)} – ${last.format(DayMonthYear)}"
        else -> "${first.dayOfMonth} – ${last.format(DayMonthYear)}"
    }
}

private val DayMonth = DateTimeFormatter.ofPattern("d MMM")
private val DayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy")

private val UsageSpan?.chip: String
    @Composable get() = stringResource(
        when (this) {
            null -> R.string.tracker_range_none
            UsageSpan.TODAY -> R.string.tracker_range_today
            UsageSpan.WEEK -> R.string.tracker_range_week
            UsageSpan.MONTH -> R.string.tracker_range_month
            UsageSpan.CUSTOM -> R.string.tracker_range_custom
        },
    )

// A column's chips are a swatch wide, which no word fits. The custom one has its pencil.
private val UsageSpan?.initial: String?
    @Composable get() = when (this) {
        null -> "–"
        UsageSpan.TODAY -> stringResource(R.string.tracker_range_day_initial)
        UsageSpan.WEEK -> stringResource(R.string.tracker_range_week_initial)
        UsageSpan.MONTH -> stringResource(R.string.tracker_range_month_initial)
        UsageSpan.CUSTOM -> null
    }

/** The tile among the tracker's front toggles that opens [UsageRangeStrip]. Filled while it is out. */
@Composable
internal fun UsageRangeButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (open) R.string.tracker_range_close else R.string.tracker_range_open)
    ToggleTile(label = label, checked = open, onClick = onClick, modifier = modifier) {
        Icon(Icons.Filled.DateRange, contentDescription = label)
    }
}

/**
 * None, then the ranges, shortest nearest the corner, arriving as the colours do from the current one
 * outwards, and the custom one last, apart, as the colours keep theirs. A pick applies at once and
 * the strip stays open. The custom chip reads the days last picked and opens the calendar on them.
 */
@Composable
internal fun AnimatedVisibilityScope.UsageRangeStrip(vertical: Boolean, modifier: Modifier = Modifier) {
    val choice = LocalUsageSpan.current ?: return
    val spans = remember { listOf<UsageSpan?>(null) + UsageSpan.entries }
    val centre = remember { spans.indexOf(choice.span) }
    val reach = maxOf(centre, spans.lastIndex - centre)

    StripList(vertical = vertical, count = spans.size, modifier = modifier) { index ->
        val span = spans[index]
        val (enter, exit) = arrivingSpec(index, centre, reach, vertical)
        val motion = Modifier.animateEnterExit(enter = enter, exit = exit)
        if (span == UsageSpan.CUSTOM) {
            var picking by remember { mutableStateOf(false) }
            // Back closes the calendar: its popup does not take focus, so it cannot take Back.
            BackHandler(enabled = picking) { picking = false }
            // The chip's own box, which is what the popup stands beside.
            Box(modifier = motion) {
                StepChip(
                    label = if (vertical) span.initial else span.chip,
                    selected = choice.span == UsageSpan.CUSTOM,
                    onClick = {
                        choice.custom?.let { if (choice.span != UsageSpan.CUSTOM) choice.onSetCustom(it) }
                        picking = true
                    },
                    description = choice.custom
                        ?.let { stringResource(R.string.tracker_range_custom_set, usageHeading(UsageSpan.CUSTOM, it)) }
                        ?: stringResource(R.string.tracker_range_custom_description),
                    modifier = Modifier,
                    pencil = true,
                )
                if (picking) {
                    UsageCalendarPopup(
                        picked = choice.custom,
                        onPick = choice.onSetCustom,
                        today = remember { choice.today() },
                        weekStart = choice.weekStart,
                        vertical = vertical,
                        onDismiss = { picking = false },
                    )
                }
            }
        } else {
            StepChip(
                label = if (vertical) span.initial else span.chip,
                selected = span == choice.span,
                onClick = { choice.onSet(span) },
                description = span?.let { usageHeading(it, null) } ?: stringResource(R.string.tracker_range_none_description),
                modifier = motion,
                restWidth = if (vertical) StepChipWidth else WordChipWidth,
            )
        }
    }
}

private val WordChipWidth = 64.dp
