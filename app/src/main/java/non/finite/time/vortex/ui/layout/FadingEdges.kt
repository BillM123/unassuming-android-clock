package non.finite.time.vortex.ui.layout

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dissolves the start and/or end edge of something cut off, so it reads as continuing past its bounds
 * rather than simply ending — the app's one way of saying "there is more, out of sight". The laps, the
 * goals, the colour strip and the corner's tiles all say it this way. [flip3]
 *
 * [startAlpha] and [endAlpha] (top and bottom when [vertical], left and right otherwise) run 0 (no
 * fade, nothing beyond this edge) to 1 (full fade). Read in the draw phase, so a value that moves every
 * frame redraws without recomposing.
 *
 * Works by drawing a gradient over the content with [BlendMode.DstIn], which multiplies the existing
 * pixels by the gradient's alpha — so a transparent gradient stop erases content and an opaque one
 * leaves it. That requires [CompositingStrategy.Offscreen]: without its own layer the blend would
 * apply against everything already painted underneath, punching a hole through the background
 * instead of fading the content.
 */
internal fun Modifier.fadingEdges(
    startAlpha: () -> Float,
    endAlpha: () -> Float,
    vertical: Boolean = true,
    fade: Dp = EdgeFade,
): Modifier = this
    // Offscreen only while an edge is fading: the offscreen buffer is the layer's own size, so it cuts
    // off anything drawn past the bounds — a swatch arriving from above the strip, say.
    .graphicsLayer {
        compositingStrategy = if (startAlpha() > 0f || endAlpha() > 0f) {
            CompositingStrategy.Offscreen
        } else {
            CompositingStrategy.Auto
        }
    }
    .drawWithContent {
        drawContent()
        val band = fade.toPx()
        val length = if (vertical) size.height else size.width
        val start = startAlpha()
        val end = endAlpha()

        fun gradient(colors: List<Color>, from: Float, to: Float) =
            if (vertical) Brush.verticalGradient(colors, from, to) else Brush.horizontalGradient(colors, from, to)

        if (start > 0f) {
            drawRect(
                // Interpolating the *stop* rather than the layer's alpha keeps the un-faded part at
                // full opacity while the edge grows in.
                brush = gradient(listOf(Color.Black.copy(alpha = 1f - start), Color.Black), 0f, band),
                blendMode = BlendMode.DstIn,
            )
        }
        if (end > 0f) {
            drawRect(
                brush = gradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - end)), length - band, length),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** The same, for values that only change with composition. */
internal fun Modifier.fadingEdges(
    startAlpha: Float,
    endAlpha: Float,
    vertical: Boolean = true,
    fade: Dp = EdgeFade,
): Modifier = fadingEdges({ startAlpha }, { endAlpha }, vertical, fade)

internal val EdgeFade = 32.dp
