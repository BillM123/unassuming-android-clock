package non.finite.time.vortex.ui.alarm

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import non.finite.time.vortex.ui.layout.FrameLoop
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import non.finite.time.vortex.R
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.stopwatch.RingStrokeFraction
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The looks a ringing alarm's ring can wear. **This file is the whole
// catalogue**, as HiddenArcLooks is the hidden clock's: a look is an object below and an entry in
// [RingLooks], and nothing outside names any of them but the default.

/** Every look, in the order a picker would offer them. Each rolls its own variation in `begin`. */
internal val RingLooks: List<RingLook> =
    listOf(
        NoRing, Breathing, Filling(fromDeg = 0f), Spaghetti(emptyList()),
        Squiggles((0 until Squiggles.Count).toList()),
        Clouds(seed = 0, order = (0 until Clouds.Birds).toList(), beats = List(Clouds.Birds) { 0f }),
    )

/** No ring round the time at all: the time and the background alone. */
internal val NoRingLook: RingLook get() = NoRing

/** The calmest, for an alarm that has not chosen. */
internal val DefaultRingLook: RingLook = Breathing

/** The stored choice that is a new pick from [RingLooks] on every ring. */
internal const val SurpriseRingLook = "surprise"

/** What a stored choice draws as: a key no build knows any more is the default, not an error. */
internal fun ringLookFor(key: String?, random: Random): RingLook = when (key) {
    null -> DefaultRingLook
    // A surprise is always a ring: none at all is a choice, not a surprise.
    SurpriseRingLook -> (RingLooks - NoRing).random(random)
    else -> RingLooks.firstOrNull { it.key == key } ?: DefaultRingLook
}

/** One way of drawing the ring while an alarm rings. */
internal interface RingLook {
    /** Stored by this, so changing one is a migration; never shown. */
    val key: String

    /** What a screen reader calls it in the picker. */
    @get:StringRes val labelRes: Int

    /** A look that varies from one ring to the next rolls its variation here. */
    fun begin(random: Random): RingLook = this

    /**
     * [since]: how long it has been ringing. [buildMs]: how long until it gives up, which a look that
     * builds up reaches its end at. [moving] false with animations removed: then nothing may turn or
     * pulse, though a look may still change with [since].
     */
    fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color)
}

/** Where a look draws: the circle round the time, and its stroke. */
internal data class RingBand(val centre: Offset, val radius: Float, val width: Float)

/**
 * A ring look, drawn round a ringing alarm's time. Wall time since [startedAtWallMs], as the ring is,
 * read only while drawing; paced by the frame clock, so it moves while drawn and stops when not.
 */
@Composable
internal fun RingLookDisplay(
    look: RingLook,
    startedAtWallMs: Long,
    timeSource: TimeSource,
    buildMs: Long,
    modifier: Modifier = Modifier,
    /** A preview's: it starts over every [buildMs], so a picker shows the whole of a look. */
    looping: Boolean = false,
    /** Thicker for a preview, which is small. */
    strokeFraction: Float = RingStrokeFraction,
    /** How long it has been ringing, where that is not simply since [startedAtWallMs]. */
    elapsedMs: (() -> Long)? = null,
) {
    val begun = remember(look, startedAtWallMs) { look.begin(Random(startedAtWallMs)) }
    var nowMs by remember { mutableLongStateOf(timeSource.wallClockMs()) }
    FrameLoop { nowMs = timeSource.wallClockMs() }
    var still by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = coroutineContext[MotionDurationScale]
        snapshotFlow { (scale?.scaleFactor ?: 1f) == 0f }.collect { still = it }
    }
    val colour = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * strokeFraction
        val ring = RingBand(
            centre = Offset(size.width / 2f, size.height / 2f),
            // Room outside the line for the waves.
            radius = (size.minDimension - stroke * 4f) / 2f,
            width = stroke,
        )
        // nowMs is read either way: it is what redraws this every frame.
        val now = nowMs
        val since = (elapsedMs?.invoke() ?: (now - startedAtWallMs)).coerceAtLeast(0L).let { if (looping) it % buildMs else it }
        with(begun) { draw(ring, since, buildMs, moving = !still, colour, track) }
    }
}

// ---- The looks --------------------------------------------------------------------------------

private object NoRing : RingLook {
    override val key = "none"
    override val labelRes = R.string.ring_look_none
    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) = Unit
}

/** The countdown's at zero: the track and the whole ring over it, breathing. The calmest. */
private object Breathing : RingLook {
    override val key = "breathing"
    override val labelRes = R.string.ring_look_breathing

    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) {
        drawCircle(track, ring.radius, ring.centre, style = Stroke(ring.width))
        val breath = if (moving) (1f - cos(2f * PI.toFloat() * since / BreathMs)) / 2f else 1f
        drawCircle(colour, ring.radius, ring.centre, alpha = BreathFloor + (1f - BreathFloor) * breath, style = Stroke(ring.width))
    }

    // The countdown ring's ringing breath (GoalRing), so the two alarms breathe alike.
    private const val BreathMs = 3_000f
    private const val BreathFloor = 0.40f
}

/**
 * One wavy arc, grown in from a point and turning, lengthening until it closes the ring as the alarm
 * gives up: how far the ringing has got, as a goal ring says how far a run has.
 */
private class Filling(private val fromDeg: Float) : RingLook {
    override val key = Key
    override val labelRes = R.string.ring_look_filling

    override fun begin(random: Random): RingLook = Filling(random.nextFloat() * 360f)

    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) {
        val seconds = if (moving) since / 1_000f else 0f
        val grown = FastOutSlowInEasing.transform((since / GrowMs.toFloat()).coerceIn(0f, 1f))
        val filled = (since.toFloat() / buildMs).coerceIn(0f, 1f)
        val sweep = (MinSweepDeg + (360f - MinSweepDeg) * filled) * grown
        val mid = fromDeg + TurnDegPerS * seconds
        drawWavyArc(
            ring, mid - sweep / 2f, sweep,
            waves = 12f, phase = 4f * seconds, amplitude = 0.7f,
            // Closed, it is a whole wavy ring: no ends left to calm.
            tapered = filled < 1f,
            colour = colour, width = ring.width,
        )
    }

    private companion object {
        const val Key = "filling"
        private const val MinSweepDeg = 24f
        private const val TurnDegPerS = 40f
    }
}

/**
 * Wavy arcs that gather, each wilder than the last, until the ring is chaos as it gives up. The first
 * has the ring alone for a while; the rest crowd in late.
 */
private class Spaghetti(private val arcs: List<Strand>) : RingLook {
    override val key = Key
    override val labelRes = R.string.ring_look_spaghetti

    override fun begin(random: Random): RingLook = Spaghetti(strands(random))

    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) {
        val seconds = if (moving) since / 1_000f else 0f
        arcs.forEachIndexed { index, arc ->
            // The first at once; the rest between [AloneFor] of the way and the end.
            val arrives = if (index == 0) 0L else {
                (buildMs * (AloneFor + (1f - AloneFor) * (index - 1) / (arcs.size - 2f))).toLong()
            }
            val grown = FastOutSlowInEasing.transform(((since - arrives) / GrowMs.toFloat()).coerceIn(0f, 1f))
            if (grown <= 0f) return@forEachIndexed
            val sweep = arc.sweepDeg * grown
            drawWavyArc(
                ring.copy(radius = ring.radius + arc.offset * ring.width),
                arc.startDeg + arc.turnDegPerS * seconds - sweep / 2f, sweep,
                waves = arc.waves, phase = arc.rollPerS * seconds, amplitude = arc.amplitude,
                tapered = true,
                colour = colour.copy(alpha = (0.55f + 0.45f * grown) * arc.alpha),
                width = ring.width * arc.width,
            )
        }
    }

    class Strand(
        val startDeg: Float,
        val sweepDeg: Float,
        val turnDegPerS: Float,
        val waves: Float,
        val rollPerS: Float,
        val amplitude: Float,
        /** Off the ring's line, in strokes, so the later strands do not lie on the earlier ones. */
        val offset: Float,
        val width: Float,
        val alpha: Float,
    )

    private companion object {
        const val Key = "spaghetti"
        private const val Count = 9
        private const val AloneFor = 0.4f

        /** The first calm and tidy, each after it a little wilder, alternate ones the other way round. */
        fun strands(random: Random): List<Strand> = List(Count) { index ->
            val wild = index / (Count - 1f)
            val way = if (index % 2 == 0) 1f else -1f
            Strand(
                startDeg = random.nextFloat() * 360f,
                sweepDeg = 80f + random.nextFloat() * 140f,
                turnDegPerS = way * (20f + wild * 70f + random.nextFloat() * 20f),
                waves = (8 + random.nextInt(0, 6 + (wild * 10).toInt())).toFloat(),
                rollPerS = way * (2f + wild * 6f),
                amplitude = 0.6f + wild * 0.9f,
                offset = if (index == 0) 0f else (random.nextFloat() - 0.5f) * 2.4f * wild,
                width = 1f - wild * 0.35f,
                alpha = 1f - wild * 0.3f,
            )
        }
    }
}

/**
 * Squiggles in even slots round the ring, all alike, coming one at a time in an order of their own
 * each ring, until the ring is whole a while before it gives up. **Each is pushed out of the start of
 * its slot** rather than drawn in place: its body passes through that point, head first, so it reads
 * as one squiggle coming out, not a line being traced. With animations removed, plain arcs.
 */
private class Squiggles(private val order: List<Int>) : RingLook {
    override val key = Key
    override val labelRes = R.string.ring_look_squiggles

    override fun begin(random: Random): RingLook = Squiggles((0 until Count).shuffled(random))

    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) {
        val seconds = if (moving) since / 1_000f else 0f
        val slotDeg = 360f / Count
        val bodyDeg = slotDeg * (1f - GapFraction)
        // Out at the pace the ring turns, head moving the same before and after: as long as the ring
        // takes to turn one squiggle's length. Counted on the real clock, so it still comes out stilled.
        val emergeMs = bodyDeg / TurnDegPerS * 1_000f
        // Evenly through the build, the last fully out at [BuiltBy] of it.
        val lastArrives = (buildMs * BuiltBy - emergeMs).coerceAtLeast(0f)
        order.forEachIndexed { turn, slot ->
            val arrives = lastArrives * turn / (Count - 1f)
            val out = ((since - arrives) / emergeMs).coerceIn(0f, 1f)
            if (out <= 0f) return@forEachIndexed
            drawPushedOut(
                ring,
                // Every head turns with the ring, the first slot's from twelve. The tail stays where
                // the squiggle came in until the whole of it is out.
                headDeg = -90f + slot * slotDeg + bodyDeg / 2f + TurnDegPerS * seconds,
                bodyDeg = bodyDeg,
                outDeg = bodyDeg * out,
                cycles = Cycles,
                // Filling's roll. Against a fast turn it read as waves sliding past, so the turn is slow.
                phase = RollPerS * seconds,
                amplitude = if (moving) Amplitude else 0f,
                colour = colour,
                // Thinner than the ring's line, so a wave is not swallowed by its own width.
                width = ring.width * WidthFraction,
            )
        }
    }

    companion object {
        const val Count = 6
        private const val Key = "squiggles"
        /** Of each slot, the gap between one squiggle and the next: as long as a squiggle. */
        private const val GapFraction = 0.5f
        private const val BuiltBy = 0.75f
        private const val Cycles = 1.5f
        private const val TurnDegPerS = 14f
        private const val RollPerS = 4f
        private const val Amplitude = 0.8f
        private const val WidthFraction = 0.6f
    }
}

/**
 * Clouds drifting round the ring, each coming and going on its own, and birds joining them one at a
 * time as Squiggles' squiggles do, staying until the flock is whole a while before it gives up. The
 * birds turn faster than any cloud, which is what puts them in front.
 *
 * Nothing is remembered between frames: each cloud is rolled from the ring's seed and which one it is
 * in its lane, so where the sky is follows from [since] alone.
 */
private class Clouds(private val seed: Int, private val order: List<Int>, private val beats: List<Float>) : RingLook {
    override val key = Key
    override val labelRes = R.string.ring_look_clouds

    override fun begin(random: Random): RingLook =
        Clouds(random.nextInt(), (0 until Birds).shuffled(random), List(Birds) { random.nextFloat() })

    override fun DrawScope.draw(ring: RingBand, since: Long, buildMs: Long, moving: Boolean, colour: Color, track: Color) {
        val seconds = if (moving) since / 1_000f else 0f
        val cloudColour = lerp(track, colour, CloudStrength)
        repeat(Lanes) { lane -> drawLaneCloud(ring, lane, since, seconds, cloudColour) }

        // Squiggles' arrival, with a standing wave for the roll: wings rather than a wave going by.
        val slotDeg = 360f / Birds
        val bodyDeg = slotDeg * (1f - BirdGap)
        val emergeMs = bodyDeg / BirdTurnDegPerS * 1_000f
        val lastArrives = (buildMs * BuiltBy - emergeMs).coerceAtLeast(0f)
        order.forEachIndexed { turn, slot ->
            val arrives = lastArrives * turn / (Birds - 1f)
            val out = ((since - arrives) / emergeMs).coerceIn(0f, 1f)
            if (out <= 0f) return@forEachIndexed
            // Each on a beat of its own, or the flock flaps as one machine. Stilled, wings held up.
            val beat = if (moving) cos(2f * PI.toFloat() * (seconds / FlapS + beats[slot])) else 1f
            drawPushedOut(
                ring,
                headDeg = -90f + slot * slotDeg + bodyDeg / 2f + BirdTurnDegPerS * seconds,
                bodyDeg = bodyDeg,
                outDeg = bodyDeg * out,
                // One and a half: symmetric, two wings, the tips just past turning back in.
                cycles = 1.5f,
                phase = 0f,
                amplitude = BirdAmplitude * beat,
                colour = colour,
                width = ring.width * BirdWidth,
            )
        }
    }

    /**
     * A lane holds one cloud at a time, each its own length, speed and life, with a gap before the
     * next. A cloud grows out of a point and shrinks back into one, as if coming from far off and going.
     */
    private fun DrawScope.drawLaneCloud(ring: RingBand, lane: Int, since: Long, seconds: Float, colour: Color) {
        val laneRoll = Random(seed + lane)
        val periodMs = MinPeriodMs + (MaxPeriodMs - MinPeriodMs) * laneRoll.nextFloat()
        // The first lane from the start, the rest later, so the sky does not fill in one go.
        val local = since - if (lane == 0) 0f else periodMs * 0.7f * laneRoll.nextFloat()
        if (local < 0f) return
        val index = (local / periodMs).toInt()
        val roll = Random(seed + lane * 7_919 + (index + 1) * 104_729)
        val lifeMs = periodMs * (0.55f + 0.35f * roll.nextFloat())
        val t = local - index * periodMs - (periodMs - lifeMs) * roll.nextFloat()
        if (t < 0f || t > lifeMs) return
        val edgeMs = minOf(EdgeMs, lifeMs / 2f)
        val scale = FastOutSlowInEasing.transform((minOf(t, lifeMs - t) / edgeMs).coerceIn(0f, 1f))
        if (scale < 0.02f) return
        val startDeg = 360f * roll.nextFloat()
        val lengthDeg = 22f + 38f * roll.nextFloat()
        val degPerS = 4f + 8f * roll.nextFloat()
        val breath = 1f + 0.12f * sin(2f * PI.toFloat() * (seconds / CloudBreathS + roll.nextFloat()))
        val puffsPerS = 0.3f + 0.3f * roll.nextFloat()
        drawCloud(
            ring,
            midDeg = startDeg + degPerS * seconds,
            lengthDeg = lengthDeg * scale,
            puffs = (lengthDeg / 11f).roundToInt().coerceIn(2, 6),
            // Rolling forwards along the cloud, so it billows rather than sits.
            roll = PI.toFloat() * puffsPerS * seconds,
            height = PuffHeight * breath * scale,
            colour = colour,
            width = ring.width * CloudWidth * scale,
        )
    }

    companion object {
        const val Birds = 6
        private const val Key = "clouds"
        private const val BirdGap = 0.5f
        private const val BuiltBy = 0.75f
        private const val BirdTurnDegPerS = 28f
        private const val FlapS = 1.6f
        private const val BirdAmplitude = 0.8f
        private const val BirdWidth = 0.6f
        private const val Lanes = 4
        private const val MinPeriodMs = 16_000f
        private const val MaxPeriodMs = 28_000f
        private const val EdgeMs = 2_500f
        private const val CloudBreathS = 5f
        private const val PuffHeight = 1.0f
        private const val CloudWidth = 1.3f
        /** Of the way from the track to the birds' colour: a cloud is further off than a bird. */
        private const val CloudStrength = 0.45f
    }
}

/**
 * A cloud centred on [midDeg]: puffs bulging outwards only, biggest in the middle. A wave both ways
 * reads as water; one way, as scallops.
 */
private fun DrawScope.drawCloud(
    ring: RingBand,
    midDeg: Float,
    lengthDeg: Float,
    puffs: Int,
    roll: Float,
    height: Float,
    colour: Color,
    width: Float,
) {
    val steps = (lengthDeg * 3f).toInt().coerceAtLeast(2)
    val path = Path()
    for (step in 0..steps) {
        val along = step / steps.toFloat()
        val deg = midDeg - lengthDeg / 2f + lengthDeg * along
        // The envelope keeps the ends on the line while the puffs roll through them.
        val puff = abs(sin(PI.toFloat() * puffs * along - roll)) * sin(PI.toFloat() * along).coerceAtLeast(0f)
        val r = ring.radius + puff * height * ring.width
        val rad = deg * PI.toFloat() / 180f
        val x = ring.centre.x + r * cos(rad)
        val y = ring.centre.y + r * sin(rad)
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    // Round joins: the notches between puffs are corners, and a mitred corner on a thick line spikes.
    drawPath(path, colour, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * A squiggle with its head at [headDeg] and [outDeg] of its [bodyDeg] out behind it. Its body is laid
 * by where along *itself* each part is, not where on the ring, so the shape travels out with the
 * head. Not calmed at its ends: a squiggle meets nothing there, so there is nothing to settle into.
 */
private fun DrawScope.drawPushedOut(
    ring: RingBand,
    headDeg: Float,
    bodyDeg: Float,
    outDeg: Float,
    cycles: Float,
    phase: Float,
    amplitude: Float,
    colour: Color,
    width: Float,
) {
    if (outDeg <= 0f) return
    val steps = (outDeg * 3f).toInt().coerceAtLeast(2)
    val path = Path()
    for (step in 0..steps) {
        val deg = headDeg - outDeg + outDeg * step / steps
        // This part's place in the squiggle: the head is its end, out furthest.
        val along = (bodyDeg - (headDeg - deg)) / bodyDeg
        val wave = sin(2f * PI.toFloat() * cycles * along + phase)
        val r = ring.radius + wave * amplitude * ring.width
        val rad = deg * PI.toFloat() / 180f
        val x = ring.centre.x + r * cos(rad)
        val y = ring.centre.y + r * sin(rad)
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, colour, style = Stroke(width = width, cap = StrokeCap.Round))
}

/**
 * An arc whose line waves about the ring's, as Material's newer progress rings do. [amplitude] is in
 * strokes; [tapered] calms the waves towards the ends, so an arc settles into the ring rather than
 * stopping mid-swing.
 */
private fun DrawScope.drawWavyArc(
    ring: RingBand,
    fromDeg: Float,
    sweepDeg: Float,
    waves: Float,
    phase: Float,
    amplitude: Float,
    tapered: Boolean,
    colour: Color,
    width: Float,
) {
    if (sweepDeg <= 0f) return
    val steps = (sweepDeg / 2f).toInt().coerceAtLeast(2)
    val path = Path()
    for (step in 0..steps) {
        val along = step / steps.toFloat()
        val rad = (fromDeg + sweepDeg * along) * PI.toFloat() / 180f
        val taper = if (tapered) sin(PI.toFloat() * along) else 1f
        val r = ring.radius + sin(waves * rad + phase) * amplitude * ring.width * taper
        val x = ring.centre.x + r * cos(rad)
        val y = ring.centre.y + r * sin(rad)
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (!tapered) path.close()
    drawPath(path, colour, style = Stroke(width = width, cap = StrokeCap.Round))
}

private const val GrowMs = 1_200L
