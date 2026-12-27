package non.finite.time.vortex.ui.stopwatch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import non.finite.time.vortex.ui.layout.LocalPageShown // [keep]
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.model.GoalProgress
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import non.finite.time.vortex.ui.theme.Motion

// [ui] Stroke as a fraction of the clock's diameter, so the ring keeps its proportions as the lap
// list grows and takes height away from the circle.
internal const val RingStrokeFraction = 0.035f

// [ui] An earlier reach's mark, across the stroke and along it, as fractions of the stroke width.
// Length short of 1 is the whole point (PLAN §13d.4) — it leaves about a fifth of the stroke showing
// on each side, which is what keeps the ring one continuous thing with graduations on it rather than
// a dashed line. Thickness is what it was when the marks were cuts.
internal const val MarkLengthFraction = 0.55f // internal: the tracker's ring marks its goal the same way
internal const val MarkThicknessFraction = 0.22f

// [polish] A live arc shorter than this, with reached colour behind it, is not drawn: its head would
// sit almost exactly on reached's nose, and two rims that close together blend into a halo. Half a
// degree is roughly 1dp round a portrait clock, too little to be seen arriving.
private const val MinimumLiveDegrees = 0.5f

// [polish] The shortest sweep drawn, since a zero sweep draws nothing — caps included.
internal const val ArcFloorDegrees = 0.01f // [hidden-arcs] internal: HiddenArcLooks draws arcs too

// [ui] How long the full, entirely-reached ring is held before it scrolls back to the next goal.
// The celebration *is* this pause (PLAN §13b.1) — long enough to be read as an arrival, short enough
// that a glance at the phone a second later shows the true state.
private const val CelebrationHoldMs = 1_400L

// [hidden-arcs] How long one full turn of the hidden arcs takes. Slow enough to read as the ring
// breathing rather than as a hand to count by.
internal const val HiddenArcTurnMs = 60_000f

// [hidden-arcs] The crossfade between the fill and the hidden arcs, both ways.
private val HiddenFade = Motion.layout<Float>()

// With animations removed the arcs stop and the whole track breathes instead: 4s up, 4s down, from
// this much of the live colour to that much.
private const val HiddenBreathMs = 8_000f
private const val HiddenBreathFloor = 0.20f
private const val HiddenBreathPeak = 0.75f

// A countdown at zero, needing attention: the celebration colour breathing, faster and stronger than
// the hidden clock's, so the two cannot be mistaken for each other.
private const val RingingBreathMs = 3_000f
private const val RingingBreathFloor = 0.40f

/** How bright the ringing ring is [sinceMs] into its breathing: full at 0, carrying on from the flash. */
internal fun ringingBreathAlpha(sinceMs: Long): Float {
    val breath = (1f + cos(2f * PI.toFloat() * sinceMs.coerceAtLeast(0L) / RingingBreathMs)) / 2f
    return RingingBreathFloor + (1f - RingingBreathFloor) * breath
}


/**
 * The goal ring: progress toward the next target, drawn around the clock face (PLAN §13.8, §13b.1).
 *
 * **Drawn inside [ElapsedDisplay], off the one per-frame `elapsed` read.** Computing it a level up
 * would recompose the scaffold, the buttons and the lap list sixty times a second — the exact cost
 * that leaf exists to contain.
 *
 * The two regimes §13b.1 describes need no branch here, because they are the same expression: before
 * the last goal the sweep is a constant that jumps at each reach, after it the sweep is elapsed time
 * and the split drifts continuously. This composable animates whatever it is handed, and the drift
 * turns out to need no animation at all — it is already smooth.
 */
@Composable
internal fun GoalRing(
    progress: GoalProgress,
    /** How many goals are reached. Read for its *changes*, which are the reaches, and against [goalCount]. */
    reachedCount: Int,
    /** How many there are in total, so the last reach can be told from the others. */
    goalCount: Int,
    /**
     * The clock is showing symbols (stage 7).
     *
     * **Hides the progress, not the ring.** §13.8 decided the ring was obscured with the digits, and
     * that was one step too far: what gives the time away is the *fill* — an arc known to end at
     * thirty minutes and sitting nine tenths round has said the number out loud — while the empty
     * track says only "this stopwatch has goals", which the user set and already knows. So the track
     * stays and the coloured arc fades out inside it, in place. The ring keeps its position rather
     * than the clock losing a piece of furniture and getting it back.
     */
    modifier: Modifier = Modifier,
    obscured: Boolean = false,
    liveColor: Color = MaterialTheme.colorScheme.primary,
    reachedColor: Color = MaterialTheme.colorScheme.inversePrimary,
    flashColor: Color = MaterialTheme.colorScheme.tertiary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    /** The marks earlier reaches leave on the reached arc. See [MarkLengthFraction]. */
    notchColor: Color = MaterialTheme.colorScheme.primary,
    /** A countdown at zero: once the reach's celebration has held, the whole ring breathes until reset. */
    ringing: Boolean = false,
) {
    // [polish] Reused for the fade layer rather than allocated in the draw pass, which runs every frame.
    val layerPaint = remember { Paint() }

    var seenCount by remember { mutableIntStateOf(reachedCount) }
    var celebrating by remember { mutableStateOf(false) }

    // Set during composition rather than from an effect, and that is the point rather than a
    // shortcut. An effect runs *after* the frame that carried the new count, and for that one frame
    // the animation would already be heading for the post-reach values — so the ring would visibly
    // twitch backwards before jumping forward to celebrate. Deciding here means the reach and its
    // celebration are the same frame.
    if (reachedCount > seenCount) {
        seenCount = reachedCount
        celebrating = true
    } else if (reachedCount < seenCount) {
        // A reset. Nothing to celebrate and nothing to clear — reached is derived (§13.9a), so the
        // ring is already back at zero and only this bookkeeping has to follow it.
        seenCount = reachedCount
        celebrating = false
    }

    LaunchedEffect(celebrating) {
        if (celebrating) {
            delay(CelebrationHoldMs.milliseconds)
            celebrating = false
        }
    }

    // **The order matters and is the whole design (§13b.1).** At a reach the ring first completes and
    // turns entirely reached-coloured — the arc changing hands — and only then scrolls back to the
    // next goal. Built the other way round, animate first and celebrate after, it reads as the ring
    // losing progress.
    val filled by animateFloatAsState(
        targetValue = if (celebrating) 1f else progress.filled,
        animationSpec = RingSpring,
        label = "ringFilled",
    )
    val split by animateFloatAsState(
        targetValue = if (celebrating) 1f else progress.reachedSplit,
        animationSpec = RingSpring,
        label = "ringSplit",
    )
    val flash by animateFloatAsState( // will flash when celebrating
        targetValue = if (celebrating) 1f else 0f,
        animationSpec = Motion.move(),
        label = "ringReachedColor",
    )

    // [ui] Fades in place rather than travelling. The ring is already *somewhere* — the clock is
    // wearing it — so the fill has nowhere to arrive from, and moving it would say the goals came and
    // went when only the reading did. Note the arcs keep animating underneath while invisible, so
    // revealing shows the true position rather than catching up to it.
    //
    // [hidden-arcs] An eased tween rather than the default spring, which settles in about 200ms: fine
    // for a thin arc sinking into a track of its own shape, a cut for the hidden arcs appearing out of
    // nothing — and they ride this same number.
    val progressAlpha by animateFloatAsState(
        targetValue = if (obscured) 0f else 1f,
        animationSpec = HiddenFade,
        label = "ringProgressAlpha",
    )

    // [ui] The celebration a hidden clock still gets: the ring flashes **full** for the same hold the
    // visible one uses, then goes.
    //
    // Its own element rather than the progress arc briefly showing through, and that is what makes it
    // safe rather than merely discreet. A complete circle carries no position information *by
    // construction* — there is no partial arc to read a number off, at any opacity, at any moment.
    // Letting the real fill appear and retract would have leaked the true position through the
    // fade-out, and no amount of matching the timings would have made that an argument rather than a
    // coincidence.
    //
    // **The last goal's flash does not fade.** Every earlier one is an event that passes, and the
    // hidden clock goes back to saying nothing; the last one is a *state* the run is now in, and there
    // is nothing further for the ring to be waiting for. It also gives the hidden clock the one thing
    // the visible ring has always had here — past the final goal the arc stays full forever — rather
    // than leaving it blank in the case the user set the goals for.
    val allReached = goalCount > 0 && reachedCount >= goalCount
    val flashAlpha by animateFloatAsState(
        targetValue = if (obscured && (celebrating || allReached)) 1f else 0f,
        label = "ringFlashAlpha",
    )

    // [hidden-arcs] **What the track does while the fill is hidden: says a goal is being worked
    // towards.** An empty circle says only that goals exist; arcs turning slowly round it say the
    // stopwatch is going somewhere, without saying where it has got to.
    //
    // **Every hide is its own appearance**, with a look and a starting angle of its own. Tied to one
    // shared alpha, a pause shorter than the fade left the old arcs still on screen when the clock hid
    // again, so they simply carried on — same look, same angle. Now the new arcs fade in while any old
    // ones finish fading out in their own look, and the two overlap only for the length of the fade.
    // Faded with the fill's spec and started by the same change, so the current appearance and the
    // fill still cross over in step. Read only inside the Canvas, so a fade is redraws and never a
    // recomposition.
    val hiddenArcs = remember { mutableStateListOf<HiddenArcs>() }
    var lastHiddenLook by remember { mutableStateOf<HiddenArcLook?>(null) }

    LaunchedEffect(obscured) {
        // Whatever is already on screen is on its way out, whichever way the clock just went. Removed
        // only once invisible, so a fade cut short by the next change is simply picked up again here.
        hiddenArcs.toList().forEach { leaving ->
            launch {
                leaving.alpha.animateTo(0f, HiddenFade)
                hiddenArcs.remove(leaving)
            }
        }
        if (!obscured) return@LaunchedEffect

        // **Random, and never the look that was just on**, so every hide visibly changes something.
        //
        // **A fresh starting angle too** (PLAN §11.1's rule for the glyphs). A turn that started from
        // the same place at every hide would be a second hand counting from the resume, and the
        // resume's value is exactly what the reveal just showed.
        val picked = HiddenArcLooks.filter { it !== lastHiddenLook }.random()
        lastHiddenLook = picked
        val arriving = HiddenArcs(
            look = picked.begin(Random.Default), // [hidden-arcs] a look may roll its own variation

            from = Random.nextFloat() * 360f,
            startedAtMs = withFrameMillis { it },
        )
        hiddenArcs.add(arriving)
        arriving.alpha.animateTo(1f, HiddenFade)
    }

    // [hidden-arcs] The frame clock every appearance turns by. Runs only while there are arcs on
    // screen: hiding happens only while running, which already draws every frame, and after a reveal
    // the arcs keep turning for as long as they take to fade out rather than freezing mid-fade.
    var frameMs by remember { mutableLongStateOf(0L) }
    val anyHiddenArcs = hiddenArcs.isNotEmpty()
    val shown = LocalPageShown.current // [keep]
    LaunchedEffect(anyHiddenArcs, shown) {
        if (!anyHiddenArcs || !shown) return@LaunchedEffect
        while (true) withFrameMillis { frameMs = it }
    }

    // Android's "remove animations". The arcs are a frame loop rather than an animation, so the
    // setting does not stop them by itself; turning is the motion it exists to avoid, and a breath
    // in place keeps "time is passing" without it.
    // After the celebration rather than over it, which would cut its hold short.
    val alarmBreath = ringing && !celebrating
    var ringFromMs by remember { mutableLongStateOf(0L) }
    var ringFrameMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(alarmBreath, shown) {
        if (!alarmBreath || !shown) return@LaunchedEffect
        ringFromMs = withFrameMillis { it }
        while (true) withFrameMillis { ringFrameMs = it }
    }

    var breathing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = coroutineContext[MotionDurationScale]
        snapshotFlow { (scale?.scaleFactor ?: 1f) == 0f }.collect { breathing = it }
    }

    Canvas(modifier = modifier) {
        val stroke = size.minDimension * RingStrokeFraction
        val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
        val topLeft = Offset(
            (size.width - arcSize.width) / 2f,
            (size.height - arcSize.height) / 2f,
        )
        // [polish] Two styles. The track and the flash are whole circles, which have no ends for a
        // cap to apply to. Every progress piece is round at *both* ends, and the drawing order below
        // is what decides which of those ends are seen.
        val band = Stroke(width = stroke)
        val rounded = Stroke(width = stroke, cap = StrokeCap.Round)

        val reachedNow = lerp(if(allReached) flashColor else reachedColor, flashColor, flash)
        val liveNow = lerp(if(allReached) reachedColor else liveColor,    flashColor, flash)
        //likely redundant; spatially "live" arc is below hollow notch, so it should be live color
        val notchNow = lerp(if(allReached) reachedColor else notchColor,   flashColor, flash)

        // Clockwise from the top, which is what -90° buys: Compose measures from three o'clock. The
        // track is the ring itself — it survives the clock being hidden, because an empty circle
        // reports nothing but the existence of goals.
        drawArc(
            color = trackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = band,
        )

        if (alarmBreath) {
            drawArc(
                color = flashColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = band,
                alpha = ringingBreathAlpha(ringFrameMs - ringFromMs),
            )
            return@Canvas
        }

        // [hidden-arcs] Under the flash, so a reach covers them for its hold and then hands back —
        // and past the final goal, where the hidden flash stays full, covers them for good. Nothing
        // is left to work towards by then, which is what the arcs were saying.
        // Oldest first, so an arriving look fades in over the one leaving. What each looks like is
        // entirely HiddenArcLooks' business; this only says where the track is and how far round.
        val hiddenRing = HiddenRing(
            centre = Offset(size.width / 2f, size.height / 2f),
            radius = arcSize.width / 2f,
            width = stroke,
        )
        if (breathing) {
            hiddenArcs.lastOrNull()?.let { arcs ->
                // From the appearance's random angle, so the phase says nothing about elapsed time.
                val t = arcs.from / 360f + (frameMs - arcs.startedAtMs).coerceAtLeast(0L) / HiddenBreathMs
                val breath = (1f - cos(2f * PI.toFloat() * t)) / 2f
                drawArc(
                    color = liveNow,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = band,
                    alpha = arcs.alpha.value * (HiddenBreathFloor + (HiddenBreathPeak - HiddenBreathFloor) * breath),
                )
            }
        }
        hiddenArcs.forEach { arcs ->
            val alpha = arcs.alpha.value
            if (breathing || alpha <= 0f) return@forEach
            // Clamped because this frame's clock can be a frame behind an appearance that has only
            // just recorded when it started.
            val turn = arcs.from +
                (frameMs - arcs.startedAtMs).coerceAtLeast(0L) * 360f / HiddenArcTurnMs

            with(arcs.look) { draw(hiddenRing, turn, liveNow, alpha) }
        }

        if (flashAlpha > 0f) {
            drawArc(
                color = reachedNow,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = band,
                alpha = flashAlpha,
            )
        }

        if (progressAlpha <= 0f) return@Canvas
        // Nothing has been drawn on the track yet, so there are no ends to round off either.
        if (filled <= 0f) return@Canvas

        val radius = arcSize.width / 2f
        val centre = Offset(size.width / 2f, size.height / 2f)

        // [polish] **Faded as one picture, not piece by piece.** The pieces below overlap by design,
        // and each drawn at its own alpha would let the one underneath show through wherever they
        // do — darker patches at every join, for the length of the fade. A layer composites them
        // first and fades the result. Only while fading, because a layer costs an offscreen buffer
        // and at full opacity there is nothing for it to fix.
        val fading = progressAlpha < 1f
        if (fading) {
            layerPaint.alpha = progressAlpha
            drawContext.canvas.saveLayer(Rect(Offset.Zero, size), layerPaint)
        }

        // A stretch of the sweep, from and to as fractions of it. Floored because a zero sweep draws
        // nothing at all, not even its caps — and the very start of a run has to be a dot.
        fun piece(color: Color, from: Float, to: Float, width: Float = stroke) {
            drawArc(
                color = color,
                startAngle = -90f + from * 360f,
                sweepAngle = ((to - from) * 360f).coerceAtLeast(ArcFloorDegrees),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                // [emerge] Allocated only on the frames that thin the arc, which are the first moments
                // of a run; every other frame reuses the one style.
                style = if (width < stroke) Stroke(width = width, cap = StrokeCap.Round) else rounded,
            )
        }

        // [polish] **The ring is a ribbon climbing out of the screen, and the order it is drawn in
        // is its height** (replacing §13d.7's discs). Two places decide what the ring says, and they
        // want opposite answers:
        //
        //  - **at the split, reached is in front** — the goal arrived at noses into the live arc;
        //  - **at the top, live is in front** — a ring that has come the whole way round closes its
        //    head over its own beginning.
        //
        // Two whole arcs cannot do both: whichever is drawn second wins at *both* places. So the
        // longer one is cut at its middle and its halves go below and above the other, and each
        // place gets its own answer. Every piece is plainly round at both ends; an end that should
        // not be seen is always under a piece drawn after it.
        //
        // The discs this replaces made the same two claims and got the edges wrong. Each was a
        // second drawing of pixels an arc had already drawn, so every antialiased rim was blended
        // twice: over its own colour the disc looked a hair too big, and the tail disc sitting
        // exactly under the head disc leaked a ring of reached colour round it. And a live dot too
        // short to count as an arc was capped in the reached colour — the start of every run.
        //
        // Below a small sweep the live arc is dropped when there is reached colour to hide it under:
        // its head would sit exactly on reached's nose, and two edges in one place is the halo again.
        val hasReached = split > 0f
        val hasLive = (filled - split) * 360f > MinimumLiveDegrees

        when {
            // [emerge] **The arc grows out of nothing, by its own construction** (2026-10-04, the
            // user's rule, from the phone). Round caps make a near-zero arc a full-thickness dot, so
            // the first frame of a run *popped* a whole dot into the empty track. An arc is two caps
            // and a straight part between them; picture an invisible line it must fit inside, growing
            // from the tail's tip — half a stroke behind the top, where the tail's cap has always
            // reached. While the line is shorter than a stroke only the caps fit, so it is a circle as
            // wide as the line; past a stroke the caps are whole and the straight part grows.
            //
            // Today's arc is already a stroke long at time zero, so the line has that stroke to make
            // up, and it does it in the **first stroke of time**: two of line per one of time. At
            // exactly one stroke of time it is the plain arc, and nothing after that differs. The
            // window is the arc's own size rather than a tuned constant, and the head is never behind
            // where the plain arc would be. Tied to the sweep rather than a timer, so a reset — `filled`
            // springing back to zero — shrinks it back down the same way. Only here, where the arc is
            // alone: the reached/live join keeps its overlap.
            !hasReached -> {
                val circumference = 2f * PI.toFloat() * radius
                val line = 2f * filled * circumference
                when {
                    line >= 2f * stroke -> piece(liveNow, 0f, filled)
                    line <= stroke -> {
                        // Only the caps fit: a circle the line's width, its back edge on the tail's tip.
                        val middle = (line - stroke) / 2f / circumference
                        piece(liveNow, middle, middle, width = line)
                    }
                    // Whole caps, and the straight part has started between them.
                    else -> piece(liveNow, 0f, (line - stroke) / circumference)
                }
            }
            !hasLive -> piece(reachedNow, 0f, split)
            else -> {
                // The two places only compete once the head can touch the tail. Short of that there
                // is one join and one answer, and live-then-reached gives it. Measured in degrees of
                // stroke, because it is the caps that meet, half a stroke from each end.
                val strokeDegrees = Math.toDegrees((stroke / radius).toDouble()).toFloat()
                val closing = (1f - filled) * 360f < strokeDegrees

                // Which arc is cut changes as they grow, and the change is invisible: every valid
                // order draws the same picture, so this only has to pick one whose halves are long
                // enough to hide what they cover. The longer arc, once closing, is nearly half the
                // ring.
                when {
                    !closing -> {
                        piece(liveNow, split, filled)
                        piece(reachedNow, 0f, split)
                    }
                    split >= filled - split -> {
                        val middle = split / 2f
                        piece(reachedNow, 0f, middle)
                        piece(liveNow, split, filled)
                        piece(reachedNow, middle, split)
                    }
                    else -> {
                        val middle = (split + filled) / 2f
                        piece(liveNow, split, middle)
                        piece(reachedNow, 0f, split)
                        piece(liveNow, middle, filled)
                    }
                }
            }
        }

        // Earlier reaches. Their positions are fractions *of the split* (see [GoalProgress]), so they
        // ride the same animation the split does instead of jumping when the sweep is rebased.
        //
        // **Pills lying on the arc, not cuts through it** (PLAN §13d.4). Drawn the full width of the
        // stroke they severed it, and a severed ring is two arcs — the colour underneath went missing
        // at exactly the places that are supposed to say "and here is where the last one ended".
        // Inset at both ends, the arc runs past the mark on both sides and the mark reads as a
        // graduation on something continuous.
        val markHalf = stroke * (MarkLengthFraction - MarkThicknessFraction) / 2f
        progress.reachedMarkRatios.forEach { ratio ->
            val angle = Math.toRadians((-90f + split * ratio * 360f).toDouble())
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                color = notchNow,
                start = centre + Offset(dx * (radius - markHalf), dy * (radius - markHalf)),
                end = centre + Offset(dx * (radius + markHalf), dy * (radius + markHalf)),
                // Round caps add half the thickness at each end, so the pill is
                // `MarkLengthFraction` of the stroke long however the two constants are tuned.
                strokeWidth = stroke * MarkThicknessFraction,
                cap = StrokeCap.Round,
            )
        }

        if (fading) drawContext.canvas.restore() // [polish]
    }
}

/**
 * Soft enough that the scroll-back reads as a movement rather than a cut, stiff enough that tracking
 * the live value costs no visible lag.
 *
 * The second half is worth stating because it is not obvious that a spring can do both. The live
 * target moves at one sweep per `D`, so on a five-minute goal it advances about 0.3% of the ring per
 * second; a spring settling in a few hundred milliseconds trails that by a fraction of a degree.
 */
private val RingSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/** [hidden-arcs] One appearance of the hidden arcs: a look, the angle it started from, and when. */
private class HiddenArcs(val look: HiddenArcLook, val from: Float, val startedAtMs: Long) {
    val alpha = Animatable(0f)
}
