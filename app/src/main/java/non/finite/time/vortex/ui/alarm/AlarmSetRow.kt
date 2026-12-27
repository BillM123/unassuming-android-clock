package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import non.finite.time.vortex.R
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmSet
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget

/** Goes to another alarm's page: the pager slides to it, or the alarm list opens it instead. */
internal val LocalOpenAlarm = staticCompositionLocalOf<(TimerId) -> Unit> { {} }

/** What an alarm page needs of the other alarms to show those sharing its time (PLAN §21). */
@Immutable
class AlarmSetSource(
    val alarms: List<Alarm>,
    val names: Map<TimerId, String>,
    val colours: Map<TimerId, Int>,
    val pureBackground: Boolean,
    val annoyingAlarms: Boolean,
    val onSetWinner: (set: List<TimerId>, winner: TimerId?, atWallMs: Long) -> Unit,
)

/**
 * The alarms sharing [alarm]'s time, under its days (PLAN §21): `[shuffle this | others]`. Closed: the
 * arrows, this alarm's dot, a divider, a dot per other alarm of the next ring's set in its colour, and
 * small grey dots for those at this time on other days. The arrows lie straight when there is no draw
 * next time, and a chosen winner's dot is ringed. Open, each dot grows into a chip with its name: a
 * tap makes it the winner, a hold goes to its page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlarmSetRow(
    alarm: Alarm,
    set: AlarmSet,
    source: AlarmSetSource,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val openAlarm = LocalOpenAlarm.current
    val progress = animateFloatAsState(if (open) 1f else 0f, Motion.move(), label = "alarmSet")
    val canOpen = set.members.size > 1
    val straight = animateFloatAsState(if (!canOpen || set.winner != null) 1f else 0f, Motion.move(), label = "alarmSetArrows")
    // Grey only where there is nothing to open; a chosen winner is said by the arrows, not by dimming.
    val iconTint by animateColorAsState(
        if (canOpen) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline,
        Motion.small(),
        label = "alarmSetIcon",
    )
    val description = pluralStringResource(R.plurals.alarm_set_description, set.members.size, set.members.size)
    // Its own group's first (PLAN §22): nothing drawn between, only kept together, beside it.
    val others = set.members.filter { it != alarm.id }.sortedWith(
        compareBy(
            { id -> alarm.group == null || source.alarms.firstOrNull { it.id == id }?.group != alarm.group },
            { id -> source.alarms.indexOfFirst { it.id == id } },
        ),
    )

    // Closed, the whole row is one target, a finger's height and wider than the dots; the icon and the
    // chips take taps of their own only once open, so nothing inside stands in the way of the row's.
    val showLabel = stringResource(R.string.alarm_set_show)
    val hideLabel = stringResource(R.string.alarm_set_hide)
    val chooseLabel = stringResource(R.string.alarm_set_choose)
    val unchooseLabel = stringResource(R.string.alarm_set_unchoose)
    val openLabel = stringResource(R.string.alarm_set_open)

    @Composable
    fun Member(id: TimerId) {
        val member = source.alarms.firstOrNull { it.id == id } ?: return
        val scheme = timerColorSchemeTarget(source.colours[id], source.pureBackground)
        val chosen = set.winner == id
        val self = id == alarm.id
        SetChip(
            progress = progress,
            colour = scheme.primary,
            onColour = scheme.onPrimary,
            softColour = scheme.primaryContainer,
            onSoftColour = scheme.onPrimaryContainer,
            label = source.names[id] ?: daysLabel(member.days, locale),
            chosen = chosen,
            modifier = if (!open) Modifier else Modifier
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = if (chosen) unchooseLabel else chooseLabel,
                    onLongClickLabel = if (self) null else openLabel,
                    onLongClick = if (self) null else { { openAlarm(id) } },
                    onClick = {
                        val at = set.atWallMs ?: return@combinedClickable
                        source.onSetWinner(set.members, if (chosen) null else id, at)
                    },
                )
                .semantics { selected = chosen },
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (canOpen && !open) {
                    Modifier.clickable(onClickLabel = showLabel, role = Role.Button) { onOpenChange(true) }
                } else {
                    Modifier
                },
            )
            .heightIn(min = TouchHeight)
            .padding(horizontal = 12.dp)
            .semantics { if (canOpen) contentDescription = description },
    ) {
        SetArrows(
            straight = straight,
            tint = iconTint,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .then(if (open) Modifier.clickable(onClickLabel = hideLabel, role = Role.Button) { onOpenChange(false) } else Modifier)
                .padding(4.dp)
                .size(IconSize),
        )
        Member(alarm.id)
        if (others.isNotEmpty() || set.elsewhere.isNotEmpty()) SetDivider(progress)
        for (id in others) Member(id)
        val elsewhere = MaterialTheme.colorScheme.outline
        for (id in set.elsewhere) {
            Box(
                Modifier
                    .padding(start = Gap)
                    .size(ElsewhereSize)
                    .drawBehind { drawCircle(elsewhere) },
            )
        }
    }
}

/**
 * Two arrows, crossed at [straight] 0 (a draw decides the next ring) and lying parallel at 1 (it is
 * decided). Drawn rather than an icon so the one can turn into the other: each arrow's tail slides
 * across while its head stays, and the gap where the lower crosses under the upper closes as they part.
 */
@Composable
private fun SetArrows(straight: State<Float>, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                val unit = size.width / 24f
                val stroke = 2f * unit
                val s = (1f - straight.value) * 8f
                fun arrow(tailY: Float, headY: Float) = Path().apply {
                    moveTo(3f * unit, tailY * unit)
                    lineTo(7f * unit, tailY * unit)
                    lineTo(15f * unit, headY * unit)
                    lineTo(21f * unit, headY * unit)
                    moveTo(17.5f * unit, (headY - 3.5f) * unit)
                    lineTo(21f * unit, headY * unit)
                    lineTo(17.5f * unit, (headY + 3.5f) * unit)
                }
                val style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val under = arrow(tailY = 16f - s, headY = 16f)
                val over = arrow(tailY = 8f + s, headY = 8f)
                drawPath(under, tint, style = style)
                // Fades out before the two stop crossing, half-way, so it never bites the parted arrow.
                val gap = (1f - 2f * straight.value).coerceIn(0f, 1f)
                if (gap > 0f) {
                    val crossing = Path().apply {
                        moveTo(7f * unit, (8f + s) * unit)
                        lineTo(15f * unit, 8f * unit)
                    }
                    drawPath(crossing, Color.Black.copy(alpha = gap), style = Stroke(stroke * 3f), blendMode = BlendMode.DstOut)
                }
                drawPath(over, tint, style = style)
            },
    )
}

/** Between this alarm and the others: as tall as a dot closed and as a chip open. */
@Composable
private fun SetDivider(progress: State<Float>) {
    // outline, not outlineVariant: the variant is lost on a pure black background.
    val colour = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .padding(start = Gap)
            .layout { measurable, _ ->
                val height = lerp(DotSize.toPx(), DividerOpenHeight.toPx(), progress.value).toInt()
                val width = DividerWidth.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .drawBehind { drawRect(colour) },
    )
}

/**
 * One alarm of the set: a dot at [progress] 0, its chip at 1, every frame between a real layout. Open,
 * filled with [colour] while [chosen] and with the softer [softColour] otherwise, as the day buttons
 * above are filled while on; closed, a chosen one is ringed.
 */
@Composable
private fun SetChip(
    progress: State<Float>,
    colour: Color,
    onColour: Color,
    softColour: Color,
    onSoftColour: Color,
    label: String,
    chosen: Boolean,
    modifier: Modifier = Modifier,
) {
    val fill by animateFloatAsState(if (chosen) 1f else 0f, Motion.small(), label = "alarmSetChosen")
    val textColour = androidx.compose.ui.graphics.lerp(onSoftColour, onColour, fill)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(start = Gap)
            .drawBehind {
                val ring = (1f - progress.value) * fill
                if (ring > 0f) {
                    drawCircle(
                        colour.copy(alpha = ring),
                        radius = size.minDimension / 2f + RingGap.toPx(),
                        style = Stroke(RingWidth.toPx()),
                    )
                }
            }
            // Before the taps, so the press shadow is the chip's pill and not its bounding box.
            .clip(RoundedCornerShape(50))
            .then(modifier)
            .drawBehind {
                val soft = progress.value * (1f - fill)
                drawRoundRect(
                    androidx.compose.ui.graphics.lerp(colour, softColour, soft),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints())
                val p = progress.value
                val closed = DotSize.roundToPx()
                val width = lerp(closed.toFloat(), placeable.width.toFloat(), p).toInt()
                val height = lerp(closed.toFloat(), placeable.height.toFloat(), p).toInt()
                layout(width, height) { placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2) }
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColour,
            maxLines = 1,
            modifier = Modifier
                .graphicsLayer { alpha = ((progress.value - 0.4f) / 0.6f).coerceIn(0f, 1f) }
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

private val TouchHeight = 48.dp
private val IconSize = 18.dp
private val DotSize = 10.dp
private val ElsewhereSize = 6.dp
private val Gap = 6.dp
private val RingGap = 3.dp
private val RingWidth = 1.5.dp
private val DividerWidth = 1.dp
private val DividerOpenHeight = 20.dp
