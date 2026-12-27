package non.finite.time.vortex.ui.stopwatch

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.layout.BoxWithAnswer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import java.text.DateFormatSymbols
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Setting a goal: one cylinder per unit (PLAN §13b.5).
 *
 * **Separate cylinders for hours, minutes and seconds**, side by side behind one cutout. A single
 * cylinder means scrolling through sixty seconds to move a minute and through an hour of minutes to
 * move an hour, which is the thing that makes this gesture unbearable everywhere it is done badly.
 *
 * Chosen substantially for the motion. A cylinder has a *physical position*, so a value scrolled past
 * can be scrolled back to and is in the same place when it gets there; a list of numbers that merely
 * changes makes no such promise. The rotation is faked the honest way — items scale and fade with
 * their distance from the centre — because the only thing that has to read as a cylinder is the
 * behaviour, and a real 3D projection would cost a graphics layer per row for the same result.
 *
 * The hours cylinder stays (decided 2026-09-17) although it reads zero almost always: this app is
 * headed for session-length timing, where a two-hour target is ordinary. It is narrower than the
 * other two rather than absent, which is the compromise §13b.5 left open.
 */
@Composable
internal fun GoalPicker(
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    modifier: Modifier = Modifier,
    initialHours: Int = 0,
    initialMinutes: Int = 5,
    initialSeconds: Int = 0,
    /**
     * What the confirm button says. The only thing that distinguishes editing a goal from setting one
     * (PLAN §13e.2): the wheels are already the goal's own value, so the sheet is otherwise the same
     * sheet and does not need to announce which of the two it is.
     */
    confirmLabel: String = stringResource(R.string.action_set),
    /** What the sheet is setting: a goal's alert, a countdown's length, the time a press adds. */
    title: String = stringResource(R.string.goal_picker_title),
    /** Without, for amounts that never reach an hour, such as a countdown's add-time step. */
    withHours: Boolean = true,
    /**
     * A time of day rather than an amount: hours and minutes, midnight allowed, no units, and the
     * hours as the clock reads them — `7 PM` under a 12-hour clock.
     */
    timeOfDay: Boolean = false,
    /** A line under the title about the value on the wheels, kept up as they turn. */
    subtitle: ((targetMs: Long) -> String)? = null,
    /** Without, for amounts a second is nothing to, such as a day's screen-off goal. */
    withSeconds: Boolean = true,
    /** Takes the value away altogether, where there is one to take: a button apart from the other two. */
    onClear: (() -> Unit)? = null,
) {
    val hours = rememberCylinderState(if (withHours) initialHours else 0, count = 24)
    val minutes = rememberCylinderState(initialMinutes, count = 60)
    val seconds = rememberCylinderState(if (timeOfDay || !withSeconds) 0 else initialSeconds, count = 60)
    val twelveHour = timeOfDay && !DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalLocale.current.platformLocale
    val twelveHourLabel = remember(locale) {
        val amPm = DateFormatSymbols.getInstance(locale).amPmStrings
        { hour: Int -> twelveHourText(hour, amPm) }
    }

    val targetMs = remember(hours.value, minutes.value, seconds.value) {
        val counted = if (timeOfDay || !withSeconds) 0 else seconds.value
        ((if (withHours) hours.value else 0) * 3_600L + minutes.value * 60L + counted) * 1_000L
    }

    // No surface of its own: the sheet that hosts this provides it, along with the scrim, the drag
    // handle and the back gesture. Hand-rolling those would have been three behaviours to get wrong
    // for the sake of a container, when the only thing here that had to be built is the wheels.
    PickerArrangement(
        modifier = modifier,
        header = { PickerHeader(title, subtitle?.invoke(targetMs)) },
        // [ui] Weights, not intrinsic widths. A cylinder is a LazyColumn, which takes every pixel
        // it is offered — so three of them side by side with no width each all claimed the full
        // row and shoved their unit labels against the right edge, with the later wheels pushed
        // off it entirely. Dividing the row explicitly is the fix, and it is also how the hours
        // wheel gets to be narrower (§13b.5) without a hardcoded dp.
        wheels = {
            if (timeOfDay) {
                Cylinder(
                    state = hours,
                    label = ":",
                    modifier = Modifier.weight(1f),
                    text = if (twelveHour) twelveHourLabel else ::twoDigits,
                )
                Cylinder(state = minutes, label = "", modifier = Modifier.weight(1f))
            } else {
                if (withHours) {
                    Cylinder(
                        state = hours,
                        label = "h",
                        // Narrower: it reads zero almost always, so it gives the space to the two units
                        // that actually get used.
                        modifier = Modifier.weight(HoursCylinderWeight),
                    )
                }
                Cylinder(state = minutes, label = "m", modifier = Modifier.weight(1f))
                if (withSeconds) Cylinder(state = seconds, label = "s", modifier = Modifier.weight(1f))
            }
        },
        buttons = { beside ->
            PickerButtons(
                beside = beside,
                onClear = onClear,
                onDismiss = onDismiss,
                confirmLabel = confirmLabel,
                // A goal at zero is reached the instant it is created, which is not a thing anyone
                // can have meant — `Goals.of` drops it anyway, so this is only stopping the button
                // from looking like it worked. Midnight is a time like any other.
                confirmEnabled = timeOfDay || targetMs > 0L,
                onConfirm = { onConfirm(targetMs) },
            )
        },
    )
}

/**
 * A picker sheet's state: open or closed, never half open, because a picker's buttons are at its
 * bottom. Half open, a landscape sheet hid them below the screen and took the wheels' upward drags.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberPickerSheetState(): SheetState =
    rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

/**
 * [GoalPicker]'s sheet with one wheel, of percent: a pair's target share. The goal picker's housing
 * and buttons, so the two sheets cannot drift apart. Zero is on the wheel, which wraps, but is not
 * a target anyone can have meant, so it cannot be set.
 */
@Composable
internal fun PercentPicker(
    initial: Int,
    title: String,
    /** A line under the title about the value on the wheel, kept up as it turns. */
    subtitle: (percent: Int) -> String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val wheel = rememberCylinderState(initial.coerceIn(0, 99), count = 100)
    val percent = wheel.value
    PickerArrangement(
        modifier = modifier,
        header = { PickerHeader(title, subtitle(percent)) },
        wheels = { Cylinder(state = wheel, label = "%", modifier = Modifier.weight(1f)) },
        buttons = { beside ->
            PickerButtons(
                beside = beside,
                onClear = onClear,
                onDismiss = onDismiss,
                confirmLabel = stringResource(R.string.action_set),
                confirmEnabled = percent > 0,
                onConfirm = { onConfirm(percent) },
            )
        },
    )
}

/**
 * A picker's title, wheels and buttons, stacked — or, where the stack does not fit the height it is
 * given, the title across the top and the buttons beside the wheels. A landscape phone's sheet is that
 * case: stacked, it pushed the buttons off the bottom of the screen. Chosen by measuring, as
 * `TimerLayout` is, so split-screen gets what its shape deserves. The wheels' states are the caller's,
 * so a change of arrangement keeps them.
 */
@Composable
private fun PickerArrangement(
    header: @Composable () -> Unit,
    wheels: @Composable RowScope.() -> Unit,
    buttons: @Composable (beside: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithAnswer(ask = { maxHeight < StackedPickerHeight }, modifier = modifier.fillMaxWidth()) { beside ->
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            header()
            if (beside) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Housing(wheels, Modifier.weight(1f))
                    Box(Modifier.padding(start = 24.dp)) { buttons(true) }
                }
            } else {
                Housing(wheels)
                Box(Modifier.padding(top = 16.dp)) { buttons(false) }
            }
        }
    }
}

@Composable
private fun PickerHeader(title: String, subtitle: String?) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(bottom = if (subtitle == null) 12.dp else 2.dp),
    )
    if (subtitle != null) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

/**
 * [ui] One cutout behind every cylinder. The window is drawn once, behind all of them, so they read
 * as wheels in a single housing rather than separate controls that happen to be adjacent.
 */
@Composable
private fun Housing(wheels: @Composable RowScope.() -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CylinderItemHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(CylinderHeight),
            verticalAlignment = Alignment.CenterVertically,
            content = wheels,
        )
    }
}

/**
 * Cancel and confirm, with clear set apart where there is a value to take away. In a row under the
 * wheels; beside them, a column the wheels' height, confirm first and clear at the foot.
 */
@Composable
private fun PickerButtons(
    beside: Boolean,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit,
    confirmLabel: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
) {
    if (beside) {
        Column(
            modifier = Modifier.height(CylinderHeight).width(IntrinsicSize.Max),
            verticalArrangement = Arrangement.Center,
        ) {
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.fillMaxWidth()) {
                Text(confirmLabel)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel))
            }
            if (onClear != null) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_clear))
                }
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (onClear != null) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.action_clear)) }
                Spacer(Modifier.weight(1f))
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.padding(start = 8.dp)) {
                Text(confirmLabel)
            }
        }
    }
}

/**
 * One wheel, with its unit beside it.
 *
 * A `LazyColumn` with a snapping fling, and **content padding rather than blank rows** for the space
 * above and below: spacer items would have shifted every index by one, which is the sort of off-by-one
 * that only shows up as a picker setting a goal one second away from the one you chose.
 *
 * **It wraps** (PLAN §13d.5, reversing §13b.5). The earlier reasoning — a goal has a smallest and a
 * largest value, and spinning past 59 back to 0 hides that the wheel has ends — turned out to be an
 * argument about a thing the user is not asking. Nobody reaching for 58 seconds wants to be told that
 * 59 is where the list stops; they want to go back two. The ends are only real for hours, and 23 is
 * not a number anyone is scrolling toward.
 *
 * Faked the way every wrapping wheel is: the list is the values repeated many times over and the row
 * shows `index mod count`, with the wheel starting deep enough into the middle that no fling can
 * reach either end. The indices are therefore no longer the values, and [CylinderState] is the only
 * place that knows it.
 */
@Composable
private fun Cylinder(
    state: CylinderState,
    label: String,
    modifier: Modifier = Modifier,
    text: (Int) -> String = ::twoDigits,
) {
    Box(modifier = modifier.height(CylinderHeight)) {
        LazyColumn(
            state = state.listState,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state.listState),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(vertical = CylinderItemHeight * PaddingItems),
            // The digits centre in what is left after the unit, so the two do not overlap on a narrow
            // wheel and the whole row still reads as "00 h  05 m  00 s".
            modifier = Modifier.fillMaxWidth().padding(end = UnitLabelWidth),
        ) {
            items(count = state.itemCount, key = { it }) { index ->
                // [ui] Distance from the centre, in rows. This is the whole cylinder illusion: rows
                // shrink and fade as they turn away, so the wheel has a near face and a far one.
                // Measured in *indices* rather than values, which is the same number until the wheel
                // wraps and then is the only one that stays continuous.
                val distance = abs(state.centredIndexFloat - index)
                val nearness = (1f - distance / (PaddingItems + 1)).coerceIn(0f, 1f)

                Box(
                    modifier = Modifier
                        .height(CylinderItemHeight)
                        .graphicsLayer {
                            alpha = 0.25f + 0.75f * nearness
                            val scale = 0.7f + 0.3f * nearness
                            scaleX = scale
                            scaleY = scale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text(index.mod(state.count)),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 26.sp,
                        ),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // [ui] The unit sits in the housing, not on the wheel: it names what the cutout is showing,
        // and a label that scrolled away with the digits would be naming nothing. Pinned to the
        // vertical centre, which is where the cutout is.
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(UnitLabelWidth),
        )
    }
}

/**
 * A cylinder's position, as both the settled value and the continuous one.
 *
 * Two readings of the same scroll, and both are needed: [value] is what the picker will set, and
 * [centredIndexFloat] is what the rows shade themselves against — rounding that to an index would
 * make the whole wheel snap its shading between rows instead of turning.
 */
private class CylinderState(val listState: LazyListState, val count: Int) {
    /**
     * The values repeated [Loops] times, and the index the wheel starts at — halfway, so there are
     * [Loops] / 2 turns of headroom in each direction. A fling covers a few dozen rows at most, so
     * "many turns" and "endless" are the same thing from inside the cutout.
     */
    val itemCount = count * Loops
    val startIndex = count * (Loops / 2)

    /**
     * Measured from the laid-out items rather than computed from `firstVisibleItemIndex`.
     *
     * The obvious version — index plus scroll offset over row height — is **wrong once there is
     * content padding**, because the padding is part of the scrollable range and those two properties
     * do not say how much of it has been consumed. It reads correctly at rest at the top and drifts
     * by two rows everywhere else, which is exactly the sort of thing that looks fine in a screenshot
     * and sets the wrong goal. Asking the layout where the rows actually are needs no assumption
     * about padding at all.
     */
    val centredIndexFloat: Float
        get() {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return 0f
            if (first.size == 0) return first.index.toFloat()
            val viewportCentre = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            val firstCentre = first.offset + first.size / 2f
            return first.index + (viewportCentre - firstCentre) / first.size
        }

    /** Wrapped, because the index no longer is the value. `mod` rather than `%`: never negative. */
    val value: Int
        get() = Math.round(centredIndexFloat).mod(count)
}

@Composable
private fun rememberCylinderState(initial: Int, count: Int): CylinderState {
    // Set as the list's *initial* anchor rather than scrolled to. A LazyColumn reaches a distant
    // index by composing its way there one row at a time, so `scrollBy` across half a wheel of loops
    // would measure thousands of rows in a single pass — at the moment the sheet is animating open.
    // As the initial position it costs nothing: the first measure simply starts there.
    val startIndex = count * (Loops / 2) + initial
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val state = remember(listState, count) { CylinderState(listState, count) }
    val itemHeightPx = with(LocalDensity.current) { CylinderItemHeight.toPx() }

    // [ui] **Then corrected from where the layout actually put it.** "First visible item" and "the
    // item in the cutout" differ by the content padding, and by how the list treats that padding at
    // the very top versus anywhere else — which is the same trap [centredIndexFloat] exists to avoid,
    // and the reason this asks the layout rather than doing the arithmetic. The correction is a row
    // or two, so it costs a row or two of composition.
    //
    // Guarded by a saveable flag because `rememberLazyListState` restores its own position: without
    // it, a rotation with the sheet open would drag the wheel back to the value it opened at.
    var aligned by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state) {
        if (aligned) return@LaunchedEffect
        snapshotFlow { state.listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        val error = startIndex - state.centredIndexFloat
        if (abs(error) > 0.01f) state.listState.scrollBy(error * itemHeightPx)
        aligned = true
    }

    return state
}

private fun twoDigits(value: Int) = value.toString().padStart(2, '0')

/**
 * One wheel through the day rather than an AM/PM wheel beside it: 11 PM turns over into 12 AM.
 * [amPm] is the locale's two markers, as `DateFormatSymbols.amPmStrings` gives them.
 */
private fun twelveHourText(hour: Int, amPm: Array<String>) =
    "${if (hour % 12 == 0) 12 else hour % 12} ${amPm[if (hour < 12) 0 else 1]}"

private val CylinderItemHeight = 44.dp
private const val PaddingItems = 2

// [ui] How many times the values repeat. 200 turns of a 60-value wheel is 12,000 rows, which a
// LazyColumn holds for nothing and a thumb cannot reach the end of — the wheel starts in the middle,
// leaving 100 turns each way against a fling that covers a few dozen rows.
private const val Loops = 200
private val CylinderHeight = CylinderItemHeight * (PaddingItems * 2 + 1)

// The wheels plus a title, a subtitle and the button row, roughly: below this, the stack is clipped.
private val StackedPickerHeight = CylinderHeight + 128.dp
private const val HoursCylinderWeight = 0.8f
private val UnitLabelWidth = 14.dp
