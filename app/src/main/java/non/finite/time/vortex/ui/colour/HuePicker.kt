package non.finite.time.vortex.ui.colour

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.materialkolor.hct.Hct
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// [picker] PLAN §18.1 step 3b: the custom colour, made on a ring of hues in a popup by the strip.

/**
 * **Only the hue.** Material's default scheme style fixes how colourful a scheme is and takes nothing
 * from the seed but its hue: seeds of one hue at colourfulness 10, 30, 60 and 90 gave identical schemes
 * (probed 2026-10-12). So the picker is a ring rather than a wheel — distance from the centre would be
 * a control that did nothing — and a seed is made at a fixed colourfulness and lightness.
 */
internal fun seedForHue(hue: Float): Int = Hct.from(hue.toDouble(), SeedChroma, SeedTone).toInt()

internal fun hueOf(argb: Int): Float = Hct.fromInt(argb).hue.toFloat()

/**
 * What a hue becomes as a scheme's `primary`, so the ring shows what the timer will actually wear:
 * Material's default style puts primary at colourfulness 36, lightness 80 on dark and 40 on light.
 */
private fun primaryForHue(hue: Float, dark: Boolean): Color =
    Color(Hct.from(hue.toDouble(), 36.0, if (dark) 80.0 else 40.0).toInt())

/**
 * The popup with the ring and a Reset, anchored to the custom swatch it opens from (§18.1, the user's
 * design): under it in portrait, to its left beside the vertical strip in landscape. **No scrim** —
 * the page behind is what is being recoloured, and a dimmed page is a page you cannot judge.
 *
 * **Recolours live** while the ring is dragged, without an Apply (the user's call: Apply only if live
 * proves too expensive). The thumb follows every frame; the timer itself is set at most every
 * [PageUpdateMs], the colour animation gliding between, and always to the last hue touched. A tap
 * outside, or the strip being put away, closes it with the colour as it stands.
 */
@Composable
internal fun HuePopup(
    timer: TimerColour,
    defaultPrimary: Color,
    vertical: Boolean,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val gap = with(density) { PopupGap.roundToPx() }
    val position = remember(vertical, gap) { BesideAnchor(vertical, gap) }
    val dark = isSystemInDarkTheme()

    val current by rememberUpdatedState(timer)
    // The hue under the finger while dragging, null otherwise; the thumb shows it, or the timer's own.
    var dragged by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { dragged }.filterNotNull().conflate().collect { hue ->
            current.onMake(seedForHue(hue))
            delay(PageUpdateMs)
        }
    }
    val shownHue = dragged ?: current.colour?.let(::hueOf)
    val defaultHue = remember(defaultPrimary) { hueOf(defaultPrimary.toArgb()) }

    // Grows out of the swatch rather than appearing: from its top edge in portrait (the popup is
    // below), from its right edge in landscape (the popup is to the left).
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }

    // **Not focusable**, so a touch outside goes on to whatever it landed on as well as closing the
    // popup: tapping another colour in the strip picks it, rather than only dismissing (the user's
    // call, 2026-10-13). Back is handled by the slot that opened it, since a popup that does not take
    // focus does not take Back either.
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
    ) {
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn(tween(PopupMs)) + scaleIn(
                tween(PopupMs, easing = FastOutSlowInEasing),
                initialScale = 0.85f,
                transformOrigin = when {
                    vertical -> TransformOrigin(1f, 0.5f)
                    position.above -> TransformOrigin(0.5f, 1f)
                    else -> TransformOrigin(0.5f, 0f)
                },
            ),
        ) {
            // **The tinted grey of the timer's own scheme, even under pure black** (the user's call,
            // 2026-10-13): pure black flattens every surface to black, and a black card on black needed
            // an outline to be seen at all, which looked foreign to the rest of the app. The scheme
            // before flattening has a container colour that separates by tone alone, the Material way.
            val card = timerColorSchemeTarget(seed = current.colour, pureBackground = false)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = card.surfaceContainerHigh,
                contentColor = card.onSurface,
                shadowElevation = 6.dp,
            ) {
                // As wide as the ring and no wider: a popup offers its content the whole window, so a
                // row filling "the width" filled the screen.
                Column(
                    modifier = Modifier.padding(16.dp).width(RingSize),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HueRing(
                        hue = shownHue,
                        defaultHue = defaultHue,
                        dark = dark,
                        onHue = { dragged = it },
                        onRelease = { dragged = null },
                    )
                    // A pill at the right, and **the picker stays open** (the user's call): resetting is
                    // one more thing to try, and the ring is still there to try something else after.
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        FilledTonalButton(onClick = { current.onSet(null) }) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_reset))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The ring of hues. Angle is the hue — 0° at three o'clock, clockwise — and **anywhere in the square
 * answers by its angle**, not just the band itself, so the ring is easy to catch with a thumb.
 *
 * Two marks on it (§18.1): the thumb, in the colour the timer wears or is about to, and a small ringed
 * dot where the default (wallpaper) colour sits, so "back to the default" has a place to aim at.
 */
@Composable
private fun HueRing(
    hue: Float?,
    defaultHue: Float,
    dark: Boolean,
    onHue: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    val stops = remember(dark) { (0..RingStops).map { primaryForHue(it * 360f / RingStops, dark) } }
    val outline = MaterialTheme.colorScheme.outline
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val description = stringResource(R.string.colour_hue)

    Canvas(
        modifier = Modifier
            .size(RingSize)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                fun hueAt(at: Offset): Float {
                    val angle = Math.toDegrees(atan2((at.y - size.height / 2f).toDouble(), (at.x - size.width / 2f).toDouble()))
                    return ((angle + 360.0) % 360.0).toFloat()
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    onHue(hueAt(down.position))
                    drag(down.id) { change ->
                        change.consume()
                        onHue(hueAt(change.position))
                    }
                    onRelease()
                }
            },
    ) {
        val band = RingBand.toPx()
        val radius = size.minDimension / 2f - band / 2f - ThumbOverhang.toPx()
        drawCircle(brush = Brush.sweepGradient(stops, center), radius = radius, style = Stroke(band))

        fun at(h: Float) = center + Offset(
            (radius * cos(Math.toRadians(h.toDouble()))).toFloat(),
            (radius * sin(Math.toRadians(h.toDouble()))).toFloat(),
        )

        // The default's place: a hollow dot, quieter than the thumb.
        drawCircle(surface, radius = band * 0.32f, center = at(defaultHue))
        drawCircle(outline, radius = band * 0.32f, center = at(defaultHue), style = Stroke(2.dp.toPx()))

        if (hue != null) {
            val fill = primaryForHue(hue, dark)
            val edge = if (fill.luminance() > 0.4f) Color.Black else Color.White
            drawCircle(fill, radius = band * 0.75f, center = at(hue))
            drawCircle(edge, radius = band * 0.75f, center = at(hue), style = Stroke(3.dp.toPx()))
        }
    }
}

/**
 * Puts the popup beside the swatch it came from and keeps it on screen: centred under it in
 * portrait, centred to its left in landscape, where the strip runs down the right-hand side.
 */
internal class BesideAnchor(private val vertical: Boolean, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val w = popupContentSize.width
        val h = popupContentSize.height
        return if (vertical) {
            IntOffset(
                (anchorBounds.left - gap - w).coerceAtLeast(0),
                (anchorBounds.center.y - h / 2).coerceIn(0, (windowSize.height - h).coerceAtLeast(0)),
            )
        } else {
            // Above when there is no room below: a strip low on the screen (the ring preview's).
            above = anchorBounds.bottom + gap + h > windowSize.height && anchorBounds.top - gap - h >= 0
            IntOffset(
                (anchorBounds.center.x - w / 2).coerceIn(0, (windowSize.width - w).coerceAtLeast(0)),
                if (above) anchorBounds.top - gap - h else anchorBounds.bottom + gap,
            )
        }
    }

    /** Whether the popup went above its swatch rather than below, so it grows from that edge. */
    var above by mutableStateOf(false)
        private set
}

// The seed's own colourfulness and lightness: irrelevant to the scheme (see seedForHue), so any
// mid value that keeps the hue well defined.
private const val SeedChroma = 48.0
private const val SeedTone = 50.0

/** How often a drag may recolour the page; the colour animation glides between (PLAN §18.1, EQ). */
private const val PageUpdateMs = 120L

private const val RingStops = 36
internal const val PopupMs = 200
private val RingSize = 208.dp
private val RingBand = 28.dp
private val ThumbOverhang = 6.dp
internal val PopupGap = 8.dp
