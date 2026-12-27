package non.finite.time.vortex.ui.alarm

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer

/**
 * An alarm group's mark (PLAN §22): two loops hooked through each other, the left over the right at
 * the top and under it at the bottom. Drawn rather than an icon, as [SetArrows] is, for the crossings.
 */
@Composable
internal fun HookedLoops(tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind { drawLoops(tint) },
    )
}

private fun DrawScope.drawLoops(tint: Color) {
    val unit = size.width / 24f
    val stroke = 1.75f * unit
    // Two loops 13 by 10, overlapping by 4: their round ends cross at (12, 8) and (12, 16).
    fun loop(left: Float) = Path().apply {
        addRoundRect(RoundRect(Rect(left * unit, 7f * unit, (left + 13f) * unit, 17f * unit), CornerRadius(5f * unit)))
    }
    // The stretch of one loop's round end round where it crosses the other, by its angle there.
    fun crossing(centreX: Float, atDegrees: Float) = Path().apply {
        arcTo(Rect((centreX - 5f) * unit, 7f * unit, (centreX + 5f) * unit, 17f * unit), atDegrees - CrossingSweep / 2f, CrossingSweep, true)
    }
    // Butt-ended, so clearing round a crossing leaves the strand it lies along whole past its ends.
    val clear = Stroke(stroke * 2.2f, cap = StrokeCap.Butt)
    val line = Stroke(stroke, cap = StrokeCap.Round)
    val leftOver = crossing(9f, -53.13f)
    val rightOver = crossing(15f, 126.87f)

    drawPath(loop(1f), tint, style = line)
    drawPath(rightOver, Color.Black, style = clear, blendMode = BlendMode.DstOut)
    drawPath(loop(10f), tint, style = line)
    drawPath(leftOver, Color.Black, style = clear, blendMode = BlendMode.DstOut)
    drawPath(leftOver, tint, style = line)
}

private const val CrossingSweep = 40f
