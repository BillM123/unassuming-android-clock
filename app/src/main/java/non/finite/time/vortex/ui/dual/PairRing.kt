package non.finite.time.vortex.ui.dual

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.stopwatch.rememberElapsedMs

/**
 * The pair's ring: once round is the whole run, the first's share clockwise from the top and the
 * second's after it. The one running grows, so its arc eats the other's.
 *
 * **A colour per member, the one holding the pair bright**: the first in the timer's own colour, the
 * second in the celebration colour — the other being a break, and a break the celebration of work
 * done. The one resting dims to its darker shade, as a stopwatch's reached part is darker than its
 * live one. A swap changes which is bright, never whose colour is whose, so the only thing a swap
 * moves is which head is eating.
 *
 * **The order the two are drawn in fades, rather than flipping.** Round ends lie one over the other
 * by drawing order, and a swap flipping it popped one head out and the other in. So the second is
 * always drawn over the first, and the first again over both at the swap's progress: at the split and
 * at the top the one head crossfades into the other, in step with the colours. Midway the overlap is
 * an opacity blend, a little darker than the Oklab fade around it. A head drawn apart from the arc
 * leaves an anti-aliased seam between the two, which is why it is a whole arc drawn again.
 *
 * **A target is a floor on the first's share** ([targetShare]): a mark where the first's arc has to
 * reach, and on pace is the arc reaching past it — where the split falls says it, since on this page
 * the celebration colour is the second's own. **Climbing back past it is celebrated**, as a reach is
 * on every ring: the first sweeps round to a whole circle in the celebration colour — a break earned
 * — holds, and settles back. Only climbing *back*: a run starts with the first at all of it, and
 * that is not having got anywhere.
 *
 * Both times are read in the draw pass, off each member's frame-driven elapsed, so a running pair
 * redraws this and recomposes nothing; only crossing the target does.
 */
@Composable
internal fun PairRing(
    first: StopwatchState,
    second: StopwatchState,
    /** The first holds the pair: running, or the last to have run. */
    firstHolds: Boolean,
    timeSource: TimeSource,
    /** The run has any time. Without, only the track: the ring stays, as a stopwatch's with goals does. */
    hasTime: Boolean,
    modifier: Modifier = Modifier,
    /** The least share of the run the first should hold, 0 to 1; null for no target. */
    targetShare: Float? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // The timer's own colours, not the page's: those trade primary for tertiary while the second
    // holds (swappedAccents), and here each member keeps its colour whoever is running.
    val own = timerColorSchemeTarget(LocalTimerColour.current?.colour, pureBackground = false)
    val firstMs = rememberElapsedMs(first, timeSource)
    val secondMs = rememberElapsedMs(second, timeSource)

    // Read every frame, but only its changes reach anything: the crossings.
    val above by remember(targetShare) {
        derivedStateOf {
            val total = firstMs.value + secondMs.value
            targetShare != null && total > 0L && firstMs.value.toFloat() / total >= targetShare
        }
    }
    var celebrating by remember { mutableStateOf(false) }
    LaunchedEffect(targetShare) {
        var below = false
        snapshotFlow { (firstMs.value + secondMs.value > 0L) to above }.collect { (running, isAbove) ->
            when {
                !running -> below = false
                !isAbove -> below = true
                below -> {
                    below = false
                    celebrating = true
                }
            }
        }
    }
    LaunchedEffect(celebrating) {
        if (celebrating) {
            delay(CelebrationHoldMs)
            celebrating = false
        }
    }
    val sweep by animateFloatAsState(if (celebrating) 1f else 0f, tween(SwapMs, easing = FastOutSlowInEasing), label = "pairRingSweep")

    val firstColour by animateColorAsState(
        targetValue = when {
            celebrating -> own.tertiary
            firstHolds -> own.primary
            else -> own.inversePrimary
        },
        animationSpec = SwapFade,
        label = "pairRingFirst",
    )
    val secondColour by animateColorAsState(
        targetValue = if (firstHolds) own.tertiaryContainer else own.tertiary,
        animationSpec = SwapFade,
        label = "pairRingSecond",
    )
    // 1 with the first on top, 0 with the second.
    val firstOnTop by animateFloatAsState(if (firstHolds) 1f else 0f, tween(SwapMs, easing = FastOutSlowInEasing), label = "pairRingOrder")
    val fillAlpha by animateFloatAsState(if (hasTime) 1f else 0f, tween(SwapMs, easing = FastOutSlowInEasing), label = "pairRingFill")
    // Where the run split when it last had time, so a reset fades the fill out where it was.
    val lastSplit = remember { floatArrayOf(1f) }
    val track = scheme.surfaceVariant

    // The tracker's pill, kept where it was while a target being cleared fades out. In the other
    // shade of whichever arc it lies on, so it shows on either member, bright or dark.
    val markAt = remember { floatArrayOf(0f) }
    targetShare?.let { markAt[0] = it }
    val markAlpha by animateFloatAsState(if (targetShare != null) 1f else 0f, tween(SwapMs, easing = FastOutSlowInEasing), label = "pairRingMarkAlpha")
    val markColour by animateColorAsState(
        targetValue = when {
            !hasTime -> own.primary
            above && celebrating -> own.tertiaryContainer
            above -> if (firstHolds) own.inversePrimary else own.primary
            else -> if (firstHolds) own.tertiary else own.tertiaryContainer
        },
        animationSpec = SwapFade,
        label = "pairRingMark",
    )

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) { track(track) }
        // A layer of its own, so the arcs and heads fade as one drawing, as the tracker's fill does.
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fillAlpha }) {
            val total = firstMs.value + secondMs.value
            if (total > 0L) lastSplit[0] = firstMs.value.toFloat() / total
            if (fillAlpha == 0f) return@Canvas
            // Swept on round to the whole circle while a crossing is celebrated.
            val split = lastSplit[0] + (1f - lastSplit[0]) * sweep
            piece(firstColour, 0f, split)
            // The second sets out from nothing at every first swap of a run.
            emergingPiece(secondColour, split, 1f)
            // Over its own arc this changes nothing; over the second's it is the first's head.
            if (firstOnTop > 0f) piece(firstColour.copy(alpha = firstColour.alpha * firstOnTop), 0f, split)
        }
        // Outside the fill's layer: the target is the user's own figure, and stays through a reset.
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (markAlpha > 0f) mark(markColour, markAt[0], markAlpha)
        }
    }
}

// The goal ring's fade between its fill and the hidden arcs, and the tracker ring's colour change.
private const val SwapMs = Motion.LayoutMs
private val SwapFade = tween<Color>(SwapMs, easing = FastOutSlowInEasing)

// The goal ring's hold of a reach.
private val CelebrationHoldMs = 1_400.milliseconds
