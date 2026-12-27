package non.finite.time.vortex.ui.layout

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.ui.dock.DockHandle // [dock]
import non.finite.time.vortex.ui.overview.ZoomOutButton
import android.os.SystemClock // [flip]
import androidx.compose.runtime.derivedStateOf // [flip]
import androidx.compose.ui.layout.Placeable // [flip]
import kotlin.math.roundToInt // [flip]
import androidx.compose.foundation.layout.Spacer // [strip]
import androidx.compose.runtime.Immutable // [name]
import androidx.compose.animation.core.Animatable // [strip]
import androidx.compose.animation.core.VectorConverter // [strip]
import androidx.compose.animation.core.snap // [strip]
import androidx.compose.foundation.layout.height // [strip]
import androidx.compose.runtime.rememberUpdatedState // [strip]
import androidx.compose.runtime.snapshotFlow // [strip]
import kotlinx.coroutines.flow.drop // [strip]
import androidx.compose.foundation.gestures.awaitEachGesture // [flip]
import androidx.compose.foundation.gestures.awaitFirstDown // [flip]
import androidx.compose.material.icons.Icons // [flip]
import androidx.compose.material.icons.filled.KeyboardArrowDown // [flip]
import androidx.compose.material.icons.filled.KeyboardArrowLeft // [flip]
import androidx.compose.material3.FilledIconButton // [flip]
import androidx.compose.material3.FloatingActionButtonDefaults // [flip]
import androidx.compose.material3.Icon // [flip]
import androidx.compose.material3.IconButtonDefaults // [flip]
import androidx.compose.material3.contentColorFor // [flip]
import androidx.compose.runtime.LaunchedEffect // [flip]
import androidx.compose.runtime.getValue // [flip]
import androidx.compose.runtime.mutableStateOf // [flip]
import androidx.compose.runtime.saveable.rememberSaveable // [flip]
import androidx.compose.runtime.setValue // [flip]
import androidx.compose.ui.graphics.graphicsLayer // [flip]
import androidx.compose.foundation.gestures.Orientation // [flip3]
import androidx.compose.foundation.gestures.rememberScrollableState // [flip3]
import androidx.compose.foundation.gestures.scrollable // [flip3]
import androidx.compose.runtime.mutableFloatStateOf // [flip3]
import androidx.compose.runtime.mutableIntStateOf // [flip3]
import androidx.compose.ui.platform.LocalDensity // [flip3]
import kotlin.math.min // [flip3]
import androidx.compose.ui.input.pointer.PointerEventPass // [flip]
import androidx.compose.ui.input.pointer.pointerInput // [flip]
import kotlinx.coroutines.delay // [flip]
import non.finite.time.vortex.ui.theme.Motion

/**
 * Which side of the screen the panel takes when there is room for it beside the clock.
 *
 * Not a preference — **it is already what the app says in portrait.** Laps slide out to the left and
 * goals come in from the right (PLAN §13.9g), so a landscape split that puts them anywhere else would
 * contradict the transition the user has already learned. Landscape gives those directions real
 * estate rather than making a new claim.
 */
internal enum class PanelSide { Start, End }

/**
 * Where a list goes once the clock has taken a side — **one slot per side, not one panel that moves
 * between them** (PLAN §13e.1).
 *
 * Handed to the panel slot so each list can claim the side it belongs to. In landscape the two lists
 * are not one place holding different things: laps live on the left and goals on the right, and there
 * is room to say so. A single travelling box can only interpolate between the two homes, which made
 * the goal list arrive *from the left* — across the whole screen when there were laps to replace, and
 * from off the wrong edge entirely when there were none, since the panel's presence and its side were
 * then animating from scratch together.
 *
 * Identity in the stacked arrangement, where there is only one place a panel can be and §13d.3's
 * vertical overshadowing is the swap.
 *
 * `@Stable` is load-bearing rather than decorative: this is the receiver of a composable lambda, so
 * an interface Compose cannot prove stable is a parameter it must assume changed — and the panel
 * would then recompose on every frame of a transition it is only being *moved* by.
 */
@Stable
internal interface PanelScope {
    /**
     * Which arrangement this is, because a list wants a height cap when it is stacked under the clock
     * and wants the whole column when it is beside it.
     */
    val sideBySide: Boolean

    /**
     * Sizes and places a list at [side]'s slot. **Horizontal only** — how tall a list may be is the
     * screen's business, not the layout's.
     */
    fun Modifier.atPanelSide(side: PanelSide): Modifier

    /**
     * [strip] How much a stacked list should take off its height cap right now, so the clock can move
     * down into the room without shrinking (PLAN §18.1). **The same animated number the room above the
     * clock is**, handed over rather than animated again, so the clock descends and the list is pushed
     * in as one motion. Always zero beside the clock, where the corner's room is taken from the width.
     */
    val capReduction: Dp
}

/** The one place a stacked panel can be, so the side is not a question. */
private class StackedPanelScope(override val capReduction: Dp) : PanelScope {
    override val sideBySide = false
    override fun Modifier.atPanelSide(side: PanelSide): Modifier = this
}

/**
 * The two slots beside the clock, each parked one half-width outside its own edge when empty.
 *
 * ```
 * start x = half × startOccupancy − half        end x = width − half × endOccupancy
 * ```
 *
 * Two occupancies rather than one presence and one side, and that is the whole of §13e.1: a swap
 * moves them in opposite directions by the same distance, so their sum holds at 1 and the clock
 * between them keeps a constant half-width. The three slots are then a strip — laps, clock, goals —
 * translating half a screen sideways in one motion, which is why nothing ever passes anything and
 * nothing resizes. The edges stay exactly adjacent at every frame: the start slot ends where the
 * clock begins.
 */
private class SplitPanelScope(
    private val width: Dp,
    private val startOccupancy: State<Float>,
    private val endOccupancy: State<Float>,
) : PanelScope {
    override val sideBySide = true
    override val capReduction = 0.dp // [strip] beside the clock the corner's room is width

    private val half = width / 2

    override fun Modifier.atPanelSide(side: PanelSide): Modifier = this
        .width(half)
        // [ui] **Read in the layout phase, not in composition.** `Modifier.offset(Dp)` reads the
        // animated value where the modifier is *built*, which is inside the panel's own composition —
        // so a travelling slot would recompose the whole list sixty times a second, which is the trap
        // `ElapsedDisplay` exists to contain and a list is a worse offender than the clock because it
        // has rows. The lambda form defers the read: the slot re-measures and nothing re-composes.
        .offset {
            val x = when (side) {
                PanelSide.Start -> half * startOccupancy.value - half
                PanelSide.End -> width - half * endOccupancy.value
            }
            IntOffset(x.roundToPx(), 0)
        }
        // [ui] Room for the corner group, which is a column down the trailing edge in landscape (PLAN
        // §13d.6) — without it an end-slot list's delete buttons sit underneath it, the one place two
        // tappable things overlapped. Constant now that a side is a side: the start slot never needs
        // it and the end slot needs it whenever it is on screen. It used to be scaled by the crossing,
        // so that a panel travelling between the sides gave the width back as it went.
        .padding(end = if (side == PanelSide.End) CornerClearance else 0.dp)
}

/**
 * Which of the two arrangements a window of this shape gets — **the whole rule, in one place.**
 *
 * Written down rather than left inline because [TimerLayout] is no longer the only thing that needs
 * the answer: [TimerCorner] stacks its buttons the other way in the other arrangement, and a corner
 * that disagreed with the layout it sits on would be a column beside a stacked clock. Each caller
 * still measures its *own* box — the corner is inset by a few dp and the layout by a margin — which is
 * the right question for each to ask; only the rule is shared.
 */
internal fun isSideBySide(maxWidth: Dp, maxHeight: Dp): Boolean = maxWidth > maxHeight

/**
 * The buttons that live in the window's top corner rather than in the control row (PLAN §13d.2).
 *
 * **Turns with the window**: a row across the top in portrait, a column down the edge in landscape.
 * The corner is the part of the screen that reaches furthest, and in landscape the screen is short —
 * a row there eats the width the clock wants, while a column runs down an edge that has height to
 * spare. It is also the direction that keeps the group out of the panel's way, since the panel takes
 * a *side* in landscape and the top in portrait.
 *
 * Structural rather than animated, and that is allowed here: the switch only happens on a rotation,
 * which relays out the entire screen anyway. The convention against switching layouts is about things
 * that change while the user is watching one screen.
 *
 * [corner] **The grammar is in the signature** — this timer's [toggles], the [exit] out of it, the
 * app-wide [settings] — because where each goes now differs by arrangement, and two screens each
 * placing their own would be the drift this function exists to prevent (2026-10-04):
 *
 * - **Portrait**: the row was getting crowded, so the exit leaves it for the *top-left* corner, which
 *   the clock's circle leaves as empty as this one. The row is the toggles, then the gear at the edge.
 * - **Landscape**: the column has height to spare, so the exit stays in it. And the column runs
 *   **bottom to top** — gear in the very corner, exit under it, toggles below — so that in both
 *   arrangements, the nearer a button is to the corner, the less it is about this timer. Top-left is
 *   not an option here anyway: the lap list takes the leading side, corner included.
 *
 * [dock] The gear moved into the dock, so its slot is empty everywhere; the exit is the overview's
 * zoom-out button, there only while many timers is on. An empty slot emits nothing, so it takes no gap
 * in the row either.
 */
@Composable
internal fun BoxScope.TimerCorner(
    // The overview's way in, on every kind's corner at once. Draws nothing while many timers is off.
    exit: @Composable () -> Unit = { ZoomOutButton() },
    settings: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    /**
     * [flip] The corner's back side (PLAN §18.1): this timer's set-and-forget settings, behind the
     * [toggles] that are flipped during use. Null for a kind with nothing there yet, which then gets
     * no arrow either — an arrow that turns over to nothing is a promise the corner cannot keep.
     */
    back: (@Composable () -> Unit)? = null,
    /**
     * [strip] What the back's tiles can unroll — the colours, the name — drawn under the row in
     * portrait and beside the column in landscape, and only while the back is showing. **The flip-back
     * waits while one is out**, so the corner cannot fold away mid-choice, and counts afresh from when it
     * is put away. See [CornerStrips].
     */
    strips: CornerStrips? = null,
    /** [strip] The back has turned over to the front, so whatever it unrolled should be put away. */
    onBackClosed: () -> Unit = {},
    /** Something on the back differs from the timer's set (PLAN §21): the arrow says so while it faces front. */
    backBadge: Boolean = false,
    toggles: @Composable () -> Unit,
) {
    // [flip] When the back was last turned to, or touched, on the monotonic clock — null while the
    // front is showing. A time rather than a flag, because **leaving the page does not flip it back**
    // (2026-10-12): the page leaves the composition when swiped away, so a countdown running here
    // would stop with it. Saved, so the page's saved-state slot carries it across; on return the
    // countdown resumes from what is left, and is already over if the user was gone long enough.
    var backSince by rememberSaveable { mutableStateOf<Long?>(null) }
    val flipped = back != null && backSince != null
    val holding = strips?.isOpen == true // [strip]
    LaunchedEffect(backSince, holding) {
        val since = backSince ?: return@LaunchedEffect
        if (holding) return@LaunchedEffect // [strip] nothing counts while something is unrolled
        // Negative only across a reboot, where the saved instant is from another epoch: treat as over.
        val gone = (SystemClock.elapsedRealtime() - since).let { if (it < 0) CornerFlipBackMs else it }
        delay((CornerFlipBackMs - gone).coerceAtLeast(0))
        backSince = null
    }
    // [strip] Put away: the countdown starts over from now rather than from the last touch before it
    // was opened, which might be long past. Only on the change, not on arriving at the page.
    val holdingNow by rememberUpdatedState(holding)
    LaunchedEffect(Unit) {
        snapshotFlow { holdingNow }.drop(1).collect { held ->
            if (!held && backSince != null) backSince = SystemClock.elapsedRealtime()
        }
    }
    val currentOnBackClosed by rememberUpdatedState(onBackClosed)
    LaunchedEffect(flipped) { if (!flipped) currentOnBackClosed() } // [strip]

    // [corner] Fills the screen rather than wrapping the group, since the exit may now live in the
    // opposite corner. Draws nothing and takes no input of its own, so the space between the two is
    // still the clock's to be tapped.
    BoxWithAnswer(
        ask = {
            val sideBySide = isSideBySide(maxWidth, maxHeight)
            sideBySide to (if (sideBySide) maxHeight else maxWidth)
        },
        modifier = modifier.matchParentSize().padding(CornerInset),
    ) { (sideBySide, length) ->

        // [flip3] **The back moves the front along rather than covering it** (CornerFaces): out of the
        // arrow, with the toggles sliding ahead of it and staying, fading only where they run past
        // [room]. A first cut slid both faces as an AnimatedContent, and since the arriving face is
        // always the one drawn on top, the single hide toggle got home first and sat over the two
        // tiles still leaving: it popped.
        //
        // One number, as everywhere else that moves (CornerFaces): 0 is the front, 1 the back.
        val turn = animateFloatAsState(
            targetValue = if (flipped) 1f else 0f,
            animationSpec = FlipMotionFloat,
            label = "cornerFlip",
        )
        // The back is composed only while it can be seen, so TalkBack never finds a tile nobody can
        // see. Derived, so the per-frame value recomposes nothing but this answer. The front stays:
        // it is still there, and still works, beside the back.
        val backComposed by remember(flipped) { derivedStateOf { flipped || turn.value > 0f } }

        // [flip3] How far along the corner both faces may reach before they fade: everything but the
        // arrow's slot and one spare, for the exit (the zoom-out button's, once the overview returns).
        // Landscape runs to the bottom: the panel beside the column is already kept clear of it.
        val slot = CornerSlot + CornerGap
        val room = length - slot * 2

        val face: @Composable () -> Unit = {
            CornerFaces(
                turn = turn,
                sideBySide = sideBySide,
                room = room,
                front = { CornerGroup(sideBySide) { toggles() } },
                back = if (back != null && backComposed) {
                    {
                        // The pointer input is the countdown's restart: any touch on the back is the
                        // user still at it.
                        Box(
                            modifier = Modifier
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                        if (backSince != null) backSince = SystemClock.elapsedRealtime()
                                    }
                                },
                        ) {
                            CornerGroup(sideBySide) { back() }
                        }
                    }
                } else {
                    null
                },
            )
        }

        val arrow: @Composable () -> Unit = {
            if (back != null) {
                FlipArrow(
                    flipped = flipped,
                    sideBySide = sideBySide,
                    badge = backBadge && !flipped,
                    onClick = {
                        backSince = if (flipped) null else SystemClock.elapsedRealtime()
                    },
                )
            }
        }

        // [strip] Laid out under the row in portrait and beside the column in landscape, at full
        // length; how each appears is its own business (see [CornerStrips]). The clock is moved clear
        // of it by `TimerLayout`'s corner reserve.
        val stripBox: @Composable (vertical: Boolean) -> Unit = { vertical ->
            if (strips != null) {
                Box(modifier = if (vertical) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()) {
                    strips.Draw(vertical = vertical, backShowing = flipped)
                }
            }
        }

        // For the tiles' labels (TileLabel), which stand clear of the next tile either way.
        CompositionLocalProvider(LocalCornerIsColumn provides sideBySide) {
            if (sideBySide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CornerGap),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    stripBox(true)
                    ReversedColumn(gap = CornerGap) {
                        face()
                        exit()
                        settings()
                        arrow() // [flip] the very corner, where the gear was
                    }
                }
            } else {
                Box(modifier = Modifier.align(Alignment.TopStart)) { exit() }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(CornerGap),
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CornerGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        face()
                        settings()
                        arrow() // [flip] the outer edge, where the gear was
                    }
                    stripBox(false)
                }
            }
        }
    }
}

/**
 * [name] The room something unrolled from the corner takes, in each arrangement: [stacked] as height
 * above the clock in portrait, [beside] as width beside it in landscape.
 */
@Immutable
data class CornerReserve(val stacked: Dp, val beside: Dp) {
    companion object {
        val None = CornerReserve(0.dp, 0.dp)
    }
}

/**
 * [strip] The gap between the corner's row and an unrolled strip — which, with the strip's own
 * thickness, is how far a screen asks [TimerLayout] to move the clock clear of it.
 */
internal val StripClearance: Dp get() = CornerGap // a getter: CornerGap is declared further down

/**
 * [strip] What a corner's back can unroll into the slot under it. **Each strip has a place of its own
 * in that slot**, shown while it is the open one and the back is showing — so switching from one to
 * another plays the first leaving and the second arriving at once, in the same place (the user's
 * call, 2026-10-13). A single slot that swapped what it held made that switch a cut.
 *
 * Each strip choreographs its own arrival and departure (the colours fall into place one by one), so
 * an implementation gives its `AnimatedVisibility`s no transition of their own and lets their content's
 * `animateEnterExit` decide how long it stays.
 */
@Stable
interface CornerStrips {
    /** Something is out — the flip-back waits. */
    val isOpen: Boolean

    @Composable
    fun Draw(vertical: Boolean, backShowing: Boolean)
}

// [strip] How the clock moves clear of the strip: at the flip's speed, so the clock giving way and the
// corner turning over read as one gesture.
private val ReserveMotion = Motion.move<Dp>()

/**
 * [flip] The corner's two faces in one window, positioned from one number, [turn]: 0 shows the
 * front, 1 the back.
 *
 * ```
 * pushed = (back + gap) × turn        window = min(front + pushed, room)
 * ```
 *
 * Both are measured along the strip — across in portrait, up in landscape — and anchored at the
 * arrow's end. [flip3] **The back moves the front along rather than covering it**: it comes out of the
 * arrow and the front slides ahead of it by the same distance plus a gap, so the two travel as one
 * train and never overlap. A cover in the background colour, which the overlap needed, showed as a bar
 * over the toggles.
 *
 * **Past [room] the train runs on out of sight and can be scrolled**, like a list: whatever it has
 * beyond the far end can be dragged into view, which sends as much past the arrow's end, and each end
 * fades by how much lies beyond it ([fadingEdges]). The far end's fade grows in as the turning train
 * runs out of room, so a face that fits is never touched and one that runs out fades only as far as it
 * runs out.
 *
 * Clipped, because the back waits just outside the window — behind the arrow — until it is drawn in.
 */
@Composable
private fun CornerFaces(
    turn: State<Float>,
    sideBySide: Boolean,
    room: Dp,
    front: (@Composable () -> Unit)?,
    back: (@Composable () -> Unit)?,
) {
    // [flip3] How far the train runs past [room] (written by the measure pass, which is the only thing
    // that knows) and how far it has been scrolled back along it, both in px from the arrow's end.
    val overflow = remember { mutableIntStateOf(0) }
    var scrolled by remember { mutableFloatStateOf(0f) }
    val scrollable = rememberScrollableState { delta ->
        // Dragging towards the arrow's end — right, or up — brings the far end into view.
        val along = if (sideBySide) -delta else delta
        val next = (scrolled + along).coerceIn(0f, overflow.intValue.toFloat())
        val used = next - scrolled
        scrolled = next
        if (sideBySide) -used else used
    }
    // Only takes a drag when there is somewhere to go; otherwise a swipe starting here is the page's.
    val overflowing by remember { derivedStateOf { overflow.intValue > 0 } }
    // Back to the arrow's end once turned back over, so the next turn starts from it.
    LaunchedEffect(turn) { snapshotFlow { turn.value == 0f }.collect { if (it) scrolled = 0f } }
    val fade = with(LocalDensity.current) { CornerFade.toPx() }
    val shown = { min(scrolled, overflow.intValue.toFloat()) }
    val nearFade = { (shown() / fade).coerceIn(0f, 1f) }
    val farFade = { ((overflow.intValue - shown()) / fade).coerceIn(0f, 1f) }

    Layout(
        contents = listOf(front ?: {}, back ?: {}),
        modifier = Modifier
            .clipToBounds()
            .scrollable(
                state = scrollable,
                orientation = if (sideBySide) Orientation.Vertical else Orientation.Horizontal,
                enabled = overflowing,
            )
            // Arrow above in landscape, so its end is the start; to the right in portrait, the end.
            .fadingEdges(
                startAlpha = if (sideBySide) nearFade else farFade,
                endAlpha = if (sideBySide) farFade else nearFade,
                vertical = sideBySide,
                fade = CornerFade,
            ),
    ) { (fronts, backs), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val frontPlaced = fronts.firstOrNull()?.measure(loose)
        val backPlaced = backs.firstOrNull()?.measure(loose)
        // Read here, in the measure pass, so a turning corner re-lays itself out and recomposes nothing.
        val t = turn.value

        fun along(p: Placeable?) = if (p == null) 0 else if (sideBySide) p.height else p.width
        fun across(p: Placeable?) = if (p == null) 0 else if (sideBySide) p.width else p.height

        val frontLength = along(frontPlaced)
        val backLength = along(backPlaced)
        val backIn = (backLength * t).roundToInt()
        // [flip3] How far the front has moved along: the back's way in, and the gap opening between them.
        val pushed = backIn + (CornerGap.toPx() * t).roundToInt()
        val space = minOf(room.roundToPx(), if (sideBySide) constraints.maxHeight else constraints.maxWidth)
        val train = frontLength + pushed
        val over = (train - space).coerceAtLeast(0)
        // [flip3] Written here because only measuring knows it; read by the scroll and the fades.
        overflow.intValue = over
        val shift = min(scrolled, over.toFloat()).roundToInt()
        val window = minOf(train, space)
        val thickness = maxOf(across(frontPlaced), across(backPlaced))

        if (sideBySide) {
            // The arrow is above: anchor everything to the top, bring the back down from it, and move
            // the front down ahead of it. Scrolled, the whole train rises towards the arrow.
            layout(thickness, window) {
                frontPlaced?.place((thickness - frontPlaced.width) / 2, pushed - shift)
                backPlaced?.place((thickness - backPlaced.width) / 2, backIn - backLength - shift)
            }
        } else {
            // The arrow is to the right: anchor everything to the right, bring the back in from it, and
            // move the front left ahead of it. Scrolled, the whole train moves right towards the arrow.
            layout(window, thickness) {
                frontPlaced?.place(window - frontPlaced.width - pushed + shift, (thickness - frontPlaced.height) / 2)
                backPlaced?.place(window - backIn + shift, (thickness - backPlaced.height) / 2)
            }
        }
    }
}

/** [flip] One face's buttons, in the direction the corner runs in this arrangement. */
@Composable
private fun CornerGroup(sideBySide: Boolean, content: @Composable () -> Unit) {
    if (sideBySide) {
        ReversedColumn(gap = CornerGap) { content() }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CornerGap),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

/**
 * [flip] The arrow that turns the corner over (PLAN §18.1). Points the way the settings will come
 * from — inwards along the row in portrait, down the column in landscape — and turns round once
 * they have, to say it will send them back.
 *
 * Filled in the FAB's container colour, as the gear and the zoom-out button were (the user's call,
 * 2026-10-12): it takes the gear's place at the edge, and the corner keeps the grammar it had — the
 * button nearest the corner is the one least about this timer's state. A plain arrow was tried first
 * and read as weaker than the toggles it governs.
 */
@Composable
private fun FlipArrow(flipped: Boolean, sideBySide: Boolean, badge: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = FlipMotionFloat,
        label = "flipArrow",
    )
    val container = FloatingActionButtonDefaults.containerColor
    TileLabel(
        text = stringResource(if (flipped) R.string.corner_show_toggles else R.string.corner_show_settings),
        modifier = Modifier.cornerBadge(badge),
    ) {
        FilledIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = container,
                contentColor = contentColorFor(container),
            ),
        ) {
            Icon(
                imageVector = if (sideBySide) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(
                    if (flipped) R.string.corner_show_toggles_description else R.string.corner_show_settings_description,
                ),
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
    }
}

/** [flip] How long the back stays up untouched: longer than the dock's five, since reading takes longer. */
private const val CornerFlipBackMs = 10_000L

private val FlipMotionFloat = Motion.move<Float>()

/**
 * [corner] A column whose *last* child is on top.
 *
 * So callers write the corner once, in reading order, and the landscape column still puts the gear in
 * the corner. `Column` has no reverse; the alternative was every caller handing its buttons over as a
 * list so this could iterate it backwards, which turns a slot into bookkeeping at both call sites.
 */
@Composable
private fun ReversedColumn(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val gapPx = gap.roundToPx()
        val width = placeables.maxOfOrNull { it.width } ?: 0
        val height = placeables.sumOf { it.height } + gapPx * (placeables.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var y = 0
            for (placeable in placeables.asReversed()) {
                placeable.placeRelative((width - placeable.width) / 2, y)
                y += placeable.height + gapPx
            }
        }
    }
}

// [ui] The group takes its distance from the window edge, not from the content margin — that is the
// whole reason it is laid out over the column rather than in it.
private val CornerInset = 4.dp
private val CornerGap = 4.dp

// [flip3] One corner button's footprint, touch target included, and the length of the fade at an end
// the tiles run on past.
private val CornerSlot = 48.dp
private val CornerFade = 24.dp

// [ui] How wide the group is when it is a column: one Material icon button plus its inset on both
// sides. Stated here rather than measured, because the thing that needs it — the panel underneath —
// needs it at layout time and would otherwise have to wait a frame to find out.
private val CornerClearance = 40.dp + CornerInset * 2

/**
 * Measured and drawn at its real height, but **reported as nothing** to whatever is laying it out.
 *
 * The one trick both of the panel's disappearances are built on (PLAN §13d.3). Whether a list is
 * being replaced or the whole panel is being closed, the thing that should happen is the same: the
 * height the layout is heading for is the *new* one from the first frame, and the old content is left
 * in place to be clipped away as the panel travels there. Measured normally it holds the panel open
 * until it has gone, which is a pause followed by a resize rather than one motion.
 *
 * Something above must clip, or the overflow draws over whatever is below the panel.
 * `animateContentSize` does, and it is the same modifier doing the shrinking.
 */
internal fun Modifier.takesNoHeight(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, 0) { placeable.place(0, 0) }
}

/**
 * The arrangement every timer kind shares: a clock, an optional panel of rows, and a row of controls
 * (PLAN §13c.3).
 *
 * **A container rather than something each screen does for itself**, because the pair has the same
 * problem and wants the same answer, and §9c's zoomable overview lands on top of both. Written into
 * one screen it gets written twice and diverges.
 *
 * Two arrangements, chosen by the shape of the window and nothing else:
 *
 *  - **Stacked** — clock above panel above controls. Portrait.
 *  - **Side by side** — clock and panel share the width, controls still across the bottom. Landscape,
 *    which is the case this exists for: the clock is sized by the smaller of its two dimensions, so
 *    stacking it above a list left it a fraction of the height and therefore tiny. An empty panel
 *    takes no width there rather than putting the layout back, so the clock has the whole width
 *    without anything having switched.
 *
 * The controls stay across the bottom in both, at the cost of the height they take from the circle.
 * A first cut, deliberately (agreed 2026-09-17); stacking them beside the clock is the alternative
 * and wants looking at rather than arguing about.
 */
@Composable
internal fun TimerLayout(
    /**
     * Whether the panel is open: it has something in it *and* the user has not put it away. Drives
     * how much room it takes, not which arrangement is used — the panel is composed either way, so it
     * can open and close rather than appear.
     */
    panelVisible: Boolean,
    panelSide: PanelSide,
    modifier: Modifier = Modifier,
    /**
     * Composed in a [PanelScope], which tells it which arrangement it is in and — when there is more
     * than one place to be — lets each list claim the side it lives on.
     */
    panel: @Composable PanelScope.() -> Unit,
    controls: @Composable () -> Unit,
    /**
     * [strip] Room the corner has unrolled into (the colour strip), which the clock moves out of:
     * stacked, the clock moves *down* by this much — the screen takes the same off its list's cap, so
     * the list gives up the height and the clock keeps its size (the user's design, 2026-10-12);
     * beside the clock, the clock gives up this much width on the corner's side. **The target, not an
     * animated value** — animated here, once, for everything that moves with it. [name] One figure per
     * arrangement, since what is unrolled need not be the same size both ways: the name field is a
     * strip's height in portrait but a field's width in landscape.
     */
    cornerReserve: CornerReserve = CornerReserve.None,
    clock: @Composable () -> Unit,
) {
    // Measured rather than read off the configuration, so a split-screen window or an unfolded
    // foldable gets the arrangement its actual shape deserves instead of the one the device
    // claims.
    //
    // **Not conditioned on the panel having anything in it**, which it was at first, on the
    // grounds that half a screen of empty column beside a clock is worse than a clock with room.
    // True, and it bought that at the price of *switching layouts* when the first lap arrived —
    // a structural change, so nothing animated and the clock teleported. The objection also
    // turned out to be avoidable: [SplitRow] animates the panel's width from nothing, so an
    // empty panel takes no space and the clock has the full width anyway. Same end state, no
    // jump to get there.
    BoxWithAnswer(ask = { isSideBySide(maxWidth, maxHeight) }, modifier = modifier) { sideBySide ->

        // [strip] One number for the room above the clock, the list's cap and the clock's width beside
        // the corner. It was animated by each screen at first and then animated *again* by the list's
        // own height animation, so the list trailed the clock and the two read as separate motions.
        val target = if (sideBySide) cornerReserve.beside else cornerReserve.stacked
        val reserve = remember { Animatable(target, Dp.VectorConverter) }
        LaunchedEffect(target) { reserve.animateTo(target, ReserveMotion) }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (sideBySide) {
                SplitRow(
                    panelSide = panelSide,
                    panelVisible = panelVisible,
                    endReserve = reserve.value, // [strip]
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    clock = clock,
                    panel = panel,
                )
            } else {
                Spacer(Modifier.height(reserve.value)) // [strip]
                // [ui] The clock takes whatever vertical space the panel does not, so with an empty
                // panel it sits dead centre. The weight is on the clock rather than the panel because
                // a weight reserves its share whether or not anything is drawn in it.
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    clock()
                }

                // [ui] The container animates its own height and the clock above is handed whatever
                // is left on every frame, so the digits slide up as rows arrive and back down when a
                // reset takes them away — with nothing having to know where the clock "should" be.
                // [strip] **Except while the corner's room is moving**: then the list's cap is
                // changing every frame in step with the room above the clock, and easing towards each
                // new height would leave the list trailing — so it snaps, which is to say it follows
                // the one animation already running.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(if (reserve.isRunning) snap() else PanelSizeMotion),
                ) {
                    // [ui] **Closed, the panel reports no height rather than not being composed** —
                    // which is what makes [panelVisible] mean the same thing in both arrangements.
                    // It was read only by [SplitRow] at first, so hiding the panel did nothing at all
                    // in portrait. Reported as nothing it is still drawn, so the animation above
                    // clips it away from the bottom as the clock comes down over it: the same motion
                    // a list being replaced gets, for the same reason.
                    Box(modifier = if (panelVisible) Modifier else Modifier.takesNoHeight()) {
                        StackedPanelScope(capReduction = reserve.value).panel() // [strip]
                    }
                }
            }

            // [dock] The row and the strip under it are the dock's handle: swipe up to open, down to
            // close. Registered here so every kind's controls are, without any screen knowing.
            DockHandle { controls() }
        }
    }
}

/**
 * Clock and panel side by side, with the clock **giving way** to whichever side has a list and the
 * lists **arriving from their own edge** of the screen.
 *
 * Positions and widths rather than a `Row` of two children, and that is the whole point of the
 * composable. Reordering a `Row` is a recomposition: the clock would be on the left, and then on the
 * right, having never been anywhere in between. Adding or removing a child is the same jump in the
 * other axis. Driving both from animated numbers makes the clock *travel* and the lists *arrive*,
 * which is what says laps and goals are two places rather than two states of one panel.
 *
 * Everything falls out of two numbers — how much of its half each side is claiming — so the
 * intermediate frames are real layouts rather than a cross-fade between two finished ones:
 *
 * ```
 * clock w = width − half × (startOccupancy + endOccupancy)     clock x = half × startOccupancy
 * ```
 *
 * The slots themselves are [SplitPanelScope]'s, and the clock is simply what is left between them.
 * **Two occupancies rather than one presence and one side** (PLAN §13e.1): during a swap they move
 * in opposite directions by equal distances, so their sum holds at 1, the clock keeps a constant
 * half-width, and the whole strip — laps, clock, goals — translates half a screen sideways as one
 * motion. With both at 0 the clock has the lot and each list is parked outside its own edge, which is
 * exactly the arrangement a landscape screen with nothing to list should have, reached by arithmetic
 * rather than by a second layout.
 */
@Composable
private fun SplitRow(
    panelSide: PanelSide,
    panelVisible: Boolean,
    /** [strip] Width the clock gives up on the end side, where the corner's strip runs down. */
    endReserve: Dp = 0.dp,
    modifier: Modifier = Modifier,
    clock: @Composable () -> Unit,
    panel: @Composable PanelScope.() -> Unit,
) {
    // Clipped because a parked list is genuinely outside: without this it draws across the content
    // margin and off the edge of the window, which on the leading side means a list of laps laid over
    // the screen's own border.
    BoxWithConstraints(modifier.clipToBounds()) {
        // How much of its half each side has taken. Only one of them can be claimed at a time as the
        // panel is currently used, but nothing here says so — a landscape with a list on both sides
        // is a layout this arithmetic already describes.
        val startOccupancy = animateFloatAsState(
            targetValue = if (panelVisible && panelSide == PanelSide.Start) 1f else 0f,
            animationSpec = TimerMotion,
            label = "startPanel",
        )
        val endOccupancy = animateFloatAsState(
            targetValue = if (panelVisible && panelSide == PanelSide.End) 1f else 0f,
            animationSpec = TimerMotion,
            label = "endPanel",
        )

        val half = maxWidth / 2
        val claimed = half * (startOccupancy.value + endOccupancy.value)

        Box(
            modifier = Modifier
                // Coerced only against float drift at the crossover. The two occupancies cannot
                // actually sum past 1: interrupt a swap however you like and both are still tweening
                // the same distance in opposite directions from wherever they had got to.
                .width((maxWidth - claimed - endReserve).coerceAtLeast(0.dp)) // [strip]
                .fillMaxHeight()
                // Pushed right by the start slot and by nothing else: the end slot eats into the
                // clock's width from the far side, which needs no offset to express.
                .offset(x = half * startOccupancy.value),
            contentAlignment = Alignment.Center,
        ) {
            clock()
        }

        // [ui] The full width, with the slots placing themselves inside it. Remembered so the
        // instance is stable across the per-frame recompositions the clock's width causes above —
        // a fresh scope every frame is a changed parameter, and the panel would recompose with it.
        val scope = remember(maxWidth, startOccupancy, endOccupancy) {
            SplitPanelScope(maxWidth, startOccupancy, endOccupancy)
        }

        Box(modifier = Modifier.fillMaxSize()) { scope.panel() }
    }
}

/**
 * How the clock and the panel move.
 *
 * **A tween rather than a spring**, and the reason is a complaint rather than a preference: a
 * critically damped spring accelerates from rest, so its first frames barely move and the whole
 * thing reads as a pause before anything happens. Lowering the stiffness to slow it down makes that
 * worse, not better — the two things being asked for, "less hurried" and "starts when I press it",
 * pull in opposite directions on a spring and in the same direction on an eased tween.
 *
 * [FastOutSlowInEasing] is Material's standard for something moving across the screen: away quickly,
 * settling gently. The duration is long enough for a clock crossing half a screen to be followed and
 * short enough not to be waited on.
 */
private val TimerMotion = Motion.layout<Float>()

/** The same motion for the stacked arrangement's height, so the two orientations feel like one app. */
private val PanelSizeMotion = Motion.layout<IntSize>()
