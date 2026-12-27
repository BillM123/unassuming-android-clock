package non.finite.time.vortex.ui.dual

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import non.finite.time.vortex.core.engine.ScreenUsage
import non.finite.time.vortex.core.engine.ScreenUse
import non.finite.time.vortex.core.engine.UsageDays
import non.finite.time.vortex.core.engine.UsageRange
import non.finite.time.vortex.core.engine.OffGoal
import non.finite.time.vortex.core.engine.offGoal
import non.finite.time.vortex.core.engine.shareOf
import non.finite.time.vortex.core.engine.UsageSpan
import non.finite.time.vortex.core.engine.UsageStretch
import non.finite.time.vortex.core.engine.liveStretch
import non.finite.time.vortex.core.engine.rangeOf
import non.finite.time.vortex.core.engine.screenUsage
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.layout.LocalPageShown
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.stopwatch.LapDividerHeight
import non.finite.time.vortex.ui.stopwatch.LapRowHeight
import non.finite.time.vortex.ui.stopwatch.OBSCURED_TIME
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import non.finite.time.vortex.ui.theme.Motion

/**
 * The use of the phone over [span], for the tracker's page (PLAN §16 step 4): the log's stretches
 * for the range, split at its edges, plus the one running now.
 *
 * Once a second while the page shows, on the second of whichever total is growing; once a minute at
 * rest. Not read here, so a tick recomposes only what draws it.
 */
@Composable
internal fun rememberUsage(
    span: UsageSpan,
    /**
     * The engine's own, not a lifecycle-bound copy. A copy stops while the app is stopped, and the
     * screen goes off after the app does: read from one, the stretch that just ended was still
     * running, its length grew all through the time off, and [UsageFloor] then held that.
     */
    inUse: StateFlow<StopwatchState>,
    down: StateFlow<StopwatchState>,
    timeSource: TimeSource,
    stretches: (UsageRange) -> Flow<List<UsageStretch>>,
    weekStart: DayOfWeek,
    /** The days a custom [span] reads. */
    custom: UsageDays? = null,
    /** The screen-off goal for one day, which a range has once for each of its days; null for none. */
    dailyGoalMs: Long? = null,
    /** False while nothing draws it, which stops the tick as a hidden page does. */
    active: Boolean = true,
): State<UsageReading> {
    val shown = LocalPageShown.current && active
    var day by remember(span, weekStart, custom) { mutableStateOf(rangeNow(span, timeSource, weekStart, custom)) }
    // Between a change of range and its rows arriving this still holds the old range's, which read
    // over the new one are a part of it: the totals step up to the new range's, never through nothing.
    // Tagged with their range, since read over the new one they leave most of it looking untracked.
    val logged by remember(day) { stretches(day).map { day to it } }.collectAsStateWithLifecycle(initialValue = null)
    val floor = remember { UsageFloor() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(UsageReading.NONE, logged, inUse, down, shown, day, dailyGoalMs, lifecycle) {
        // A stopped app is not looked at either, so it reads once per change and does not tick.
        val started = lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged()
        combine(inUse, down, started, ::Triple).collectLatest { (inUse, down, started) ->
            while (true) {
                val nowWall = timeSource.wallClockMs()
                val today = rangeNow(span, timeSource, weekStart, custom)
                if (today != day) {
                    // Keyed on the range, so this starts over with the new one's stretches.
                    day = today
                    break
                }
                val nowElapsed = timeSource.elapsedRealtimeMs()
                val live = listOfNotNull(
                    inUse.liveStretch(ScreenUse.IN_USE, nowElapsed, nowWall),
                    down.liveStretch(ScreenUse.DOWN, nowElapsed, nowWall),
                )
                val rows = logged?.second.orEmpty()
                val settled = logged?.first == day
                val totals = floor.raise(day, rows.size, screenUsage(rows + live, day))
                val offGoal = dailyGoalMs?.let { day.offGoal(it, totals, nowWall, untrackedKnown = settled) }
                value = UsageReading(
                    totals = totals,
                    off = day.shareOf(totals.offMs),
                    on = day.shareOf(totals.onMs),
                    lived = day.shareOf(nowWall - day.fromWallMs),
                    offGoal = offGoal,
                    goal = offGoal?.let { day.shareOf(it.ms) },
                    range = day,
                    settled = settled,
                )
                if (!shown || !started) break
                val growingMs = when {
                    inUse.isRunning -> totals.onMs
                    down.isRunning -> totals.offMs
                    else -> null
                }
                // At rest nothing grows but the ring's unmeasured part, which a minute's step is enough for.
                delay(if (growingMs != null) 1_000L - growingMs % 1_000L else 60_000L - nowWall % 60_000L)
            }
        }
    }
}

/**
 * What the tracker's page shows of a range: its [totals] for the panel, and for the ring the same as
 * shares of the whole range — [off], [on], and how much of the range has been lived at all ([lived]).
 * The screen-off goal for the range is [offGoal], and [goal] as its share once moved back for
 * untracked time; null without one.
 */
internal data class UsageReading(
    val totals: ScreenUsage,
    val off: Float,
    val on: Float,
    val lived: Float,
    val offGoal: OffGoal? = null,
    val goal: Float? = null,
    /** The range read; null before the first reading. */
    val range: UsageRange? = null,
    /** Read from [range]'s own rows, not the last range's still standing in for them. */
    val settled: Boolean = false,
) {
    /** Read off the lengths, not the shares, which are rounded. */
    val goalReached: Boolean get() = offGoal != null && totals.offMs >= offGoal.ms

    /** Reaching the goal is being on pace too. */
    val goalOnPace: Boolean get() = offGoal?.onPace == true

    companion object {
        val NONE = UsageReading(ScreenUsage.NONE, 0f, 0f, 0f)
    }
}

private fun rangeNow(
    span: UsageSpan,
    timeSource: TimeSource,
    weekStart: DayOfWeek,
    custom: UsageDays?,
): UsageRange = rangeOf(
    span = span,
    nowWallMs = timeSource.wallClockMs(),
    zone = ZoneId.systemDefault(),
    weekStart = weekStart,
    custom = custom,
)

/** The day the locale begins its week on. */
internal fun localeWeekStart(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

/**
 * **A range's totals only grow**, and are held to that: at a handover the stretch just ended is for
 * a moment in neither place — no longer running, not yet in the log — and the total dipped by it.
 * Let go for another range, and when the log loses rows, which is history being cleared.
 */
private class UsageFloor {
    private var day: UsageRange? = null
    private var rows = 0
    private var usage = ScreenUsage.NONE

    fun raise(day: UsageRange, rows: Int, read: ScreenUsage): ScreenUsage {
        val held = if (day == this.day && rows >= this.rows) {
            ScreenUsage(
                onMs = maxOf(read.onMs, usage.onMs),
                offMs = maxOf(read.offMs, usage.offMs),
                turnedOn = maxOf(read.turnedOn, usage.turnedOn),
            )
        } else {
            read
        }
        this.day = day
        this.rows = rows
        usage = held
        return held
    }
}

/**
 * The tracker's panel: a range's totals under its [heading], in the lap list's rows since it stands
 * where a stopwatch's laps do. [usage] is read here, so the second's tick redraws these rows and
 * nothing above them.
 *
 * A total whose side is running is hidden with the clock ([onHidden], [offHidden]): it grows second
 * for second with the stretch the clock is hiding. How often the screen came on says nothing of that,
 * nor does the goal, which is the user's own figure.
 *
 * **The last row is the screen-off goal and the way to set it** ([onSetGoal] opens the picker): the
 * panel is already about the range being looked at, so the goal needs no tile of its own.
 */
@Composable
internal fun ScreenUsagePanel(
    heading: String,
    usage: () -> UsageReading,
    onHidden: Boolean,
    offHidden: Boolean,
    onSetGoal: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Taken off its height under a stacked clock while the corner's strip is out, as a lap list gives
     * up its cap: the clock moves down into the room and keeps its size.
     */
    shortenBy: Dp = 0.dp,
) {
    val reading = usage()
    val read = reading.totals
    val scroll = rememberScrollState()
    // Only scrolls while shortened; then the cut edge fades.
    val topFade by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, label = "usageTopFade")
    val bottomFade by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, label = "usageBottomFade")
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .then(if (shortenBy > 0.dp) Modifier.shortenedBy(shortenBy) else Modifier)
            .fadingEdges(topFade, bottomFade)
            .verticalScroll(scroll),
    ) {
        // The new range's name comes up from the rows it is about to change; the old one leaves upwards.
        AnimatedContent(
            targetState = heading,
            transitionSpec = {
                (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 })
            },
            label = "usageHeading",
        ) { shown ->
            Text(
                text = shown,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        UsageRow(
            stringResource(R.string.notification_screen_on),
            if (onHidden) OBSCURED_TIME else formatElapsedCoarse(read.onMs),
        )
        UsageRow(
            stringResource(R.string.notification_screen_off),
            if (offHidden) OBSCURED_TIME else formatElapsedCoarse(read.offMs),
        )
        UsageRow(
            stringResource(R.string.tracker_turned_on),
            pluralStringResource(R.plurals.tracker_turned_on_times, read.turnedOn, read.turnedOn),
        )
        // Without a goal the row is the stopwatch's "Add a goal": the way in, in the live colour.
        AnimatedContent(
            targetState = reading.offGoal,
            contentKey = { it != null },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "usageGoalRow",
        ) { offGoal ->
            if (offGoal == null) {
                SetGoalRow(onClick = onSetGoal)
            } else {
                // The ring's colour for on pace, fading as the ring's does.
                val valueColor by animateColorAsState(
                    if (reading.goalOnPace) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
                    tween(PaceFadeMs, easing = FastOutSlowInEasing),
                    label = "usageGoalValue",
                )
                UsageRow(
                    label = stringResource(R.string.tracker_off_goal),
                    value = formatElapsedCoarse(offGoal.ms),
                    approximate = offGoal.adjusted,
                    divider = false,
                    valueColor = valueColor,
                    onClick = onSetGoal,
                    onClickLabel = stringResource(R.string.tracker_off_goal_change),
                )
            }
        }
    }
}

/** The goal list's "Add a goal" row, for the tracker's one goal. */
@Composable
private fun SetGoalRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(LapRowHeight).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.tracker_off_goal_set),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun UsageRow(
    label: String,
    value: String,
    divider: Boolean = true,
    valueColor: Color = Color.Unspecified,
    /**
     * The value was moved back for untracked time: a `≈` before it, in the colour of the ring's
     * untracked part, which is what moved it. Not a tint of the value, whose colour says on pace.
     */
    approximate: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(LapRowHeight)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Grows out leftwards from the figure, which stays where it is at the row's end.
            AnimatedVisibility(
                visible = approximate,
                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                Text(
                    text = "≈ ",
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.untracked,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace,
                color = valueColor,
            )
        }
    }
    if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = LapDividerHeight)
}

/** As tall as its content less [reduction]: measured, so no figure for the content's height is kept. */
private fun Modifier.shortenedBy(reduction: Dp): Modifier = layout { measurable, constraints ->
    val natural = measurable.maxIntrinsicHeight(constraints.maxWidth)
    val height = (natural - reduction.roundToPx()).coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

// The ring's colour change, so the row and the ring turn together.
private const val PaceFadeMs = Motion.LayoutMs
