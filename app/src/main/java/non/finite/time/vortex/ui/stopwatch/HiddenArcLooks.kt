package non.finite.time.vortex.ui.stopwatch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.random.Random

// [hidden-arcs] The looks a hidden clock's goal ring can turn round its track, one picked at random
// per hide (see GoalRing). **This file is the whole catalogue**: a look is an object below and an
// entry in [HiddenArcLooks], and nothing in GoalRing names any of them. Adding one is writing its
// `draw`; removing one is deleting the object and its entry.

/**
 * All the looks the random pick chooses from. Order means nothing; the pick never repeats the look
 * that was just on, so there have to be at least two.
 */
internal val HiddenArcLooks: List<HiddenArcLook> = listOf(
    Dashes,
    Comets,
    Quiet,
    CounterWheels,
    LaneComets,
    Drift,
)

/** One way of drawing the hidden arcs. */
internal interface HiddenArcLook {
    /**
     * Called once when this look is picked for a hide, and whatever it returns is what gets drawn
     * for that appearance. A look that varies from one hide to the next rolls its variation here;
     * most have none and return themselves, which is the default.
     */
    fun begin(random: Random): HiddenArcLook = this

    /**
     * Draws this look on [ring]. [turn] is how far round it has got, in degrees clockwise, and is the
     * only thing that changes from frame to frame; a look turning the other way uses `-turn`.
     * [color] and [alpha] are the ring's to decide — the colour follows a reach's flash, the alpha is
     * the crossfade — so a look multiplies [alpha] rather than replacing it.
     */
    fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float)
}

/**
 * The band a look draws in: the goal ring's track, or a lane of it.
 *
 * A data class because the comets' cached gradient is keyed on it — a new ring size is a new gradient.
 */
internal data class HiddenRing(val centre: Offset, val radius: Float, val width: Float) {
    val topLeft: Offset get() = Offset(centre.x - radius, centre.y - radius)
    val arcSize: Size get() = Size(radius * 2f, radius * 2f)

    /**
     * The outer and inner halves of the band, each half as wide, so two things can run side by side
     * inside the track without ever crossing.
     */
    val outerLane: HiddenRing get() = copy(radius = radius + width / 4f, width = width / 2f)
    val innerLane: HiddenRing get() = copy(radius = radius - width / 4f, width = width / 2f)

    /** How far a round cap of [strokeWidth] reaches past an arc's end, in degrees round this ring. */
    fun capDegrees(strokeWidth: Float): Float =
        Math.toDegrees((strokeWidth / 2f / radius).toDouble()).toFloat()
}

// ---- The looks --------------------------------------------------------------------------------

/**
 * The track itself flowing: many small marks, thinner than the track and sitting inside it, so there
 * are no separate objects to read as spokes.
 */
private object Dashes : HiddenArcLook {
    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) =
        evenArcs(ring, turn, count = 24, fill = 0.45f, width = ring.width * 0.45f, color, alpha)
}

/**
 * The first version, turned down: half the track's width and half its colour, closer to a texture
 * on the track than to things standing on it.
 */
private object Quiet : HiddenArcLook {
    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) =
        evenArcs(ring, turn, count = 5, fill = 0.5f, width = ring.width * 0.5f, color, alpha * 0.5f)
}

/**
 * Three long comets, each clear at its tail and solid at its head, so the eye reads travel along the
 * track rather than a rigid thing rotating.
 */
private object Comets : HiddenArcLook {
    private val gradient = CometGradient(count = 3, fill = 0.8f, clockwise = true)

    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) =
        comets(ring, turn, gradient, color, alpha)
}

/**
 * The first version's wheel at full width, and a second one turning the other way over it. Same
 * colour, so where they cross they merge into one longer arc for a moment and come apart again.
 */
private object CounterWheels : HiddenArcLook {
    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) {
        evenArcs(ring, turn, count = 5, fill = 0.5f, width = ring.width, color, alpha)
        evenArcs(ring, -turn, count = 5, fill = 0.5f, width = ring.width, color, alpha)
    }
}

/**
 * Two comets in the outer half of the track, two in the inner half going the other way. The lanes
 * keep them from ever crossing, so they pass rather than collide.
 */
private object LaneComets : HiddenArcLook {
    private val outer = CometGradient(count = 2, fill = 0.8f, clockwise = true)
    private val inner = CometGradient(count = 2, fill = 0.8f, clockwise = false)

    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) {
        comets(ring.outerLane, turn, outer, color, alpha)
        comets(ring.innerLane, -turn, inner, color, alpha)
    }
}

/**
 * Four to six arcs at different speeds, so the faster ones catch the slower ones up, merge with them
 * for a while and pull away again — and up to two of them going the other way, meeting the rest head
 * on. How many, how fast, which way and where they start are rolled fresh at every hide, so no two
 * appearances collide the same way.
 *
 * Only the template: [begin] always hands back a [DriftRun], which is what is actually drawn.
 */
private object Drift : HiddenArcLook {
    override fun begin(random: Random): HiddenArcLook {
        val count = random.nextInt(from = 4, until = 7) // [hidden-arcs] was 3 until 6
        // [hidden-arcs] None, one or two reversed, equally likely. Which ones does not matter:
        // speeds and starting places are already random, so the first few are as good as any.
        val reversed = random.nextInt(from = 0, until = 3)
        return DriftRun(
            speeds = FloatArray(count) { index ->
                val speed = DriftSlowest + random.nextFloat() * (DriftFastest - DriftSlowest)
                if (index < reversed) -speed else speed
            },
            offsets = FloatArray(count) { random.nextFloat() * 360f },
        )
    }

    // Never reached: GoalRing draws what `begin` returned.
    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) = Unit
}

// Drift's speeds, as multiples of the ring's one-turn-a-minute: from two minutes a turn to twenty-four
// seconds. Wide enough that catching up happens within a glance or two, not once in a run, and that
// the arcs visibly differ rather than all seeming to crawl. [hidden-arcs] tuned on the phone through
// 2, 3.5 and 3 — with arcs coming the other way, meetings close at the two speeds added, so the top
// came back down once reversing arrived.
private const val DriftSlowest = 0.5f
private const val DriftFastest = 2.5f

// How long each drifting arc is, as seen.
private const val DriftArcDegrees = 30f

/** One appearance of [Drift]: its own count, speeds and starting places. */
private class DriftRun(private val speeds: FloatArray, private val offsets: FloatArray) : HiddenArcLook {
    override fun DrawScope.draw(ring: HiddenRing, turn: Float, color: Color, alpha: Float) {
        val cap = ring.capDegrees(ring.width)
        val style = Stroke(width = ring.width, cap = StrokeCap.Round)
        for (index in speeds.indices) {
            drawArc(
                color = color,
                startAngle = -90f + offsets[index] + turn * speeds[index] + cap,
                sweepAngle = (DriftArcDegrees - 2f * cap).coerceAtLeast(ArcFloorDegrees),
                useCenter = false,
                topLeft = ring.topLeft,
                size = ring.arcSize,
                style = style,
                alpha = alpha,
            )
        }
    }
}

// ---- Shared drawing -----------------------------------------------------------------------------

/**
 * Evenly spaced identical arcs, each owning a slot and filling [fill] of it *as seen*: shortened by
 * the round caps, which reach half a width past each end and would otherwise make every arc outgrow
 * its share.
 */
private fun DrawScope.evenArcs(
    ring: HiddenRing,
    turn: Float,
    count: Int,
    fill: Float,
    width: Float,
    color: Color,
    alpha: Float,
) {
    val slot = 360f / count
    val cap = ring.capDegrees(width)
    val style = Stroke(width = width, cap = StrokeCap.Round)
    repeat(count) { index ->
        drawArc(
            color = color,
            startAngle = -90f + turn + index * slot + cap,
            sweepAngle = (slot * fill - 2f * cap).coerceAtLeast(ArcFloorDegrees),
            useCenter = false,
            topLeft = ring.topLeft,
            size = ring.arcSize,
            style = style,
            alpha = alpha,
        )
    }
}

/**
 * Comets on [ring]. The gradient is laid out once, from three o'clock, and the whole drawing is turned
 * rather than the gradient rebuilt, so the colour stays pinned to each comet as it goes round.
 */
private fun DrawScope.comets(
    ring: HiddenRing,
    turn: Float,
    gradient: CometGradient,
    color: Color,
    alpha: Float,
) {
    val brush = gradient.brush(ring, color)
    val style = Stroke(width = ring.width, cap = StrokeCap.Round)
    rotate(degrees = -90f + turn, pivot = ring.centre) {
        repeat(gradient.count) { index ->
            drawArc(
                brush = brush,
                startAngle = gradient.startOf(index, ring),
                sweepAngle = gradient.lengthDegrees,
                useCenter = false,
                topLeft = ring.topLeft,
                size = ring.arcSize,
                style = style,
                alpha = alpha,
            )
        }
    }
}

/**
 * The sweep gradient behind a set of comets, built once and kept until the colour or the ring
 * changes — a reach's colour flash or a layout change, not every frame.
 *
 * Each comet is clear at its tail and solid at its head, and **which end is the head depends on the
 * direction it travels**: a comet going the other way with the same gradient would go tail first. The
 * solid stretch runs a cap past the head so the rounded nose is solid too; the tail's cap falls where
 * the gradient is already clear. Every step back to clear sits a hair after the solid stop rather
 * than on it, because a sweep gradient's stops have to increase.
 *
 * The comets start a cap and a degree past three o'clock rather than on it, so a head reaching back
 * past its start never needs a stop below zero.
 */
private class CometGradient(val count: Int, fill: Float, private val clockwise: Boolean) {
    private val slot = 360f / count
    val lengthDegrees = slot * fill

    private var color = Color.Unspecified
    private var ring: HiddenRing? = null
    private var cached: Brush? = null

    fun startOf(index: Int, ring: HiddenRing): Float = ring.capDegrees(ring.width) + 1f + index * slot

    fun brush(ring: HiddenRing, color: Color): Brush {
        val hit = cached
        if (hit != null && color == this.color && ring == this.ring) return hit

        val cap = ring.capDegrees(ring.width)
        val clear = color.copy(alpha = 0f)
        val stops = buildList {
            repeat(count) { index ->
                val start = startOf(index, ring)
                val end = start + lengthDegrees
                if (clockwise) {
                    add(start to clear)
                    add(end to color)
                    add(end + cap to color)
                    add(end + cap + StopGapDegrees to clear)
                } else {
                    add(start - cap - StopGapDegrees to clear)
                    add(start - cap to color)
                    add(start to color)
                    add(end to clear)
                }
            }
        }.map { (degrees, stopColor) -> degrees / 360f to stopColor }.toTypedArray()

        return Brush.sweepGradient(*stops, center = ring.centre).also {
            cached = it
            this.color = color
            this.ring = ring
        }
    }
}

// The hair between a solid stop and the clear one after it: small enough to read as a hard edge.
private const val StopGapDegrees = 0.05f
