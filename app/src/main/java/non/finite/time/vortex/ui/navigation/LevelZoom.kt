package non.finite.time.vortex.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import non.finite.time.vortex.ui.theme.Motion
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/** How a zoom between levels moves, wherever there is one: the overview's and the alarm list's. */
internal val ZoomMotion = Motion.move<Float>()

/** How small a page gets on its way up, and how near the list starts on its way down. */
internal const val ZoomFar = 0.9f
internal const val ZoomNear = 1.08f

/**
 * The zoom that goes to [level] as it changes, and that a pinch or a back gesture can hold part-way and
 * turn round. Let go of far enough towards another level, it asks for that one through [onLevel].
 */
@Composable
internal fun <S> rememberLevelZoom(level: S, onLevel: (S) -> Unit): LevelZoom<S> {
    val currentOnLevel by rememberUpdatedState(onLevel)
    val scope = rememberCoroutineScope()
    val zoom = remember(scope) { LevelZoom(SeekableTransitionState(level), scope, onLevel = { currentOnLevel(it) }) }
    // On each release too: a gesture may have stopped the zoom on its way to the level, and then no
    // change of level comes to carry it on.
    LaunchedEffect(level, zoom.releases) { zoom.goTo(level) }
    LaunchedEffect(zoom) { zoom.followLandings() }
    return zoom
}

/**
 * A pinch between the levels (PLAN §9c.4: a pinch implies a level, a swipe a sibling): fingers
 * [closing] on a page go up to the overview, spreading on the overview come back down. **Follows the
 * fingers** towards [to] rather than firing at a threshold, as the dock follows its swipe. Let go far
 * enough and [to] is the level; short of that it settles back. Fingers going the other way turn a zoom
 * still on its way round.
 *
 * Watches on the initial pass, so it sees two fingers before anything under them does — and once the
 * pinch is recognised it takes every change, so a button under a finger is cancelled rather than
 * pressed and the pager does not turn. One finger passes through untouched.
 */
internal fun <S> Modifier.pinchBetweenLevels(
    zoom: LevelZoom<S>,
    closing: Boolean,
    to: S,
): Modifier = pointerInput(zoom, closing, to) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var scale = 1f
        var pinching = false
        var progress = 0f
        var towards = to
        var ended = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.count { it.pressed }
            if (pressed == 0) break
            if (pinching) {
                // Every change, to the last finger's lift, so what is left of the gesture acts on nothing.
                event.changes.forEach { it.consume() }
                if (ended) continue
                if (pressed < 2) {
                    ended = true
                    zoom.letGo(progress >= PinchCommit, towards)
                    continue
                }
            } else if (pressed < 2) {
                continue
            } else {
                // Two fingers are a pinch before they have moved enough to say so: a hold under one of
                // them would otherwise run out first and start as well.
                event.changes.forEach { it.consume() }
            }
            scale *= event.calculateZoom()
            if (!pinching && abs(1f - scale) * event.calculateCentroidSize() > viewConfiguration.touchSlop) {
                pinching = true
                // Counted from here: the slop is a third of the way, and arrived as one step however slow.
                scale = 1f
                event.changes.forEach { it.consume() }
            }
            if (pinching) {
                // Spreading is measured on the same scale reversed, so the two ways feel the same: the
                // fingers end where the other way began.
                val travel = if (closing) 1f - scale else 1f - 1f / scale
                towards = if (travel < 0f) zoom.awayFrom(to) else to
                progress = if (travel < 0f && towards == to) 0f else (abs(travel) / PinchRange).coerceAtMost(1f)
                zoom.follow(progress, towards)
            }
        }
        if (pinching && !ended) zoom.letGo(progress >= PinchCommit, towards)
    }
}

/**
 * A zoom between levels under a gesture's control ([rememberLevelZoom]). What it looks like is for
 * whoever draws the levels, from [state].
 *
 * It follows a gesture **no faster than it plays by itself**: a slow pinch is followed exactly, and a
 * sudden one plays as the zoom would rather than teleporting the time across the screen.
 *
 * Main thread, from the gesture's callbacks.
 */
@Stable
internal class LevelZoom<S>(
    val state: SeekableTransitionState<S>,
    private val scope: CoroutineScope,
    private val onLevel: (S) -> Unit,
) {
    /** How many times a gesture has let go. */
    var releases by mutableIntStateOf(0)
        private set
    private var job: Job? = null
    /**
     * Whether the levels have been drawn at rest since the last zoom. A new one begun before that takes up
     * what is left of the last one's flight, and the time jumps across the screen.
     */
    private var landed = true

    /** Whether a gesture has it, and where that is taking it. */
    private var held = false
    private var heading: S? = null
    /** Whether that is back to where the running zoom came from. */
    private var turned = false
    /** How far along the zoom was when the gesture caught it, how far it should be now, and how far it is. */
    private var caught = 0f
    private var target = 0f
    private var shown = 0f

    private val moving get() = state.currentState != state.targetState

    /** The other end of a zoom on its way to or from [to]; [to] itself at rest, where there is none. */
    fun awayFrom(to: S): S = when {
        !moving -> to
        to == state.targetState -> state.currentState
        else -> state.targetState
    }

    /** Back, from a level that has one below it: to [to], followed and let go of as a pinch is. */
    @Composable
    fun BackHandler(to: S, enabled: Boolean) {
        PredictiveBackHandler(enabled = enabled) { events ->
            try {
                events.collect { follow(it.progress, to) }
                letGo(commit = true, to)
            } catch (e: CancellationException) {
                letGo(commit = false, to)
                throw e
            }
        }
    }

    /** The gesture is [progress] of the way towards [to]. */
    fun follow(progress: Float, to: S) {
        if (!held || heading != to) catch(to)
        target = if (turned) caught * (1f - progress) else caught + (1f - caught) * progress
    }

    /** From wherever the picture is, whether a zoom of its own or a settling back had it there. */
    private fun catch(to: S) {
        job?.cancel()
        held = true
        heading = to
        turned = moving && to == state.currentState
        // Turned, it is the running zoom played backwards: a zoom of its own to where that one came from
        // would begin at its end, the picture jumping there.
        val through = if (turned) state.targetState else to
        val fresh = state.targetState != through
        caught = if (fresh || !moving) 0f else state.fraction
        shown = caught
        target = caught
        job = scope.launch {
            if (fresh) {
                awaitLanded()
                // Held at the start until the other level is built and its time has found the row's:
                // a flight that joins late shows from where the transition has got to, and skips the rest.
                state.seekTo(0f, through)
                while (state.targetState != through) withFrameNanos { }
                withFrameNanos { }
            }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val step = (now - last) / (Motion.MoveMs * 1_000_000f)
                last = now
                shown += (target - shown).coerceIn(-step, step)
                state.seekTo(shown, through)
            }
        }
    }

    /** Let go, for [goTo] to take from where it is; far enough, [to] is the level it takes it to. */
    fun letGo(commit: Boolean, to: S) {
        if (held) {
            held = false
            job?.cancel()
            releases++
        }
        if (commit) onLevel(to)
    }

    /** On to [level] from wherever it is, unless a gesture has it. */
    fun goTo(level: S) {
        if (held) return
        job?.cancel()
        job = scope.launch {
            if (moving && state.currentState == level) {
                runBack()
            } else {
                if (!moving && state.currentState != level) awaitLanded()
                state.animateTo(level)
            }
        }
    }

    /** Keeps [landed], for as long as it runs. */
    suspend fun followLandings() = snapshotFlow { moving }.collectLatest { moving ->
        landed = false
        if (moving) return@collectLatest
        // Two frames: the first is under way before the levels are composed at rest in it.
        repeat(2) { withFrameNanos { } }
        landed = true
    }

    private suspend fun awaitLanded() {
        while (!landed) withFrameNanos { }
    }

    /**
     * Back to where the running zoom came from, **by seeking**, and then the transition is ended there.
     * Asking the state to animate there instead first finishes the way it was interrupted on — which
     * played the whole flight up to the overview after a pinch had been taken back.
     *
     * Evenly, as the zoom's own curve is drawn over the fraction: eased here too, it ran at twice the speed.
     */
    private suspend fun runBack() {
        val from = state.fraction
        val through = state.targetState
        val duration = Motion.MoveMs * from * 1_000_000f
        val start = withFrameNanos { it }
        var t = if (duration > 0f) 0f else 1f
        while (t < 1f) {
            t = ((withFrameNanos { it } - start) / duration).coerceAtMost(1f)
            state.seekTo(from * (1f - t), through)
        }
        state.snapTo(state.currentState)
    }
}

/** How far the fingers close, as a fraction of where they started, for the whole way up. */
private const val PinchRange = 0.5f

/** Let go past this much of the way and it goes on up; short of it, it settles back. */
private const val PinchCommit = 0.3f
