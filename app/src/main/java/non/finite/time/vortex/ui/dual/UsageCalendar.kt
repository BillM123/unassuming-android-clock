package non.finite.time.vortex.ui.dual

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import non.finite.time.vortex.core.engine.UsageDays
import non.finite.time.vortex.ui.colour.BesideAnchor
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.colour.PopupGap
import non.finite.time.vortex.ui.colour.PopupMs
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalLocale

/**
 * The calendar a custom range is picked on (PLAN §20), in a popup beside the chip it opens from, as
 * the colour ring opens beside its swatch: no scrim and not focusable, since the totals and the ring
 * behind are what the pick changes.
 *
 * **Two taps are a range**, its first day and its last in either order, applied at the second; the
 * popup stays open to pick again. Days still to come cannot be picked: nothing was measured in them.
 */
@Composable
internal fun UsageCalendarPopup(
    picked: UsageDays?,
    onPick: (UsageDays) -> Unit,
    today: LocalDate,
    weekStart: DayOfWeek,
    vertical: Boolean,
    onDismiss: () -> Unit,
) {
    val gap = with(LocalDensity.current) { PopupGap.roundToPx() }
    val position = remember(vertical, gap) { BesideAnchor(vertical, gap) }
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val locale = LocalLocale.current.platformLocale
    val monthTitle = remember(locale) { MonthTitle.withLocale(locale) }

    // The first tap, waiting for the second. Until then the range already picked still stands.
    var pending by remember { mutableStateOf<LocalDate?>(null) }
    val thisMonth = YearMonth.from(today)
    var month by remember {
        mutableStateOf(picked?.let { YearMonth.from(LocalDate.ofEpochDay(it.lastEpochDay)) } ?: thisMonth)
    }
    // What the second tap made, shown at once: the stored days follow a moment later, and until they
    // did the first day's circle went out and came back as a cap.
    var chosen by remember(picked) { mutableStateOf(picked) }
    val marked = pending?.let { it..it }
        ?: chosen?.let { LocalDate.ofEpochDay(it.firstEpochDay)..LocalDate.ofEpochDay(it.lastEpochDay) }

    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
    ) {
        AnimatedVisibility(
            visibleState = shown,
            // Out of the chip, as the colour ring grows out of its swatch.
            enter = fadeIn(tween(PopupMs)) + scaleIn(
                tween(PopupMs, easing = FastOutSlowInEasing),
                initialScale = 0.85f,
                transformOrigin = if (vertical) TransformOrigin(1f, 0.5f) else TransformOrigin(0.5f, 0f),
            ),
        ) {
            // The timer's scheme before pure black flattens it, as the colour ring's card is.
            val card = timerColorSchemeTarget(seed = LocalTimerColour.current?.colour, pureBackground = false)
            MaterialTheme(colorScheme = card) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = card.surfaceContainerHigh,
                    contentColor = card.onSurface,
                    shadowElevation = 6.dp,
                ) {
                    Column(modifier = Modifier.padding(12.dp).width(DayCell * 7)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { month = month.minusMonths(1) }) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.tracker_calendar_earlier))
                            }
                            AnimatedContent(
                                targetState = month,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                modifier = Modifier.weight(1f),
                                label = "calendarTitle",
                            ) { titled ->
                                Text(
                                    text = titled.format(monthTitle),
                                    style = MaterialTheme.typography.titleSmall,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < thisMonth) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.tracker_calendar_later))
                            }
                        }
                        Row {
                            repeat(7) { column ->
                                Text(
                                    text = weekStart.plus(column.toLong()).getDisplayName(TextStyle.NARROW, locale),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(DayCell).padding(vertical = 4.dp),
                                )
                            }
                        }
                        // A later month comes in from the right and an earlier one from the left.
                        AnimatedContent(
                            targetState = month,
                            transitionSpec = {
                                val forward = if (targetState > initialState) 1 else -1
                                (fadeIn() + slideInHorizontally { forward * it / 2 }) togetherWith
                                    (fadeOut() + slideOutHorizontally { -forward * it / 2 })
                            },
                            label = "calendarMonth",
                        ) { shownMonth ->
                            MonthGrid(
                                month = shownMonth,
                                weekStart = weekStart,
                                today = today,
                                marked = marked,
                                pending = pending,
                                onDay = { day ->
                                    val first = pending
                                    if (first == null) {
                                        pending = day
                                    } else {
                                        val days = UsageDays(minOf(first, day).toEpochDay(), maxOf(first, day).toEpochDay())
                                        pending = null
                                        chosen = days
                                        onPick(days)
                                    }
                                },
                            )
                        }
                        Text(
                            text = stringResource(
                                if (pending == null) R.string.tracker_calendar_first else R.string.tracker_calendar_last,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Always six rows, so the popup does not change height from one month to the next. */
@Composable
private fun MonthGrid(
    month: YearMonth,
    weekStart: DayOfWeek,
    today: LocalDate,
    marked: ClosedRange<LocalDate>?,
    pending: LocalDate?,
    onDay: (LocalDate) -> Unit,
) {
    val lead = (month.atDay(1).dayOfWeek.value - weekStart.value + 7) % 7
    Column {
        repeat(6) { row ->
            Row {
                repeat(7) { column ->
                    val number = row * 7 + column - lead + 1
                    if (number in 1..month.lengthOfMonth()) {
                        val date = month.atDay(number)
                        Day(date = date, today = today, marked = marked, pending = date == pending, onClick = onDay)
                    } else {
                        Spacer(Modifier.size(DayCell))
                    }
                }
            }
        }
    }
}

/**
 * **An end of the range is a cap, and one day alone a circle.** The first tap puts a circle down;
 * at the second it opens towards the other end, its inner corners going nearly square, and the band
 * between the two comes in under it. Drawn here and not Material's connected buttons, which this
 * version of the library does not have settled.
 *
 * The first tap's circle is in the celebration colour and the second turns it back, so a single
 * day reads as picked or still waiting. The fill is always drawn and only its colour says whether
 * a day is marked, so it fades in and out rather than appearing.
 */
@Composable
private fun Day(
    date: LocalDate,
    today: LocalDate,
    marked: ClosedRange<LocalDate>?,
    pending: Boolean,
    onClick: (LocalDate) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val first = marked != null && date == marked.start
    val last = marked != null && date == marked.endInclusive
    val inside = marked != null && date in marked
    val alone = first && last
    val ahead = date > today
    val cap by animateFloatAsState(if ((first || last) && !alone) 1f else 0f, CapMotion, label = "dayCap")
    val band by animateFloatAsState(if (inside && !alone) 1f else 0f, CapMotion, label = "dayBand")
    // Transparent primary rather than Transparent, which is black at zero alpha and would grey the fade.
    val fill by animateColorAsState(
        when {
            pending -> scheme.tertiary
            first || last -> scheme.primary
            else -> scheme.primary.copy(alpha = 0f)
        },
        ColourMotion,
        label = "dayFill",
    )
    val ink by animateColorAsState(
        when {
            pending -> scheme.onTertiary
            first || last -> scheme.onPrimary
            inside -> scheme.onSecondaryContainer
            else -> scheme.onSurface
        },
        ColourMotion,
        label = "dayInk",
    )
    // A dropped end closes back the way it opened while it fades, instead of snapping to a circle.
    var openedRight by remember { mutableStateOf(true) }
    if (first && !alone) openedRight = true else if (last && !alone) openedRight = false
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(DayCell)
            .drawBehind {
                val inset = DayInset.toPx()
                val radius = size.minDimension / 2f - inset
                val middle = size.width / 2f
                // The band joining the two ends: whole under a day between them, from the middle
                // under an end, so the cap's inner corners round off over it and not over nothing.
                if (band > 0f) {
                    val from = if (first) middle else 0f
                    val to = if (last) middle else size.width
                    drawRect(
                        color = scheme.secondaryContainer,
                        topLeft = Offset(from, inset),
                        size = Size(to - from, size.height - 2 * inset),
                        alpha = band,
                    )
                }
                if (date == today && !(first || last || pending)) {
                    drawCircle(scheme.outline, radius, style = Stroke(1.dp.toPx()))
                }
                if (fill.alpha > 0f) {
                    val outer = CornerRadius(radius)
                    val inner = CornerRadius(radius + (CapInnerCorner.toPx() - radius) * cap)
                    // Opens towards the other end: the first day to the right, the last to the left.
                    val opensRight = openedRight
                    val opensLeft = !openedRight
                    val shape = RoundRect(
                        left = if (opensLeft) (middle - radius) * (1f - cap) else middle - radius,
                        top = inset,
                        right = if (opensRight) middle + radius + (size.width - middle - radius) * cap else middle + radius,
                        bottom = size.height - inset,
                        topLeftCornerRadius = if (opensLeft) inner else outer,
                        bottomLeftCornerRadius = if (opensLeft) inner else outer,
                        topRightCornerRadius = if (opensRight) inner else outer,
                        bottomRightCornerRadius = if (opensRight) inner else outer,
                    )
                    drawPath(Path().apply { addRoundRect(shape) }, fill)
                }
            }
            .clip(CircleShape)
            .clickable(enabled = !ahead, role = Role.Button) { onClick(date) }
            .semantics { contentDescription = date.format(SpokenDay) },
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = ink.copy(alpha = if (ahead) 0.38f else 1f),
        )
    }
}

private val DayCell = 36.dp
private val DayInset = 3.dp
private val CapInnerCorner = 4.dp
private val CapMotion = Motion.small<Float>()
private val ColourMotion = Motion.small<Color>()
private val MonthTitle = DateTimeFormatter.ofPattern("LLLL yyyy")
private val SpokenDay = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
