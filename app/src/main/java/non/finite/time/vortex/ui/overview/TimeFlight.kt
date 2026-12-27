package non.finite.time.vortex.ui.overview

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.scaleToBounds
import androidx.compose.animation.core.ArcMode
import androidx.compose.animation.core.ExperimentalAnimationSpecApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.util.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.ui.theme.Motion

/**
 * The link between a row and its page (PLAN §9c.4): one timer's time is one thing on both levels, so
 * it travels between them — on a curve, from the row's readout to where the page's clock stands —
 * while the rest of each level zooms. Null outside the overview and the pages.
 */
internal class TimeFlight(
    val shared: SharedTransitionScope,
    val level: AnimatedVisibilityScope,
    /**
     * Whether the levels are part-way between each other, from the levels themselves where they say.
     * [level]'s own enter and exit could be left apart after a pinch taken back, and every page shown
     * after that read as mid-flight: its hundredths stayed where a flight starts them, unseen.
     */
    val moving: () -> Boolean = { level.transition.currentState != level.transition.targetState },
)

internal val LocalTimeFlight = compositionLocalOf<TimeFlight?> { null }

/** Whose time a page shows, provided by the pager so the clocks inside need not be told. */
internal val LocalFlyingTimer = compositionLocalOf<TimerId?> { null }

/**
 * The list's edge fades as they lie across a time: each edge's ramp, from its faintest to none, in
 * shares of the time's height (a ramp may start or end outside it), and how faint that edge is. In
 * shares, so the page's end, the same picture at another size, can draw the same fade.
 */
internal class RestFade(
    val topFrom: Float,
    val topTo: Float,
    val top: Float,
    val bottomFrom: Float,
    val bottomTo: Float,
    val bottom: Float,
) {
    fun weakened(by: Float) = RestFade(topFrom, topTo, top * by, bottomFrom, bottomTo, bottom * by)
}

/**
 * How the overview's list fades a time at rest, from where it sits under the list's edges. Provided
 * inside the list only, so it is also what tells a row's end from a page's.
 */
internal val LocalRestFade = compositionLocalOf<((LayoutCoordinates) -> RestFade)?> { null }

/**
 * Each row's rest fade, by timer, for the page's end to read. In flight a time is drawn above the list
 * and outside its fades: without them, a row's time half under an edge went full strength at once.
 */
private val rowFades = HashMap<TimerId, () -> RestFade?>()

/**
 * A time as both ends of the flight draw it — the row and the page — so the two are **one picture at
 * two sizes**: [head] (minutes and seconds) and a [tail] (hundredths, or a clock's seconds) that only
 * the page shows, plus a clock's am/pm [marker]. The row keeps its tail too, invisible and taking no
 * room, so in flight it can open out. Then only the arriving end need be drawn, scaled to the moving
 * box, and nothing crossfades: the tail is the one part that changes, on the way.
 *
 * Everything here scales with [fontSize], the letter spacing included.
 */
@Composable
internal fun FlyingDigits(
    head: String,
    tail: String,
    fontSize: TextUnit,
    tailShown: Boolean,
    modifier: Modifier = Modifier,
    end: FlightEnd? = rememberFlightEnd(LocalFlyingTimer.current),
    marker: String? = null,
    markerScale: Float = 1f,
    /**
     * How strongly it is drawn — an alarm that is off steps back. **Here and not in [modifier]**,
     * because in flight the time is drawn in the shared overlay, above everything around it: a layer
     * outside the flying box is skipped there, and the dimmed time flashed full strength on the way.
     */
    alpha: () -> Float = { 1f },
    /** Where the minutes and seconds themselves are laid out, for something that has to stand on them. */
    onHeadPlaced: ((LayoutCoordinates) -> Unit)? = null,
) = FlyingDigits({ head }, { tail }, fontSize, tailShown, modifier, end, marker, markerScale, alpha, onHeadPlaced)

/**
 * The same, with [head] and [tail] read only by the text that draws each. A running clock's tail
 * changes every frame; read any higher, the whole row would be made again with it.
 */
@Composable
internal fun FlyingDigits(
    head: () -> String,
    tail: () -> String,
    fontSize: TextUnit,
    tailShown: Boolean,
    modifier: Modifier = Modifier,
    end: FlightEnd? = rememberFlightEnd(LocalFlyingTimer.current),
    marker: String? = null,
    markerScale: Float = 1f,
    alpha: () -> Float = { 1f },
    onHeadPlaced: ((LayoutCoordinates) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val linePx = flyingLinePx(fontSize)
    val style = flyingStyle(fontSize)
    val arrival = end?.let { rememberArrival(it) }
    val shown = tailAlpha(tailShown, end, arrival)
    val restFade = LocalRestFade.current
    val edge = edgeFade(end, arrival, restFade)
    // Written by the tail's layout, read by the marker's drawing, so neither recomposes anything.
    var tailWidth by remember { mutableIntStateOf(0) }
    Row(
        modifier = (if (end != null) modifier.restFade(end, restFade).flying(end) else modifier)
            .graphicsLayer { this.alpha = alpha() }
            .edgeFaded(edge)
            // The line's height whatever is in it: a marker's smaller letters can sit a pixel off.
            .height(with(density) { linePx.toDp() }),
    ) {
        Digits(head, style, Modifier.alignByBaseline().then(if (onHeadPlaced != null) Modifier.onPlaced(onHeadPlaced) else Modifier))
        Digits(
            tail,
            style,
            modifier = Modifier
                .alignByBaseline()
                // The row's takes no room, so a clock's marker sits beside the minutes, and draws past
                // its own edge when it shows. **Fixed at each end, never animated**: the flight aims at
                // the box this makes, and a box that moved every frame made it chase and shake.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    tailWidth = placeable.width
                    layout(if (tailShown) placeable.width else 0, placeable.height) { placeable.place(0, 0) }
                }
                .graphicsLayer { this.alpha = shown() },
        )
        if (marker != null) {
            Text(
                " $marker",
                style = style.copy(fontSize = style.fontSize * markerScale),
                maxLines = 1,
                softWrap = false,
                // As far past the minutes as the tail shows, at both ends and in drawing only: the row's
                // moves aside for the seconds fading there, and the page's starts beside the minutes
                // rather than across the room its unseen seconds keep.
                modifier = Modifier
                    .alignByBaseline()
                    .graphicsLayer {
                        translationX = if (tailShown) -tailWidth * (1f - shown()) else tailWidth * shown()
                    },
            )
        }
    }
}

/** How [FlyingDigits] draws its digits at [fontSize]; its am/pm is this at a share of the size. */
@Composable
internal fun flyingStyle(fontSize: TextUnit): TextStyle {
    val base = MaterialTheme.typography.displayLarge
    // The line a whole number of pixels tall, and the size cut to go with it. In flight one end's
    // picture is scaled by the two boxes' heights, and a height rounded from a fraction of a pixel put
    // that a little off the ratio of the two sizes: the row's time, scaled up, stood wider on the page.
    val density = LocalDensity.current
    val linePx = flyingLinePx(fontSize)
    return base.copy(
        fontSize = with(density) { (linePx / LineHeightEm).toSp() },
        // Text rounds its line up: just under, so that can only land on the whole number.
        lineHeight = with(density) { (linePx - 0.25f).toSp() },
        fontFamily = FontFamily.Monospace,
        // The style's spacing as a share of its size rather than in sp, which does not scale with the
        // font: then the row and the page differed by more than size, and the spacing widened in flight.
        letterSpacing = if (base.letterSpacing.isSp && base.fontSize.isSp) {
            (base.letterSpacing.value / base.fontSize.value).em
        } else {
            base.letterSpacing
        },
        // Glyphs placed where the font says, to a fraction of a pixel. Otherwise each advance is rounded
        // to a whole pixel at its own size — the row's 39.6 px to 40 — and the row's picture, scaled up
        // to the page, stood wider than the page's own by that rounding times eight.
        textMotion = TextMotion.Animated,
    )
}

@Composable
private fun flyingLinePx(fontSize: TextUnit): Int =
    with(LocalDensity.current) { (fontSize.toPx() * LineHeightEm).roundToInt() }

/** One part of a time. Reads [text] itself, so a change to it re-runs this and nothing round it. */
@Composable
private fun Digits(text: () -> String, style: TextStyle, modifier: Modifier) {
    Text(text(), style = style, maxLines = 1, softWrap = false, modifier = modifier)
}

/** A time's line height, as a share of its size. */
private const val LineHeightEm = 1.15f

/**
 * One end of a timer's flight: the state that pairs it with the other end. A row whose timer is not
 * the page being left or entered has no other end, so it stays exactly as it is while the levels move.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class FlightEnd(
    val flight: TimeFlight,
    val state: SharedTransitionScope.SharedContentState,
    val timer: TimerId,
) {
    /** Both ends exist, so this one really flies. */
    val matched: Boolean get() = state.isMatchFound

    /** The levels are part-way between each other — zooming, or held there by a pinch. */
    val moving: Boolean get() = flight.moving()

    /**
     * The end being flown from. Its exit fade only takes hold a frame into the flight, and in that frame
     * the two ends stacked: a dimmed time drew at nearly twice its strength.
     */
    val leaving: Boolean
        get() = matched && moving && flight.level.transition.targetState == EnterExitState.PostExit
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun rememberFlightEnd(timer: TimerId?): FlightEnd? {
    val flight = LocalTimeFlight.current ?: return null
    if (timer == null) return null
    val state = with(flight.shared) { rememberSharedContentState(key = "time-${timer.value}") }
    return remember(flight.shared, flight.level, state, timer) { FlightEnd(flight, state, timer) }
}

/** How far this end has arrived: 0 as the flight sets out towards it, 1 there, on the flight's time. */
@Composable
private fun rememberArrival(end: FlightEnd): State<Float> = end.flight.level.transition.animateFloat(
    transitionSpec = { Motion.move() },
    label = "flyingArrival",
) { state -> if (state == EnterExitState.Visible) 1f else 0f }

/**
 * The tail's opacity, read while drawing: where it rests at this end, and — only for the timer that
 * flies — the other end's while the levels move, so the hundredths fade in arriving at the page and
 * out arriving at the row. Every other row's stay hidden, as they are at rest.
 */
private fun tailAlpha(shown: Boolean, end: FlightEnd?, arrival: State<Float>?): () -> Float {
    val rest = if (shown) 1f else 0f
    if (end == null || arrival == null) return { rest }
    // The page's end also while the levels move unmatched: the match is reported a frame after the
    // flight is first drawn, and that frame showed the hundredths at full strength.
    return { if (end.matched || (shown && end.moving)) lerp(1f - rest, rest, arrival.value) else rest }
}

/**
 * The list's edge fade, carried by a time in flight: the row's fade easing away on the way in, back in
 * on the way out, where the list's own takes over as it lands. Null for none.
 */
private fun edgeFade(
    end: FlightEnd?,
    arrival: State<Float>?,
    restFade: ((LayoutCoordinates) -> RestFade)?,
): () -> RestFade? {
    if (end == null || arrival == null) return { null }
    if (restFade != null) {
        // A row's end: drawn inside the list, under its fades, but in flight.
        return { if (end.matched && end.moving) rowFade(end.timer)?.weakened(arrival.value) else null }
    }
    return { if (end.moving) rowFade(end.timer)?.weakened(1f - arrival.value) else null }
}

private fun rowFade(timer: TimerId): RestFade? = rowFades[timer]?.invoke()

/** A row's end keeps its rest fade where the page's end can find it, while it is in the list. */
@Composable
private fun Modifier.restFade(end: FlightEnd, restFade: ((LayoutCoordinates) -> RestFade)?): Modifier {
    if (restFade == null) return this
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(end.timer, restFade) {
        val read = { placed[0]?.takeIf { it.isAttached }?.let(restFade) }
        rowFades[end.timer] = read
        onDispose { rowFades.remove(end.timer, read) }
    }
    return onPlaced { placed[0] = it }
}

/**
 * Draws [fade] over what is under it, as fadingEdges does: a gradient that keeps only its own
 * strength of each pixel. In a layer of its own, wider than the time, since the tail and the marker
 * draw past its edges and a layer the time's size would cut them off.
 */
private fun Modifier.edgeFaded(fade: () -> RestFade?): Modifier = drawWithContent {
    val now = fade()
    if (now == null || (now.top <= 0f && now.bottom <= 0f)) {
        drawContent()
        return@drawWithContent
    }
    val room = Rect(-size.width, -size.height, size.width * 2f, size.height * 2f)
    drawContext.canvas.saveLayer(room, Paint())
    drawContent()
    val h = size.height
    if (now.top > 0f) {
        drawRect(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - now.top), Color.Black), now.topFrom * h, now.topTo * h),
            topLeft = room.topLeft,
            size = room.size,
            blendMode = BlendMode.DstIn,
        )
    }
    if (now.bottom > 0f) {
        drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - now.bottom)), now.bottomFrom * h, now.bottomTo * h),
            topLeft = room.topLeft,
            size = room.size,
            blendMode = BlendMode.DstIn,
        )
    }
    drawContext.canvas.restore()
}

/**
 * Marks this as one end of a flight. Bounds scaled to the moving box, because the two ends are laid
 * out at different sizes; [FlyingDigits] is what makes them the same picture.
 *
 * Only the arriving end is drawn in flight: the leaving one is gone at once rather than faded, because
 * the two would otherwise show through each other.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
internal fun Modifier.flying(end: FlightEnd): Modifier = with(end.flight.shared) {
    this@flying.sharedBounds(
        sharedContentState = end.state,
        animatedVisibilityScope = end.flight.level,
        enter = EnterTransition.None,
        exit = fadeOut(snap()),
        boundsTransform = FlightPath,
        // By height, from the start edge: both ends begin with the head and are one line tall, so this
        // lines them up though only the page's tail takes room.
        resizeMode = scaleToBounds(ContentScale.FillHeight, Alignment.CenterStart),
    ).graphicsLayer { alpha = if (end.leaving) 0f else 1f }
}

// An arc rather than a straight line: the time is carried, not slid. The zoom's length and curve, so it
// lands as the levels settle.
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalAnimationSpecApi::class)
private val FlightPath = BoundsTransform { initial, target ->
    keyframes {
        durationMillis = Motion.MoveMs
        initial at 0 using ArcMode.ArcBelow using FastOutSlowInEasing
        target at Motion.MoveMs
    }
}
