package non.finite.time.vortex.ui.dock

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import androidx.compose.runtime.snapshotFlow
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.abs
import kotlin.math.ceil // [colour]
import kotlin.math.floor // [colour]
import kotlin.math.roundToInt
import androidx.compose.material3.ColorScheme // [colour]
import androidx.compose.runtime.Immutable // [colour]
import androidx.compose.ui.graphics.Color // [colour]
import androidx.compose.ui.graphics.lerp // [colour]
import androidx.compose.ui.util.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import non.finite.time.vortex.ui.theme.Motion

// [dock] The whole of this file is PLAN §18.2: a hidden pill of destinations at the bottom, and the
// chevron that raises it. Where the pages go and what they are is MainActivity's; this only draws.

/** One page the dock can jump to. */
internal class DockDestination(val icon: ImageVector, val label: String)

/** The pill's height, and so the dock's: one 48dp button and a 4dp rim round it. */
internal val DockHeight = 56.dp

/** The gap under the dock, and between it and whatever sits above it. */
internal val DockMargin = 8.dp

/**
 * How far the page's bottom edge rises while the dock is up — the dock and a margin either side.
 *
 * **The page makes room rather than being covered** (agreed 2026-10-12): the play button sits only
 * 32dp off the bottom, so a dock laid over it would hide the controls §18.2 says keep working while it
 * is up. The clock gives up the height instead and comes back when the dock goes, which also says the
 * page has been lifted into a different mode.
 */
internal val DockSpace = DockHeight + DockMargin * 2

private val DestinationSize = 48.dp
private val GearGap = 8.dp

/**
 * The pill: one button per page, the current one marked, and the gear in a segment of its own.
 *
 * [position] is the pager's page plus how far it has been dragged towards the next, so **the marker
 * travels with a swipe** instead of jumping when the page settles — the dock is a map of the pages
 * and the marker is where you are on it. Read in the layout phase for the marker's place.
 *
 * [colour] **And its colours are the pages'** (PLAN §18.1): [schemes] holds each page's, in page
 * order, and the dock wears the blend of the two either side of [position] — so a swipe from a red
 * timer to a blue one carries the dock from red to blue with the finger. That blend *is* read in
 * composition, so the dock recomposes on every frame of a swipe; it is a handful of icons, and
 * blending in the draw phase instead would mean drawing the pill, the marker and every glyph by hand.
 *
 * The gear is the same height with a gap before it: attached, but not one of the places (§18.2). It
 * opens Settings, which slides over the page rather than being beside it.
 */
@Composable
internal fun Dock(
    destinations: List<DockDestination>,
    schemes: List<ColorScheme>,
    /** [colour] Whose colours the dock wears right now — see [schemeBlend]. */
    blend: () -> SchemeBlend,
    position: () -> Float,
    onSelect: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** The dots in the marker ([DockDots]); none while no kind has several timers. Read while drawing. */
    dots: () -> List<DockDots> = { emptyList() },
    /** Whether a destination has dots, so its icon rises above them while marked. */
    hasDots: (Int) -> Boolean = { false },
) {
    val dock = LocalDockState.current
    val colours = dockColours(schemes, blend())
    Row(
        // Registered as the dock, so a touch here is a touch on it rather than a tap beside it.
        modifier = modifier.onGloballyPositioned { dock?.dock = it },
        horizontalArrangement = Arrangement.spacedBy(GearGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockSurface(colours) {
            Box {
                // Drawn first so the icons sit on it. A circle rather than a pill-shaped highlight:
                // it is the same shape as the buttons it slides between.
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset((DestinationSize.toPx() * position()).roundToInt(), 0)
                        }
                        .size(DestinationSize)
                        .background(colours.marker, CircleShape)
                        // Part of the marker, so they travel with it; under where the icon rises to.
                        .drawBehind { dots().forEach { drawDots(it, colours.onMarker) } },
                )
                Row {
                    destinations.forEachIndexed { index, destination ->
                        val marked = { (1f - abs(position() - index)).coerceIn(0f, 1f) }
                        IconButton(
                            onClick = { onSelect(index) },
                            modifier = Modifier.size(DestinationSize),
                        ) {
                            DestinationIcon(
                                icon = destination.icon,
                                label = destination.label,
                                colours = colours,
                                // 1 with the marker squarely under it, 0 once it is a whole button away.
                                marked = marked,
                                rise = { if (hasDots(index)) marked() else 0f },
                            )
                        }
                    }
                }
            }
        }
        DockSurface(colours) {
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(DestinationSize)) {
                // Untinted: the segment's Surface already sets the content colour for its own fill.
                Icon(imageVector = Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
            }
        }
    }
}

/**
 * A destination's glyph, in the pill's colour or the marker's depending on how much of the marker is
 * under it.
 *
 * **Two glyphs cross-faded rather than one tint interpolated**, so the blend is read in the draw phase:
 * a tint is a composition parameter, and lerping it would recompose every icon on every frame of a
 * swipe. Blending alphas of the two looks the same at these sizes and costs nothing.
 */
@Composable
private fun DestinationIcon(
    icon: ImageVector,
    label: String,
    colours: DockColours,
    marked: () -> Float,
    /** 0 to 1 of the way up to make room for the dots beneath it. */
    rise: () -> Float,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer { translationY = -IconRise.toPx() * rise() },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = colours.onPill,
            modifier = Modifier.graphicsLayer { alpha = 1f - marked() },
        )
        Icon(
            imageVector = icon,
            contentDescription = null, // the same destination, already described
            tint = colours.onMarker,
            modifier = Modifier.graphicsLayer { alpha = marked() },
        )
    }
}

/**
 * The dock's two colours and what sits on each, named once so the pill, the marker and the glyphs
 * cannot drift apart (the user's call, 2026-10-12, after trying them the other way round): the pill
 * is the old gear button's colour — `primaryContainer`, the FAB's container — and the marker is
 * `primary`, the goal ring's live arc. A surface colour was tried first and sat almost black on the
 * dark theme. [colour] Each from the pages' schemes, blended across a swipe.
 */
private class DockColours(val pill: Color, val onPill: Color, val marker: Color, val onMarker: Color)

private fun dockColours(schemes: List<ColorScheme>, blend: SchemeBlend): DockColours {
    val from = schemes[blend.from]
    val to = schemes[blend.to]
    val t = blend.t
    return DockColours(
        pill = lerp(from.primaryContainer, to.primaryContainer, t),
        onPill = lerp(from.onPrimaryContainer, to.onPrimaryContainer, t),
        marker = lerp(from.primary, to.primary, t),
        onMarker = lerp(from.onPrimary, to.onPrimary, t),
    )
}

/**
 * Where among its kind's timers the page in view is, as dots in the marker: one per timer, the shown
 * one lit. [at] is fractional, so a swipe between two of them slides the light across with the finger.
 * [alpha] lets one kind's dots go as the marker leaves its icon and the next kind's come as it arrives.
 */
@Immutable
internal class DockDots(val count: Int, val at: Float, val alpha: Float)

/**
 * At most [MaxDots], the window sliding to keep the lit one in it; an end with more timers past it
 * shrinks its dots, the dock's way of saying "more, out of sight" where a fade would not read at
 * this size. Every size follows a number the frames share, so nothing pops as the window moves.
 */
private fun DrawScope.drawDots(set: DockDots, colour: Color) {
    if (set.alpha <= 0f || set.count < 2) return
    val shown = minOf(set.count, MaxDots)
    val last = (shown - 1).toFloat()
    val start = (set.at - last / 2).coerceIn(0f, (set.count - shown).toFloat())
    // How much lies past each end, up to one dot's worth: the shrinking grows in with it.
    val moreBefore = start.coerceAtMost(1f)
    val moreAfter = (set.count - shown - start).coerceAtMost(1f)
    fun edge(fromEnd: Float) = when {
        fromEnd >= 1f -> 1f
        fromEnd >= 0f -> lerp(EdgeDotScale, 1f, fromEnd)
        else -> (EdgeDotScale * (1f + fromEnd)).coerceAtLeast(0f)
    }
    val step = DotStep.toPx()
    val left = size.width / 2 - last * step / 2
    val y = size.height / 2 + DotDrop.toPx()
    for (i in 0 until set.count) {
        val rel = i - start
        if (rel <= -1f || rel >= shown) continue
        val scale = minOf(lerp(1f, edge(rel), moreBefore), lerp(1f, edge(last - rel), moreAfter))
        val lit = (1f - abs(i - set.at)).coerceIn(0f, 1f)
        drawCircle(
            colour.copy(alpha = set.alpha * lerp(FaintDot, 1f, lit)),
            radius = DotSize.toPx() / 2 * scale,
            center = Offset(left + rel * step, y),
        )
    }
}

private val DotSize = 4.dp
private val DotStep = 7.dp
/** From the marker's centre to the dots' — the icon rises [IconRise] to leave them room. */
private val DotDrop = 13.dp
private val IconRise = 4.dp
private const val MaxDots = 5
private const val EdgeDotScale = 0.5f
private const val FaintDot = 0.4f

/**
 * [colour] Which two pages' colours to mix, and how far from [from] towards [to] — the one answer the
 * dock and the background behind the pages both draw from.
 */
@Immutable
internal class SchemeBlend(val from: Int, val to: Int, val t: Float)

/**
 * [colour] The blend at a pager [position] (page plus fraction). Normally the two pages either side of
 * it. **During a jump of more than one page** — a dock tap — straight from [jump]'s first page to its
 * last instead, by how far along the jump is (the user's call, 2026-10-13): passing through every page
 * in between flashed their colours, which said nothing about where the dock was going.
 */
internal fun schemeBlend(position: Float, pages: Int, jump: Pair<Int, Int>?): SchemeBlend {
    val last = (pages - 1).coerceAtLeast(0)
    val at = position.coerceIn(0f, last.toFloat())
    if (jump != null) {
        val (start, end) = jump
        if (kotlin.math.abs(end - start) > 1) {
            return SchemeBlend(start, end, ((at - start) / (end - start)).coerceIn(0f, 1f))
        }
    }
    return SchemeBlend(floor(at).toInt(), ceil(at).toInt(), at - floor(at))
}

/** A segment of the dock. Elevated, because it sits over the page's background with nothing under it. */
@Composable
private fun DockSurface(colours: DockColours, content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = colours.pill,
        contentColor = colours.onPill,
        shadowElevation = 3.dp,
    ) {
        Box(modifier = Modifier.padding((DockHeight - DestinationSize) / 2)) { content() }
    }
}

/**
 * The `^` that raises the dock and, raised, the `v` that lowers it (§18.2).
 *
 * **A hint, not a control competing with play**: no container, dimmed. But the touch area is a full
 * 48dp — the glyph is small and the area is not. Touched, it comes up to full strength, holds a second
 * and fades back over another, so it answers the finger without staying loud.
 *
 * It turns over as [raised] goes from 0 to 1, about its horizontal axis rather than spinning: a
 * spinning arrow points sideways halfway, a turning one never points anywhere else.
 */
@Composable
internal fun DockChevron(
    raised: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val dock = LocalDockState.current
    val alpha = remember { Animatable(ChevronDim) }

    LaunchedEffect(interactions, dock) {
        // [dock] Lit by a press on it **or by any swipe that moves the dock** (2026-10-12), wherever
        // the swipe began: the chevron is the dock's visible handle, so it answers when the dock is
        // being handled. Fades only once both have let go.
        //
        // Events rather than a combined state, because a quick tap can press and release inside one
        // frame and a state would coalesce the two into "nothing happened".
        var pressed = false
        var dragging = false
        merge(
            interactions.interactions.mapNotNull { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    else -> return@mapNotNull null
                }
                Unit
            },
            snapshotFlow { dock?.dragging == true }.drop(1).map { dragging = it },
        ).collectLatest {
            // collectLatest, so a second touch during the fade cancels it and brightens again.
            alpha.animateTo(1f, tween(ChevronBrighten))
            if (!pressed && !dragging) {
                delay(ChevronHold)
                alpha.animateTo(ChevronDim, tween(ChevronFade, easing = FastOutSlowInEasing))
            }
        }
    }

    // Where the dock is going, not how far it is drawn: a tap acts on that, so mid-move the label
    // would otherwise announce the opposite of what tapping does.
    val up = dock?.isUp ?: (raised() >= 0.5f)
    Box(
        modifier = modifier
            .size(DestinationSize)
            .onGloballyPositioned { dock?.chevron = it } // [dock] so a touch here is on the dock
            .clickable(
                interactionSource = interactions,
                // The opacity change is the feedback; a ripple would give it the container it
                // deliberately does not have.
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(if (up) R.string.dock_hide else R.string.dock_show),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.KeyboardArrowUp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer {
                this.alpha = alpha.value
                rotationX = 180f * raised()
            },
        )
    }
}

private const val ChevronDim = 0.38f
private const val ChevronBrighten = 120
private const val ChevronHold = 1_000L
private const val ChevronFade = 1_000

/**
 * Measures the content [space] × [fraction] shorter than offered and leaves the rest empty below it,
 * so a page gives up its bottom to the dock (see [DockSpace]).
 *
 * Read in the layout phase: the page re-measures as the dock rises, and nothing above it recomposes.
 */
internal fun Modifier.yieldBottom(space: Dp, fraction: () -> Float): Modifier =
    layout { measurable, constraints ->
        val shrink = (space.toPx() * fraction()).roundToInt().coerceIn(0, constraints.maxHeight)
        val placeable = measurable.measure(
            constraints.copy(
                minHeight = (constraints.minHeight - shrink).coerceAtLeast(0),
                maxHeight = constraints.maxHeight - shrink,
            ),
        )
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
    }

/**
 * [dock] Whether a tap that something else handled — play, the clock, a corner toggle, a goal row —
 * also puts the dock away.
 *
 * False (2026-10-12, to try on the phone): only a tap that **nothing handled**, on empty space, does.
 * A tap that already means something does that one thing; the autohide clears the dock a few seconds
 * later. The same reason the destination tap leaves it up — intent is not inferred from a tap that was
 * for something else. True is §18.2 as first written: every tap outside the dock closes it.
 */
private const val ActingTapsCloseDock = false

/** How long the dock waits, untouched, before going down by itself (§18.2). */
internal const val DockAutohideMs = 5_000L

/**
 * A release faster than this goes the way it was flicked, however short the swipe. Per second.
 * Material's own threshold for swipe-to-settle; 400 was tried first and missed quick, short flicks
 * the user plainly meant (2026-10-12).
 */
private val DockFling = 125.dp

/**
 * How far from where it started the dock must be dragged to stay there when let go slowly — 30% of
 * the way, in either direction, rather than past halfway (the user's call, 2026-10-12). Measured from
 * the start so opening and closing are equally easy.
 */
private const val DockCommit = 0.3f

/**
 * [dock] The dock's one source of truth: whether it is wanted, and how far up it actually is.
 *
 * **Two values**, because the second is a number every frame of the motion stands on — the page's
 * height, the chevron's ride and turn, the dock's rise all read [raised] — and because a swipe drags
 * that number directly, in either direction, rather than flipping the first.
 *
 * Also where the gesture watcher ([dockGestures]) finds the places it has to tell apart, since they
 * are spread over three composables: the dock and the chevron, drawn by the pager, and each page's
 * controls row, drawn by `TimerLayout` ([DockHandle]).
 */
@Stable
internal class DockState(private val scope: CoroutineScope) {
    var isUp by mutableStateOf(false)
        private set

    val raised = Animatable(0f)

    /** A finger is on the dock, or dragging it. The autohide waits while this holds. */
    var held by mutableStateOf(false)
        internal set

    /** A swipe is moving the dock. Lights the chevron. */
    var dragging by mutableStateOf(false)
        internal set

    /**
     * Beside the clock (landscape), the dock comes up *beside* the controls rather than under them,
     * and this is the side (2026-10-12): the side of the screen a swipe began on, or the end side
     * when the chevron opened it. Only chosen while the dock is fully down, so it never jumps across.
     */
    var side by mutableStateOf(DockSide.End)
        private set

    /** Whether the window is landscape-shaped, by `TimerLayout`'s own rule. Set by the pager. */
    var sideBySide by mutableStateOf(false)
        internal set

    /** How many pages the pill holds, which is what decides how wide it is. Set by the pager. */
    var destinations by mutableIntStateOf(0)
        internal set

    /** The whole dock's width — pill, gap and gear — known without measuring it, see [dockWidth]. */
    val width: Dp get() = dockWidth(destinations)

    /**
     * How much of the bottom row the controls give up to the dock right now: none in portrait, where
     * the page yields height instead, and the dock and a gap in landscape, as far as it has risen.
     */
    fun reservedPx(density: Density): Float =
        if (!sideBySide) 0f else with(density) { (width + DockMargin).toPx() } * raised.value

    internal fun chooseSide(side: DockSide) {
        if (raised.value == 0f) this.side = side
    }

    /** Bumped by anything done with the dock, so the autohide's countdown starts over. */
    var touches by mutableIntStateOf(0)
        private set

    internal var root: LayoutCoordinates? = null
    internal var dock: LayoutCoordinates? = null
    internal var chevron: LayoutCoordinates? = null
    internal val handles = mutableMapOf<Any, LayoutCoordinates>()

    fun show() = moveTo(true)
    fun hide() = moveTo(false)

    /** The chevron's tap. Opening this way has no side to come from, so it takes the end. */
    fun toggle() {
        if (!isUp) chooseSide(DockSide.End)
        moveTo(!isUp)
    }

    /**
     * Down by itself, after [DockAutohideMs] untouched — a touch slower than when asked (2026-10-12).
     * Nobody is waiting on this one, and a dock that drops at full speed out of the corner of the eye
     * reads as having been knocked away rather than put away.
     *
     * Not [seen] — its page under the overview — it is down at once: a retreat still playing when the
     * page came back would be one nobody saw begin.
     */
    fun autohide(seen: Boolean = true) = moveTo(false, if (seen) DockAutohideMotion else snap())

    internal fun touched() {
        touches++
    }

    internal fun dragTo(value: Float) {
        scope.launch { raised.snapTo(value.coerceIn(0f, 1f)) }
    }

    /** A swipe let go of: the rest of the movement carries on from the finger, see [FlingMotion]. */
    internal fun release(up: Boolean) = moveTo(up, scale = FlingMotion)

    private fun moveTo(
        up: Boolean,
        motion: AnimationSpec<Float> = DockMotion,
        scale: CoroutineContext = EmptyCoroutineContext,
    ) {
        isUp = up
        touched()
        scope.launch(scale) { raised.animateTo(if (up) 1f else 0f, motion) }
    }

    internal fun onDock(point: Offset): Boolean = hits(dock, point) || hits(chevron, point)

    /** The pill and gear only, without the chevron — where a sideways swipe turns the pages. */
    internal fun onPill(point: Offset): Boolean = hits(dock, point)

    internal fun onHandle(point: Offset): Boolean = onDock(point) || handles.values.any { hits(it, point) }

    /**
     * Whether [point], in the watcher's own coordinates, lands on [target]. Through the layer
     * transforms, so the dock is found where it is drawn rather than where it was laid out.
     */
    private fun hits(target: LayoutCoordinates?, point: Offset): Boolean {
        val from = root ?: return false
        if (target == null || !target.isAttached || !from.isAttached) return false
        return from.localBoundingBoxOf(target).contains(point)
    }
}

private val DockMotion = Motion.move<Float>()

// Put away by itself, it goes at the layout's slower speed.
private val DockAutohideMotion = Motion.layout<Float>()

/**
 * What a released swipe settles under: real speed, whatever Android's animation scale says, as
 * Compose's own flings do. Without it, with animations off, the dock and the pill jumped on release
 * while a swipe on the page still glided. Moves a button starts keep honouring the scale.
 */
internal object FlingMotion : MotionDurationScale {
    override val scaleFactor = 1f
}

@Composable
internal fun rememberDockState(): DockState {
    val scope = rememberCoroutineScope()
    return remember(scope) { DockState(scope) }
}

/** The dock of the pages below, for [DockHandle]. Null outside a pager, as in a preview. */
internal val LocalDockState = staticCompositionLocalOf<DockState?> { null }

/**
 * [dock] A page's controls row, registered as part of the dock's handle: **a vertical swipe that
 * starts here moves the dock**, up to open and down to close (2026-10-12). From the row down, that
 * is; above it are the lists, whose drags are their own.
 *
 * In `TimerLayout` rather than in each screen, so every kind's controls are the handle without any
 * screen knowing the dock exists.
 */
@Composable
internal fun DockHandle(content: @Composable () -> Unit) {
    val dock = LocalDockState.current
    val key = remember { Any() }
    DisposableEffect(dock) { onDispose { dock?.handles?.remove(key) } }
    // [dock] Landscape: the controls give the dock room *beside* them (2026-10-12), because the
    // screen is short and the clock is sized by its height — yielding 72dp there left it cramped. The
    // row is measured narrower by what the dock has reserved and shifted away from the dock's side,
    // and since every controls row centres itself in the width it is given, the buttons slide over
    // as the dock rises, by a real layout on every frame rather than a switch between two. Read in
    // the measure pass, so nothing recomposes for it.
    Layout(
        content = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
        },
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> dock?.handles?.put(key, coordinates) },
    ) { measurables, constraints ->
        val reserved = (dock?.reservedPx(this) ?: 0f).roundToInt().coerceIn(0, constraints.maxWidth)
        val placeable = measurables.single().measure(
            constraints.copy(minWidth = constraints.maxWidth - reserved, maxWidth = constraints.maxWidth - reserved),
        )
        layout(constraints.maxWidth, placeable.height) {
            placeable.place(if (dock?.side == DockSide.Start) reserved else 0, 0)
        }
    }
}

/** Which side of the controls the dock comes up on, beside the clock. */
internal enum class DockSide { Start, End }

/**
 * The dock's width, pill and gear together, by arithmetic rather than measurement: the controls have
 * to make room for it *before* it is first laid out, or the first frame of its rise overlaps them.
 */
internal fun dockWidth(destinations: Int): Dp =
    DestinationSize * destinations + (DockHeight - DestinationSize) * 2 + GearGap + DockHeight

/**
 * [dock] Where the dock sits beside the controls, in from the bottom of the page's content: over the
 * controls' 32dp bottom strip, centred on their 72dp row. Both are the screens' own numbers, which
 * agree today (the stopwatch's spacer, the pair's and tracker's padding, every primary control 72dp);
 * stated here rather than measured because the row cannot be told apart from the gaps around it from
 * outside. If a screen changes either, this drifts.
 */
internal val DockBesideControls = 32.dp + (72.dp - DockHeight) / 2

/** The page's own side margin (`TimerLayout`'s 24dp), which the dock lines up with beside the controls. */
internal val DockPageMargin = 24.dp

/**
 * [dock] Every touch on the pages and the dock, watched from above — **never consumed unless it turns
 * out to be a swipe on the handle**, so nothing underneath has to know the dock is there.
 *
 * - A swipe that starts on the handle ([DockState.onHandle]) and goes vertical first drags the dock,
 *   and the release settles it by [DockCommit], or by direction if flicked. Consuming the moves
 *   is what cancels a button the swipe began on, so a swipe up from play does not also press it.
 * - A tap — a touch that never travels past the slop — outside the dock closes it if nothing handled
 *   it, or always when [ActingTapsCloseDock] says so. A tap on the dock is only a touch on the dock.
 * - Anything begun on the dock, and any drag, holds the autohide off until the finger lifts.
 *
 * The down is caught in the initial pass, before the page, so a touch is classified by where it
 * started; the rest is read in the main pass, after the page, so a horizontal page swipe or a button's
 * click has already claimed what it claims.
 */
internal fun Modifier.dockGestures(
    dock: DockState,
    /**
     * [dock] A sideways swipe on the pill, handed to the pages (2026-10-12): the pill sits over the
     * pager and catches the touch, so without this the one strip of the screen that is *about* the
     * pages was the one that could not turn them. Pixels, the way the finger moved.
     */
    onSwipePages: (Float) -> Unit = {},
    /** The sideways swipe is over, with the finger's speed in pixels a second: settle on a page. */
    onSwipePagesEnd: (Float) -> Unit = {},
): Modifier = this
    .onPlaced { dock.root = it }
    .pointerInput(dock, onSwipePages, onSwipePagesEnd) {
        val spacePx = DockSpace.toPx()
        val flingPx = DockFling.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val onDock = dock.onDock(down.position)
            val onHandle = dock.onHandle(down.position)
            // Only while it is up: the pages do not turn while the dock is down (§18.2).
            val onPill = dock.isUp && dock.onPill(down.position)
            if (onDock) dock.held = true

            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var travelled = false
            var dragFrom: Offset? = null
            var raisedFrom = 0f
            var swipingFrom: Float? = null

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    velocity.addPosition(change.uptimeMillis, change.position)

                    if (!change.pressed) {
                        val from = dragFrom
                        if (swipingFrom != null) {
                            onSwipePagesEnd(velocity.calculateVelocity().x)
                        } else if (from != null) {
                            val speed = velocity.calculateVelocity().y
                            val up = when {
                                speed < -flingPx -> true
                                speed > flingPx -> false
                                // Started down: up once it has come DockCommit of the way. Started
                                // up: down once it has gone DockCommit of the way.
                                raisedFrom < 0.5f -> dock.raised.value >= DockCommit
                                else -> dock.raised.value > 1f - DockCommit
                            }
                            dock.release(up)
                        } else if (!travelled && !onDock && dock.isUp &&
                            (ActingTapsCloseDock || !change.isConsumed)
                        ) {
                            dock.hide()
                        }
                        break
                    }

                    val from = dragFrom
                    val swipedTo = swipingFrom
                    if (swipedTo != null) {
                        onSwipePages(change.position.x - swipedTo)
                        swipingFrom = change.position.x
                        change.consume()
                    } else if (from != null) {
                        dock.dragTo(raisedFrom - (change.position.y - from.y) / spacePx)
                        change.consume()
                    } else if (!travelled) {
                        val moved = change.position - down.position
                        if (moved.getDistance() > viewConfiguration.touchSlop) {
                            travelled = true
                            // Measured from here rather than from the down, so the dock does not
                            // jump by the slop the finger had to cover before it counted.
                            if (onHandle && !change.isConsumed && abs(moved.y) > abs(moved.x)) {
                                dragFrom = change.position
                                raisedFrom = dock.raised.value
                                dock.held = true
                                dock.dragging = true
                                // Where the thumb is, which in landscape is where the dock comes up.
                                dock.chooseSide(
                                    if (down.position.x < size.width / 2) DockSide.Start else DockSide.End,
                                )
                                change.consume()
                            } else if (onPill && !change.isConsumed && abs(moved.x) > abs(moved.y)) {
                                // The way a page swipe goes, not a scrub of the marker: finger left
                                // brings the next page, as it does on the page itself, so one swipe
                                // means one thing wherever it starts (2026-10-12).
                                swipingFrom = change.position.x
                                dock.held = true
                                change.consume()
                            }
                        }
                    }
                }
            } finally {
                dock.dragging = false
                if (dock.held) {
                    dock.held = false
                    dock.touched()
                }
            }
        }
    }

/**
 * Whether TalkBack is exploring by touch, kept current while the app is open. The dock does not hide by
 * itself while it is (§18.2): a control that vanishes on a timer is one a screen-reader user cannot keep
 * up with, since finding it takes longer than five seconds.
 */
@Composable
internal fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val accessibility = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var exploring by remember(accessibility) { mutableStateOf(accessibility.isTouchExplorationEnabled) }
    DisposableEffect(accessibility) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        accessibility.addTouchExplorationStateChangeListener(listener)
        onDispose { accessibility.removeTouchExplorationStateChangeListener(listener) }
    }
    return exploring
}
