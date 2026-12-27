package non.finite.time.vortex.ui.alarm

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.colour.ColourStrip
import non.finite.time.vortex.ui.layout.FrameLoop
import non.finite.time.vortex.ui.layout.LocalPageShown
import non.finite.time.vortex.ui.theme.Motion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the preview's customize row changes, in bead order. */
internal enum class RingPart(@StringRes val label: Int, val icon: ImageVector) {
    Look(R.string.ring_part_look, Icons.Filled.AutoAwesome),
    Background(R.string.ring_part_background, Icons.Filled.Wallpaper),
    Effects(R.string.ring_part_effects, Icons.Filled.BubbleChart),
    Colour(R.string.ring_part_colour, Icons.Filled.Palette),
    Sound(R.string.ring_part_sound, Icons.Filled.MusicNote),
    /** Only while annoying alarms are on. */
    Math(R.string.ring_part_math, Icons.Filled.Calculate),
}

/**
 * The preview's customizing, in Snooze's place: the row of beads, and under it the strip of whichever
 * bead is picked. The strips lie side by side in bead order, past the screen's edges, and slide along
 * to the one picked. Back folds it before it puts the preview away.
 */
@Composable
internal fun RingCustomize(
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    selected: RingPart,
    onSelect: (RingPart) -> Unit,
    modifier: Modifier = Modifier,
    besideClock: Boolean = false,
    /** The beads offered, in order; [selected] is one of them. */
    parts: List<RingPart> = RingPart.entries,
) {
    BackHandler(enabled = open) { onOpen(false) }
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        RingCustomizeRow(open, onOpen, selected, onSelect, parts, Modifier.fillMaxWidth())
        // Grown rather than appearing, so the clock moves up to make room.
        AnimatedVisibility(
            visible = open,
            // Unclipped, or a strip sliding to the screen's edge would be cut at the panel's.
            enter = expandVertically(Motion.layout(), clip = false),
            exit = shrinkVertically(Motion.layout(), clip = false),
        ) {
            val slide by animateFloatAsState(parts.indexOf(selected).coerceAtLeast(0).toFloat(), Motion.move(), label = "customizeStrips")
            Layout(
                // Beside the clock, strips parked on its side would lie over it, seen and touchable.
                modifier = if (besideClock) Modifier.graphicsLayer { clip = true; shape = StartEdgeOnly } else Modifier,
                content = {
                    parts.forEachIndexed { index, part ->
                        // A strip off screen stops its previews, and is not there for a screen reader.
                        val shown by remember(index) { derivedStateOf { abs(index - slide) < 1f } }
                        Box(if (shown) Modifier else Modifier.clearAndSetSemantics {}) {
                            CompositionLocalProvider(LocalPageShown provides shown) {
                                val strip = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                when (part) {
                                    RingPart.Look -> RingLookStrip(modifier = strip)
                                    RingPart.Background -> RingBackgroundStrip(modifier = strip)
                                    RingPart.Effects -> RingEffectStrip(modifier = strip)
                                    RingPart.Colour -> ColourStrip(vertical = false, modifier = strip, fromCorner = false)
                                    RingPart.Sound -> RingSoundStrip(modifier = strip)
                                    RingPart.Math -> RingMathStrip(modifier = strip)
                                }
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val width = constraints.maxWidth
                val strips = measurables.map { it.measure(constraints.copy(minWidth = width)) }
                // A neighbour waits a screen's gutter further out, so none of it shows at the edge.
                val pitch = width + StripParkGap.roundToPx()
                layout(width, strips.maxOf { it.height }) {
                    strips.forEachIndexed { i, strip -> strip.place(((i - slide) * pitch).roundToInt(), 0) }
                }
            }
        }
    }
}

/**
 * A pill in Snooze's shape that, tapped, gathers into its own left end — the close bead — uncovering a
 * bead per [RingPart] where its body was. The beads are the scrub head's: four lobes turning, on its
 * beat, bobbing on an unseen wave. The picked one rounds, stills and stretches into a pill with its
 * name. One number per bead, its form, drives all of that, so every change runs back the way it came.
 */
@Composable
private fun RingCustomizeRow(
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    selected: RingPart,
    onSelect: (RingPart) -> Unit,
    parts: List<RingPart>,
    modifier: Modifier = Modifier,
) {
    val opened by animateFloatAsState(if (open) 1f else 0f, Motion.layout(), label = "customizeOpen")
    var frameMs by remember { mutableLongStateOf(0L) }
    FrameLoop(active = opened > 0f) { frameMs = it }
    var touched by remember { mutableStateOf(false) }
    val swing by animateFloatAsState(if (touched) 0f else 1f, Motion.small(), label = "beadSwing")
    val turn = { 360f * (frameMs % TurnMs) / TurnMs }
    val picked: List<State<Float>> = parts.map { part ->
        animateFloatAsState(if (part == selected) 1f else 0f, Motion.layout(), label = "beadPicked")
    }
    val closeForm = { 1f - opened }

    Layout(
        modifier = modifier.pointerInput(Unit) {
            // Still while a finger is down anywhere on the row, so nothing moves under a tap.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touched = true
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                } finally {
                    touched = false
                }
            }
        },
        content = {
            parts.forEachIndexed { i, part ->
                OptionBead(
                    part = part,
                    form = { picked[i].value },
                    turn = turn,
                    selected = part == selected,
                    enabled = open,
                    onSelect = { onSelect(part) },
                )
            }
            CloseBead(form = closeForm, turn = turn, open = open, onClick = { onOpen(!open) })
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val pillHeight = PillHeight.roundToPx()
        val bead = BeadSize.roundToPx()
        val gap = BeadGap.roundToPx()
        val fulls = measurables.dropLast(1).map { maxOf(bead, it.maxIntrinsicWidth(bead)) }
        val options = measurables.dropLast(1).mapIndexed { i, measurable ->
            measurable.measure(Constraints.fixed(lerp(bead, fulls[i], stretchOf(picked[i].value)), bead))
        }
        // A second row above once the row at its widest — the longest name picked — would not fit.
        // Decided by that and not by the name picked now, so no bead hops between rows as picks change.
        val widest = bead + options.size * (bead + gap) + (fulls.maxOrNull() ?: bead) - bead
        val lowerCount = if (widest > width) minOf(LowerRowOptions, options.size) else options.size
        val lower = options.take(lowerCount)
        val upper = options.drop(lowerCount)
        // The upper row rises out of the pill, and the panel grows with it, so the clock makes room.
        val rise = if (upper.isEmpty()) 0f else (bead + gap) * opened
        val height = constraints.constrainHeight(pillHeight + rise.roundToInt())
        val lineCentre = height - pillHeight / 2
        // Closed, Snooze's pill, centred; open, the row centred, the pill gathered into its left end.
        val pillWidth = (width * PillFraction).roundToInt()
        val pillLeft = (width - pillWidth) / 2
        val pillRight = pillLeft + pillWidth
        val rowWidth = bead + lower.sumOf { it.width + gap }
        val rowLeft = ((width - rowWidth) / 2).coerceAtLeast(0)
        val closeStretch = stretchOf(closeForm())
        val closeLeft = lerp(rowLeft, pillLeft, closeStretch)
        val closeRight = lerp(rowLeft + bead, pillRight, closeStretch)
        val close = measurables.last().measure(
            Constraints.fixed(closeRight - closeLeft, lerp(bead, pillHeight, closeStretch)),
        )
        val upperWidth = upper.sumOf { it.width + gap } - gap
        val upperLeft = ((width - upperWidth) / 2).coerceAtLeast(0)
        val bobPx = BeadBob.toPx()
        val wavelengthPx = BeadWavelength.toPx()
        fun bob(centre: Float, calm: Float): Float {
            val phase = 2f * PI.toFloat() * (frameMs % WaveMs) / WaveMs
            // sin(kx − ωt): the wave runs along the row, left to right.
            return bobPx * swing * (1f - calm) * sin(2f * PI.toFloat() * centre / wavelengthPx - phase)
        }
        // What reaches past the pill's end sits slid under it, and is pulled out rightwards as it gathers.
        val tucked = ((rowLeft + rowWidth - pillRight).coerceAtLeast(0) * closeStretch).toInt()
        layout(width, height) {
            var x = rowLeft + bead + gap - tucked
            lower.forEachIndexed { i, placeable ->
                val centre = x + placeable.width / 2f
                // Uncovered as the pill's end passes over it.
                val reveal = ((centre - closeRight) / bead + 0.5f).coerceIn(0f, 1f)
                placeable.placeWithLayer(x, lineCentre - bead / 2) {
                    alpha = reveal
                    scaleX = lerp(0.6f, 1f, reveal)
                    scaleY = scaleX
                    translationY = bob(centre, roundOf(picked[i].value))
                }
                x += placeable.width + gap
            }
            // Behind the pill while it is closed, rising out of it to their own row.
            x = upperLeft
            upper.forEachIndexed { j, placeable ->
                val i = lowerCount + j
                val behind = x.coerceIn(pillLeft, (pillRight - placeable.width).coerceAtLeast(pillLeft))
                val px = lerp(behind, x, opened)
                placeable.placeWithLayer(px, lineCentre - bead / 2 - rise.roundToInt()) {
                    translationY = bob(px + placeable.width / 2f, roundOf(picked[i].value))
                }
                x += placeable.width + gap
            }
            // Placed last, so it is drawn over what it has not yet uncovered.
            close.placeWithLayer(closeLeft, lineCentre - close.height / 2) {
                translationY = bob(closeLeft + close.width / 2f, roundOf(closeForm()))
            }
        }
    }
}

@Composable
private fun OptionBead(
    part: RingPart,
    form: () -> Float,
    turn: () -> Float,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val label = stringResource(part.label)
    val scheme = MaterialTheme.colorScheme
    val pick = form()
    Bead(
        form = form,
        turn = turn,
        colour = lerp(scheme.secondaryContainer, scheme.primary, pick),
        modifier = if (enabled) {
            Modifier.selectable(selected = selected, interactionSource = null, indication = null, role = Role.Tab, onClick = onSelect)
                .semantics { contentDescription = label }
        } else {
            Modifier.clearAndSetSemantics {}
        },
    ) {
        Row(
            modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = IconInset, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(part.icon, contentDescription = null, tint = lerp(scheme.onSecondaryContainer, scheme.onPrimary, pick))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onPrimary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer { alpha = stretchOf(form()) },
            )
        }
    }
}

@Composable
private fun CloseBead(form: () -> Float, turn: () -> Float, open: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (open) R.string.ring_customize_close else R.string.ring_customize)
    val scheme = MaterialTheme.colorScheme
    Bead(
        form = form,
        turn = turn,
        colour = scheme.secondaryContainer,
        modifier = Modifier
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight()) {
            Text(
                text = stringResource(R.string.ring_customize),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.Center)
                    .wrapContentWidth(unbounded = true)
                    // Gone in the first stretch of the gathering, before the pill is short enough to crop it.
                    .graphicsLayer { alpha = ((stretchOf(form()) - 0.6f) / 0.4f).coerceIn(0f, 1f) },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(BeadSize)
                    .graphicsLayer { alpha = ((0.5f - stretchOf(form())) / 0.5f).coerceIn(0f, 1f) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = scheme.onSecondaryContainer)
            }
        }
    }
}

/** A bead's body: a turning cookie, rounding into a circle, then stretching into a pill. The content stays upright. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Bead(
    form: () -> Float,
    turn: () -> Float,
    colour: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val morph = remember { Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Circle) }
    val path = remember { Path() }
    Box(
        modifier = modifier
            .drawBehind {
                val f = form()
                val side = size.height
                if (stretchOf(f) > 0f) {
                    drawRoundRect(colour, cornerRadius = CornerRadius(side / 2f))
                } else {
                    morph.toPath(roundOf(f), path)
                    withTransform({
                        translate((size.width - side) / 2f, 0f)
                        rotate(turn(), pivot = Offset(side / 2f, side / 2f))
                        scale(side, side, pivot = Offset.Zero)
                    }) {
                        drawPath(path, colour)
                    }
                }
            }
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

/** Up to here a form rounds the cookie into a circle; past it, the circle stretches. */
private const val RoundSplit = 0.35f

private fun roundOf(form: Float) = (form / RoundSplit).coerceIn(0f, 1f)

private fun stretchOf(form: Float) = ((form - RoundSplit) / (1f - RoundSplit)).coerceIn(0f, 1f)

/** More than the ring screen's side padding, twice: a parked strip starts past the screen's edge. */
private val StripParkGap = 56.dp

/** A cut at the start edge alone; the other sides reach well past anything drawn. */
private object StartEdgeOnly : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val far = 8f * maxOf(size.width, size.height)
        return Outline.Rectangle(
            if (layoutDirection == LayoutDirection.Ltr) Rect(0f, -far, size.width + far, size.height + far)
            else Rect(-far, -far, size.width, size.height + far),
        )
    }
}
/** Beads beside the close bead when there are two rows; the rest go above. */
private const val LowerRowOptions = 3
/** Snooze's width, of the same column. */
private const val PillFraction = 0.6f
private val BeadSize = 48.dp
private val BeadGap = 8.dp
/** Centres the icon in a bead: (48 − 24) / 2. */
private val IconInset = 12.dp
internal val BeadBob = 3.dp
/** A few beads to a wave, so neighbours rise one after another. */
internal val BeadWavelength = 200.dp
