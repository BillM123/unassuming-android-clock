package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import non.finite.time.vortex.R
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.layout.FrameLoop
import non.finite.time.vortex.ui.theme.Motion
import kotlin.math.PI
import kotlin.math.sin

/** How long a ring has been going, read as often as it is drawn. */
internal fun interface RingClock {
    fun sinceMs(): Long
}

/** A preview's ring clock: it runs from when the preview opened, and can be held and moved. */
@Stable
internal class ScrubClock(private val timeSource: TimeSource, startedAtWallMs: Long) : RingClock {
    private var startedAt by mutableLongStateOf(startedAtWallMs)
    private var heldMs by mutableStateOf<Long?>(null)

    val isHeld: Boolean get() = heldMs != null

    override fun sinceMs(): Long = heldMs ?: (timeSource.wallClockMs() - startedAt).coerceAtLeast(0L)

    fun hold(ms: Long) {
        heldMs = ms
    }

    /** It plays on from where it was held. */
    fun release() {
        heldMs?.let { startedAt = timeSource.wallClockMs() - it }
        heldMs = null
    }

    fun jumpTo(ms: Long) {
        startedAt = timeSource.wallClockMs() - ms
    }
}

/**
 * Where the preview is in the ring's build, and the way to move it: a squiggle up to a head that turns
 * along it, a faint line after. Held, the head rounds into a circle on a calmed line and follows the
 * finger; let go, the ring plays on from there.
 *
 * The head's four lobes and the wave keep one beat — a lobe passes as a wavelength does — so the two
 * read as one mechanism. Both run on the frame clock through a hold, so the lobes come back in step.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RingScrubBar(clock: ScrubClock, buildMs: Long, modifier: Modifier = Modifier) {
    var frameMs by remember { mutableLongStateOf(0L) }
    FrameLoop { frameMs = it }
    val held = clock.isHeld
    val round by animateFloatAsState(if (held) 1f else 0f, Motion.small(), label = "scrubHead")
    val swing by animateFloatAsState(if (held) 0f else 1f, Motion.small(), label = "scrubWave")
    val morph = remember { Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Circle) }
    val head = remember { Path() }
    val wave = remember { Path() }
    val fill = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val label = stringResource(R.string.ring_scrub_description)
    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = label
                setProgress { clock.jumpTo((it.coerceIn(0f, 1f) * buildMs).toLong()); true }
            }
            .pointerInput(clock, buildMs) {
                val inset = HeadSize.toPx() / 2f
                fun msAt(x: Float) = (((x - inset) / (size.width - 2f * inset)).coerceIn(0f, 1f) * buildMs).toLong()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    clock.hold(msAt(down.position.x))
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            clock.hold(msAt(change.position.x))
                            change.consume()
                        }
                    } finally {
                        clock.release()
                    }
                }
            },
    ) {
        val now = frameMs
        val radius = HeadSize.toPx() / 2f
        val gap = HeadGap.toPx()
        val stroke = StrokeWidth.toPx()
        val start = radius
        val end = size.width - radius
        val mid = size.height / 2f
        val fraction = (clock.sinceMs() / buildMs.toFloat()).coerceIn(0f, 1f)
        val headX = start + (end - start) * fraction

        val fillEnd = headX - radius - gap
        if (fillEnd > start) {
            val wavelength = Wavelength.toPx()
            val amplitude = Amplitude.toPx() * swing
            // sin(kx − ωt): the wave runs towards the head.
            val phase = 2f * PI.toFloat() * (now % WaveMs) / WaveMs
            wave.rewind()
            var x = start
            while (true) {
                // Calm where it begins, so the end does not bob.
                val ease = ((x - start) / (wavelength / 2f)).coerceIn(0f, 1f)
                val y = mid + amplitude * ease * sin(2f * PI.toFloat() * (x - start) / wavelength - phase)
                if (x == start) wave.moveTo(x, y) else wave.lineTo(x, y)
                if (x >= fillEnd) break
                x = minOf(x + 2f, fillEnd)
            }
            drawPath(wave, fill, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
        val trackStart = headX + radius + gap
        if (trackStart < end) {
            drawLine(track, Offset(trackStart, mid), Offset(end, mid), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        morph.toPath(round, head)
        val turn = 360f * (now % TurnMs) / TurnMs
        withTransform({
            translate(headX - radius, mid - radius)
            rotate(turn, pivot = Offset(radius, radius))
            scale(2f * radius, 2f * radius, pivot = Offset.Zero)
        }) {
            drawPath(head, fill)
        }
    }
}

private val HeadSize = 26.dp
private val HeadGap = 4.dp
private val StrokeWidth = 4.dp
private val Wavelength = 36.dp
private val Amplitude = 3.dp
/** One turn of the head. A lobe passes each quarter, with a wavelength: one beat for both. */
internal const val TurnMs = 4_500L
internal const val WaveMs = TurnMs / 4
