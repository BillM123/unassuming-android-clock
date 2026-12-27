package non.finite.time.vortex.ui.overview

import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The grey track of a CircularWavyProgressIndicator given `trackColor = Color.Transparent`, drawn in
 * its place. Material's runs out as a full-size dot that vanishes in one frame; this one's dot shrinks
 * to nothing, as the View-system indicator's does. Uses Material's default strokes and gap.
 */
@Composable
fun Modifier.ringTrack(progress: () -> Float, colour: Color): Modifier {
    val indicator = WavyProgressIndicatorDefaults.circularIndicatorStroke
    val track = WavyProgressIndicatorDefaults.circularTrackStroke
    val gap = with(LocalDensity.current) { WavyProgressIndicatorDefaults.CircularIndicatorTrackGapSize.toPx() }
    return drawBehind { drawRingTrack(progress().coerceIn(0f, 1f), colour, indicator, track, gap) }
}

/**
 * A fill's start, as the track's end: Material draws the shortest fill as a full-size dot at once, so a
 * fill setting out from nothing popped in. While it is shorter than the dot, Material is handed nothing
 * and a dot grows here instead; past that, the rest of the ring is shared out so a full fill is full.
 */
class RingFill internal constructor(internal val stroke: Float) {
    /** The ring's length, as last drawn. */
    internal var length = 0f

    /** [progress] as Material is to draw it. */
    fun material(progress: Float): Float {
        if (length <= stroke) return progress
        val lead = stroke / length
        return ((progress - lead) / (1f - lead)).coerceIn(0f, 1f)
    }
}

@Composable
fun rememberRingFill(): RingFill {
    val stroke = WavyProgressIndicatorDefaults.circularIndicatorStroke.width
    return remember(stroke) { RingFill(stroke) }
}

/** Draws [fill]'s growing dot over the indicator, at 12 o'clock where Material's first dot appears. */
fun Modifier.ringFillStart(fill: RingFill, progress: () -> Float, colour: () -> Color): Modifier = drawWithContent {
    val radius = (size.minDimension - fill.stroke) / 2
    // Before the indicator draws, which reads it through its progress.
    fill.length = 2 * PI.toFloat() * radius
    drawContent()
    val reach = progress().coerceIn(0f, 1f) * fill.length
    if (reach > 0f && reach < fill.stroke) drawCircle(colour(), reach / 2, center - Offset(0f, radius))
}

// Material's geometry (CircularWavyProgressModifiers.updateDrawPaths): from 12 o'clock, clockwise,
// on the ring the indicator's own stroke sets, kept clear of the fill by its caps and the gap.
private fun DrawScope.drawRingTrack(progress: Float, colour: Color, indicator: Stroke, track: Stroke, gap: Float) {
    if (colour.alpha == 0f) return
    val radius = (size.minDimension - indicator.width) / 2
    val length = 2 * PI.toFloat() * radius
    val reach = progress * length
    val cap = max(indicator.width, track.width) / 2
    val spacing = 2 * min(reach, cap) + min(reach, gap)
    val start = reach + spacing
    val end = length - spacing
    // Between the two caps' centres. Below zero Material draws nothing; here the dot shrinks from its
    // leading edge, its far edge staying put, until it is gone.
    val span = end - start
    if (span <= -track.width) return
    val degreesPerPx = 360f / length
    if (span > 0f) {
        drawArc(
            colour,
            startAngle = -90f + start * degreesPerPx,
            sweepAngle = span * degreesPerPx,
            useCenter = false,
            topLeft = center - Offset(radius, radius),
            size = Size(radius * 2, radius * 2),
            style = track,
        )
    } else {
        val angle = (-90f + (start + end) / 2 * degreesPerPx) * PI.toFloat() / 180f
        drawCircle(colour, (span + track.width) / 2, center + Offset(cos(angle), sin(angle)) * radius)
    }
}
