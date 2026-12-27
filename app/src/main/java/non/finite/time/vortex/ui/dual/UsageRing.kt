package non.finite.time.vortex.ui.dual

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import non.finite.time.vortex.ui.stopwatch.MarkLengthFraction
import non.finite.time.vortex.ui.stopwatch.MarkThicknessFraction
import non.finite.time.vortex.ui.stopwatch.RingStrokeFraction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import non.finite.time.vortex.ui.theme.Motion

/**
 * The range as a ring round the tracker's face, where a stopwatch wears its goals (PLAN §20): once
 * round is the whole range, and it fills as the range is lived. **Totals, not a dial**: from the top
 * the time the screen was off, then the time it was on, then what nothing measured, and the rest of
 * the range empty. Where in the range a use fell is not drawn.
 *
 * [reading] is read here, so the second's tick recomposes this and nothing round it.
 */
@Composable
internal fun UsageRing(
    visible: Boolean,
    reading: () -> UsageReading,
    /**
     * The clock is showing symbols. **The whole fill goes**: the arc of time on is the total the
     * panel is hiding. The track stays, as the goal ring's does.
     */
    obscured: Boolean,
    modifier: Modifier = Modifier,
    /**
     * A reach not yet celebrated, and someone looking. [onCelebrate] is called as the celebration
     * starts, so it is not shown again; this going false then does not cut it short.
     */
    celebrate: Boolean = false,
    onCelebrate: () -> Unit = {},
) {
    // The goal ring's celebration: the time off sweeps on round to a full circle in the reach's
    // colour, holds, and goes back to the real parts.
    var celebrating by remember { mutableStateOf(false) }
    LaunchedEffect(celebrate) {
        if (celebrate && !celebrating) {
            celebrating = true
            onCelebrate()
        }
    }
    LaunchedEffect(celebrating) {
        if (celebrating) {
            delay(CelebrationHoldMs)
            celebrating = false
        }
    }

    val scheme = MaterialTheme.colorScheme
    val colours = remember(scheme) {
        UsageRingColours(
            // The goal ring's track.
            unlived = scheme.surfaceVariant,
            unmeasured = scheme.untracked,
            // The goal ring's pair. Its live colour, the one that stands out, is for the time off:
            // the bright part is the wanted one, as a goal being reached is on a stopwatch.
            down = scheme.primary,
            inUse = scheme.inversePrimary,
            // The goal ring's colour for a reach, which the time off turns once it is past the goal.
            reached = scheme.tertiary,
            onReached = scheme.onTertiary,
        )
    }

    // Where each part ends, eased: a second's step is too small to see move, and another range slides
    // the three ends to their new places instead of cutting to them.
    val read = reading()
    val offEnd by animateFloatAsState(if (celebrating) 1f else read.off, RangeChange, label = "usageRingOff")
    val onEnd by animateFloatAsState(read.off + read.on, RangeChange, label = "usageRingOn")
    val livedEnd by animateFloatAsState(maxOf(read.lived, read.off + read.on), RangeChange, label = "usageRingLived")
    val fillAlpha by animateFloatAsState(
        targetValue = if (obscured) 0f else 1f,
        animationSpec = tween(HideMs, easing = FastOutSlowInEasing),
        label = "usageRingFill",
    )

    // The goal: a mark where the time off has to get to, in the colour that part turns on getting
    // there. Kept where it was while a goal being cleared fades out.
    val goalAt = remember { floatArrayOf(0f) }
    read.goal?.let { goalAt[0] = it }
    val markAt by animateFloatAsState(goalAt[0], RangeChange, label = "usageRingGoal")
    val markAlpha by animateFloatAsState(if (read.goal != null) 1f else 0f, RangeChange, label = "usageRingGoalAlpha")
    val downColour by animateColorAsState(
        targetValue = if (read.goalOnPace) colours.reached else colours.down,
        animationSpec = tween(HideMs, easing = FastOutSlowInEasing),
        label = "usageRingDown",
    )
    // Lying on the part it turned once reached, unless the fill is hidden and it lies on the track.
    val markColour by animateColorAsState(
        targetValue = if (read.goalReached && !obscured) colours.onReached else colours.reached,
        animationSpec = tween(HideMs, easing = FastOutSlowInEasing),
        label = "usageRingMark",
    )
    // With the fill hidden the sweep would say where the time off stood, so a hidden clock gets the
    // goal ring's answer: a whole circle, which carries no position at any opacity.
    val flashAlpha by animateFloatAsState(
        targetValue = if (celebrating && obscured) 1f else 0f,
        animationSpec = tween(HideMs, easing = FastOutSlowInEasing),
        label = "usageRingFlash",
    )

    AnimatedVisibility(
        visible = visible,
        // Arrives round the clock from slightly inside itself, as the goal ring does.
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            track(colours.unlived)
        }
        // A layer of its own, so the arcs fade as one drawing and not each through the ones under it.
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fillAlpha }) {
            if (fillAlpha == 0f) return@Canvas
            // The goal ring's ribbon: every piece round at both ends, and the last part first, so
            // each part's head noses into the one after it and only the newest end shows its own.
            piece(colours.unmeasured, onEnd, livedEnd)
            piece(colours.inUse, offEnd, onEnd)
            piece(downColour, 0f, offEnd)
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (flashAlpha > 0f) track(colours.reached.copy(alpha = flashAlpha))
        }
        // Over the fill and outside its layer: the goal is the user's own figure, so it stays with
        // the track when the clock is hidden.
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (markAlpha > 0f) mark(markColour, markAt, markAlpha)
        }
    }
}

/** The ring's part nothing measured, and anything else that untracked time is the cause of. */
internal val ColorScheme.untracked: Color get() = outline.copy(alpha = 0.6f)

private class UsageRingColours(
    /** The range still ahead: the track. */
    val unlived: Color,
    /** Lived, and nothing measured it: tracking was off, or a reboot took the stretch. */
    val unmeasured: Color,
    val down: Color,
    val inUse: Color,
    val reached: Color,
    val onReached: Color,
)

/** The goal ring's mark for a reach: a pill across the stroke, short of its edges. */
internal fun DrawScope.mark(color: Color, at: Float, alpha: Float) {
    val stroke = size.minDimension * RingStrokeFraction
    val radius = (size.minDimension - stroke) / 2f
    val half = stroke * (MarkLengthFraction - MarkThicknessFraction) / 2f
    val angle = Math.toRadians((-90f + at * 360f).toDouble())
    val along = Offset(cos(angle).toFloat(), sin(angle).toFloat())
    drawLine(
        color = color,
        start = center + along * (radius - half),
        end = center + along * (radius + half),
        strokeWidth = stroke * MarkThicknessFraction,
        cap = StrokeCap.Round,
        alpha = alpha,
    )
}

/** The whole circle the parts lie on. */
internal fun DrawScope.track(color: Color) = arc(color, 0f, 1f, StrokeCap.Butt)

/**
 * A part of the fill between two fractions of the way round, clockwise from the top, round at both
 * ends. One too short to be seen arriving is left out: all of it would be its two caps, a dot of
 * its colour standing for time that is not there.
 */
internal fun DrawScope.piece(color: Color, from: Float, to: Float) {
    if ((to - from) * 360f < MinimumPieceDegrees) return
    arc(color, from, to, StrokeCap.Round)
}

/**
 * A part that grows out of nothing from its fixed end at [to], as the goal ring's live arc does from
 * the top ([emerge] in GoalRing): an invisible line from that end's tip, two of line per one of arc.
 * Shorter than a stroke only the caps fit, a circle as wide as the line; then the caps are whole and
 * the straight part grows; from two strokes of line on it is the plain part.
 */
internal fun DrawScope.emergingPiece(color: Color, from: Float, to: Float) {
    val stroke = size.minDimension * RingStrokeFraction
    val radius = (size.minDimension - stroke) / 2f
    val circumference = 2f * PI.toFloat() * radius
    val line = 2f * (to - from) * circumference
    when {
        line <= 0f -> return
        line >= 2f * stroke -> arc(color, from, to, StrokeCap.Round)
        line > stroke -> arc(color, to - (line - stroke) / circumference, to, StrokeCap.Round)
        else -> {
            // Its back edge on the fixed end's tip, half a stroke past [to].
            val middle = to + (stroke - line) / 2f / circumference
            val angle = (-90f + middle * 360f) * PI.toFloat() / 180f
            drawCircle(color, line / 2f, center + Offset(cos(angle), sin(angle)) * radius)
        }
    }
}

private fun DrawScope.arc(color: Color, from: Float, to: Float, cap: StrokeCap) {
    val stroke = size.minDimension * RingStrokeFraction
    val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
    drawArc(
        color = color,
        startAngle = -90f + from * 360f,
        sweepAngle = (to - from) * 360f,
        useCenter = false,
        topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f),
        size = arcSize,
        style = Stroke(width = stroke, cap = cap),
    )
}

// The goal ring's least live arc.
private const val MinimumPieceDegrees = 0.5f

private val RangeChange = Motion.layout<Float>()

// The goal ring's fade between its fill and the hidden arcs.
private const val HideMs = Motion.LayoutMs

// The goal ring's hold of a reach.
private val CelebrationHoldMs = 1_400.milliseconds
