package non.finite.time.vortex.ui.alarm

import android.text.format.DateFormat
import androidx.annotation.StringRes
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.fillMaxSize
import non.finite.time.vortex.ui.layout.BoxWithAnswer
import non.finite.time.vortex.ui.layout.isSideBySide
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import non.finite.time.vortex.R
import non.finite.time.vortex.alarm.AlarmRinging
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.AlarmPhotos
import non.finite.time.vortex.ui.stopwatch.ClockTextWidthFraction
import non.finite.time.vortex.ui.stopwatch.MonospaceAdvance
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.StopwatchTheme
import non.finite.time.vortex.ui.theme.timerColorScheme
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/**
 * The ring screen for [shown], in its colours as its background's day comes on. An alarm going off and
 * its preview both draw this, so the preview is the ring as it will be.
 *
 * [ownsBrightness]: the screen's brightness rises with the background — a real ring's, never a
 * preview's. [arriving]: it comes down from above when first shown. [backLifts]: back puts it away
 * as a pull does. [scrub]: a preview's clock, shown as a bar to move it by, in Snooze's place.
 * [corner]: tiles at the top corner, on the screen and lifted with it. [panel]: above the scrub bar,
 * under the clock or beside it, told which. [onLifted]: how far it is lifted away, 0 down to 1 gone, as it moves.
 * [math]: sums under the screen, which then catches above them rather than going; [openMath] lifts it
 * to them. [onMathDone]: a preview's trying of them is over, answered or run out — without it, the
 * last answer stops the ring and running out snoozes it.
 */
@Composable
internal fun RingScene(
    shown: AlarmRinging.Ring,
    timeSource: TimeSource,
    window: Window,
    ownsBrightness: Boolean,
    onStop: () -> Unit,
    onSnooze: (() -> Unit)? = null,
    arriving: Boolean = false,
    backLifts: Boolean = false,
    scrub: ScrubClock? = null,
    @StringRes hint: Int = R.string.ring_pull_to_stop,
    corner: (@Composable () -> Unit)? = null,
    panel: (@Composable (besideClock: Boolean) -> Unit)? = null,
    onLifted: ((Float) -> Unit)? = null,
    math: AlarmMath? = null,
    openMath: Boolean = false,
    onMathDone: (() -> Unit)? = null,
    onPulledToSums: ((Float) -> Unit)? = null,
) {
    // Chaos by the time it gives up; one that never does gets there in five minutes. The
    // background's journey runs to the same end.
    val buildMs = shown.ringForMs.takeIf { it > 0 } ?: NeverGivesUpBuildMs
    val clock: RingClock = scrub ?: remember(shown.atWallMs, timeSource) {
        RingClock { (timeSource.wallClockMs() - shown.atWallMs).coerceAtLeast(0L) }
    }
    val background = remember(shown.background) { ringBackgroundFor(shown.background) }
    val effect = remember(shown.effect, shown.background) { ringEffectFor(shown.effect, shown.background) }
    // The ring shows the first alarm's background, so its photo too.
    val photoOf = shown.ids.firstOrNull()
    val context = LocalContext.current
    val photoVersion by AlarmPhotos.version.collectAsState()
    val photo by produceState<ImageBitmap?>(null, photoOf, background, photoVersion) {
        value = if (photoOf != null && background.wantsPhoto) AlarmPhotos.load(context, photoOf)?.asImageBitmap() else null
    }
    // Every frame while a scrub moves it, so the background follows the finger.
    val progress = rememberRingProgress(clock, buildMs, everyFrame = scrub?.isHeld == true)
    val photoLight by produceState<Boolean?>(null, photo) {
        value = photo?.let { withContext(Dispatchers.Default) { photoIsLight(it) } }
    }
    val dayness = background.dayness(progress, photoLight.takeIf { shown.coloursFromPhoto })
    // In the alarm's colours, as its page is: the phone's light or dark, or the background's
    // own place between the two.
    val night = timerColorSchemeTarget(shown.colour, shown.pureBackground, darkTheme = true)
    val day = timerColorSchemeTarget(shown.colour, shown.pureBackground, darkTheme = false)
    // The text fades along with the screen, but only half as far, and **jumps** the rest where
    // the screen turns light enough: fading alike, the two met in one grey and the time vanished.
    val jumped by animateFloatAsState(
        targetValue = dayness?.let { contentWants(night, day, it) } ?: 0f,
        animationSpec = tween(ContentSwapMs),
        label = "ringContent",
    )
    val content = dayness?.let { t -> androidx.compose.ui.util.lerp(t * 0.5f, 0.5f + 0.5f * t, jumped) } ?: 0f
    val scheme = if (dayness == null) {
        timerColorScheme(shown.colour, shown.pureBackground)
    } else {
        lerpScheme(night, day, t = dayness, content = content)
    }
    val view = LocalView.current
    val bright = background.brightness(progress)
    SideEffect {
        if (ownsBrightness) {
            window.attributes = window.attributes.apply {
                screenBrightness = bright ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
        // Dark icons once the screen has turned light, with the text, or they vanish against it.
        if (dayness != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = jumped > 0.5f
    }
    StopwatchTheme(pureBackground = shown.pureBackground) {
        MaterialTheme(colorScheme = scheme) {
            RingScreen(
                name = shown.name ?: stringResource(R.string.page_alarm),
                startedAtWallMs = shown.atWallMs,
                // A surprise is picked once per ring.
                look = remember(shown.atWallMs, shown.look) { ringLookFor(shown.look, Random(shown.atWallMs)) },
                buildMs = buildMs,
                background = background,
                effect = effect,
                photo = photo,
                progress = progress,
                timeSource = timeSource,
                onSnooze = onSnooze,
                onStop = onStop,
                arriving = arriving,
                backLifts = backLifts,
                clock = clock,
                scrub = scrub,
                hint = hint,
                corner = corner,
                panel = panel,
                onLifted = onLifted,
                math = math,
                openMath = openMath,
                onMathDone = onMathDone,
                onPulledToSums = onPulledToSums,
            )
        }
    }
}

@Composable
private fun RingScreen(
    name: String,
    startedAtWallMs: Long,
    look: RingLook,
    buildMs: Long,
    background: RingBackground,
    effect: RingEffect?,
    photo: ImageBitmap?,
    progress: Float,
    timeSource: TimeSource,
    onSnooze: (() -> Unit)?,
    onStop: () -> Unit,
    arriving: Boolean,
    backLifts: Boolean,
    clock: RingClock,
    scrub: ScrubClock?,
    @StringRes hint: Int,
    corner: (@Composable () -> Unit)?,
    panel: (@Composable (besideClock: Boolean) -> Unit)?,
    onLifted: ((Float) -> Unit)?,
    math: AlarmMath?,
    openMath: Boolean,
    onMathDone: (() -> Unit)?,
    onPulledToSums: ((Float) -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val lifted by rememberUpdatedState(onLifted)
    val density = LocalDensity.current
    val stopLabel = stringResource(if (math != null) R.string.ring_math_show else R.string.action_stop)
    // Once: a screen made again (a rotation) is already down.
    var arrived by rememberSaveable { mutableStateOf(!arriving) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val height = constraints.maxHeight.toFloat()
        // With sums to answer, the screen catches above the calculator rather than going.
        val detent = height * if (constraints.maxWidth > constraints.maxHeight) CalculatorShareBeside else CalculatorShare
        // How far the blind is up, in pixels. Snooze is a button a half-awake thumb can find; stopping is
        // waking up, so it is the whole screen pulled up off the top, uncovering what was under it — the
        // window is see-through for that (Theme.TimeVortex.Ring).
        val lift = remember { Animatable(if (arrived) 0f else height) }
        LaunchedEffect(Unit) {
            if (arrived) return@LaunchedEffect
            arrived = true
            lift.animateTo(0f, tween(BlindMs, easing = FastOutSlowInEasing))
        }
        val pulledToSums by rememberUpdatedState(onPulledToSums)
        LaunchedEffect(lift, height, detent, math != null) {
            snapshotFlow { lift.value }.collect {
                lifted?.invoke(it / height)
                if (math != null) pulledToSums?.invoke((it / detent).coerceIn(0f, 1f))
            }
        }
        val flingPx = with(density) { BlindFling.toPx() }
        var puttingAway by remember { mutableStateOf(false) }
        val putAway = {
            puttingAway = true
            scope.launch {
                lift.animateTo(height, tween(BlindMs, easing = FastOutSlowInEasing))
                onStop()
            }
            Unit
        }
        val liftTo = { target: Float ->
            scope.launch { lift.animateTo(target, tween(BlindMs, easing = FastOutSlowInEasing)) }
            Unit
        }
        val settle = { velocity: Float ->
            val up = velocity < -flingPx
            when {
                // Past half way to the calculator, or flicked, it catches there; short of that it falls —
                // which in a preview is putting the sums away.
                math != null -> if (lift.value > detent / 2f || up) liftTo(detent) else onMathDone?.invoke() ?: liftTo(0f)
                // Past a third, or flicked upwards, it goes the rest of the way; short of that it falls.
                lift.value > height / 3f || up -> putAway()
                else -> liftTo(0f)
            }
            Unit
        }
        BackHandler(enabled = backLifts, onBack = putAway)
        // Trying sums in the preview: back drops the screen over them, as running out does.
        BackHandler(enabled = math != null && onMathDone != null) { onMathDone?.invoke() }

        // The calculator stays under the screen while it falls back over it, then goes, so a plain
        // pull afterwards uncovers the phone again.
        var lastMath by remember { mutableStateOf<AlarmMath?>(null) }
        if (math != null && lastMath != math) SideEffect { lastMath = math }
        val down by remember { derivedStateOf { lift.value <= 0f } }
        LaunchedEffect(math == null, down) { if (math == null && down) lastMath = null }
        LaunchedEffect(math == null) { if (math == null && lastMath != null && !puttingAway) liftTo(0f) }
        LaunchedEffect(openMath, math != null) { if (openMath && math != null) liftTo(detent) }
        // The lift is in pixels: turned, the old catch could be past the new screen's whole height.
        var caughtAt by remember { mutableFloatStateOf(detent) }
        LaunchedEffect(detent) {
            if (detent != caughtAt && math != null && lift.value > 0f && !puttingAway) lift.snapTo(detent)
            caughtAt = detent
        }
        val uncovered by remember(detent) { derivedStateOf { lift.value >= detent - 1f } }
        val underneath = math ?: lastMath
        if (underneath != null) {
            RingCalculator(
                math = underneath,
                uncovered = math != null && uncovered,
                besideClock = constraints.maxWidth > constraints.maxHeight,
                onSolved = { onMathDone?.invoke() ?: putAway() },
                onTimeout = { onMathDone?.invoke() ?: onSnooze?.invoke() ?: liftTo(0f) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(with(density) { detent.toDp() })
                    // Answered, the screen goes on up and the calculator draws back down the way it
                    // came, both on the one lift: the phone opens between them.
                    .graphicsLayer {
                        translationY = if (height > detent) ((lift.value - detent) / (height - detent)).coerceIn(0f, 1f) * detent else 0f
                    },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = -lift.value
                    // A shadow along its lower edge once lifted, so it reads as a layer over the phone.
                    shadowElevation = 16.dp.toPx() * (lift.value / 48.dp.toPx()).coerceIn(0f, 1f)
                    // The waves are arcs of circles far below the screen: unclipped, a lifted blind
                    // trailed the rest of them over what it uncovered.
                    clip = true
                }
                .background(MaterialTheme.colorScheme.background)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        scope.launch { lift.snapTo((lift.value - delta).coerceIn(0f, if (math != null) detent else height)) }
                    },
                    onDragStopped = { velocity -> settle(velocity) },
                )
                // A drag is not something a screen reader can make.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(stopLabel) {
                            if (math != null) liftTo(detent) else onStop()
                            true
                        },
                    )
                },
        ) {
            // The deepest layer of the blind: its background, then the waves rising the way it is pulled.
            val scheme = MaterialTheme.colorScheme
            val backgroundClock = rememberBackgroundClock(background.moves || effect != null, clock)
            // The clock is read in the draw, so a moving background redraws without recomposing.
            Canvas(modifier = Modifier.fillMaxSize()) {
                with(background) { draw(progress, scheme, backgroundClock.longValue, startedAtWallMs, photo) }
                effect?.run { draw(progress, scheme, backgroundClock.longValue, startedAtWallMs) }
            }
            RisingWaves(modifier = Modifier.fillMaxSize())
            val face: @Composable (Modifier) -> Unit = { faceModifier ->
                BoxWithConstraints(modifier = faceModifier, contentAlignment = Alignment.Center) {
                    // The clock page's size, so the alarm ringing reads as the clock it is.
                    val diameter = minOf(maxWidth, maxHeight)
                    val fontSize = with(LocalDensity.current) {
                        (diameter * ClockTextWidthFraction / (ReferenceChars * MonospaceAdvance)).toSp()
                    }
                    RingLookDisplay(
                        look = look,
                        startedAtWallMs = startedAtWallMs,
                        timeSource = timeSource,
                        buildMs = buildMs,
                        modifier = Modifier.size(diameter),
                        elapsedMs = clock::sinceMs,
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = rememberNow(timeSource),
                            style = MaterialTheme.typography.displayLarge.copy(fontFamily = FontFamily.Monospace, fontSize = fontSize),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
            val controls: @Composable (besideClock: Boolean) -> Unit = { besideClock ->
                if (onSnooze != null) {
                    FilledTonalButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth(0.6f).height(PillHeight)) {
                        Text(stringResource(R.string.action_snooze), style = MaterialTheme.typography.titleMedium)
                    }
                }
                panel?.invoke(besideClock)
                if (scrub != null) {
                    RingScrubBar(scrub, buildMs, Modifier.fillMaxWidth(0.8f).height(PillHeight))
                }
                // The way to stop, said at the edge it is pulled from, over a handle like a sheet's — a
                // little longer — saying the screen itself is the thing to pull. Centred alone: beside
                // an arrow, the words sat off the middle.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(top = 16.dp).height(HintHeight),
                ) {
                    Text(
                        stringResource(if (math != null) R.string.ring_pull_for_challenge else hint),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .size(width = HandleWidth, height = HandleHeight)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape),
                    )
                }
            }
            // Beside the clock, the way to stop goes with the rest: a landscape phone has no height to
            // spare for it across the bottom.
            // One layout placing both by orientation rather than a switch between two: a turn moves them,
            // and nothing in the panel is made again — its strips keep their level and scroll.
            BoxWithAnswer(
                ask = { isSideBySide(maxWidth, maxHeight) },
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
            ) { besideClock ->
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        face(Modifier)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { controls(besideClock) }
                    },
                ) { (faceMeasurable, controlsMeasurable), constraints ->
                    val padX = 24.dp.roundToPx()
                    val padY = (if (besideClock) 16.dp else 32.dp).roundToPx()
                    val width = (constraints.maxWidth - 2 * padX).coerceAtLeast(0)
                    val height = (constraints.maxHeight - 2 * padY).coerceAtLeast(0)
                    val faceWidth = if (besideClock) width / 2 else width
                    val controlsWidth = width - if (besideClock) faceWidth else 0
                    val controls = controlsMeasurable.measure(Constraints(controlsWidth, controlsWidth, 0, height))
                    val faceHeight = if (besideClock) height else (height - controls.height).coerceAtLeast(0)
                    val faceBox = faceMeasurable.measure(Constraints.fixed(faceWidth, faceHeight))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        faceBox.placeRelative(padX, padY)
                        // From the bottom beside the clock too: the hint at the edge it is pulled from,
                        // and what opens grows upwards.
                        controls.placeRelative(padX + width - controlsWidth, padY + height - controls.height)
                    }
                }
            }
            if (corner != null) {
                // Where a page's corner is, so its tiles are found where tiles always are.
                Row(
                    // Clear of the side too: turned, the navigation bar or the camera can be along that edge.
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                        .padding(CornerInset),
                    horizontalArrangement = Arrangement.spacedBy(CornerInset),
                ) { corner() }
            }
        }
    }
}

/**
 * Waves washing up the blind, as onto a beach: the direction to pull, shown rather than told. Each is a
 * wide, shallow arc **moved, not grown** — the same curve all the way up, as a wave seen from above
 * keeps its shape, rather than a ring spreading out of a point below the edge (which read as coming
 * from the home button). It rushes in from the edge and slows as a wave does on the sand, **fading
 * while it still creeps on**, gone as it would come to rest: one that stopped and then faded sat still
 * at the end. One deceleration for every wave, only the speed it comes in at varying a little — a
 * faster one goes further and lasts longer — since a deceleration of its own per wave read as jerky. On the frame clock, read only
 * while drawing; with animations removed there are none, and the words do it alone.
 */
@Composable
private fun RisingWaves(modifier: Modifier = Modifier) {
    var frameMs by remember { mutableLongStateOf(0L) }
    var still by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = coroutineContext[MotionDurationScale]
        snapshotFlow { (scale?.scaleFactor ?: 1f) == 0f }.collect { still = it }
    }
    LaunchedEffect(Unit) { while (true) withFrameMillis { frameMs = it } }
    val colour = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = modifier) {
        if (still) return@Canvas
        // A circle far wider than the screen, so only a shallow crest of it shows across the width.
        val radius = size.width * WaveCurve
        // The average wave stops [WaveReach] up the screen after [WashMs]: that fixes the deceleration
        // every wave shares, and the speed the average one comes in at.
        val washS = WashMs / 1_000f
        val deceleration = 2f * size.height * WaveReach / (washS * washS)
        val newest = frameMs / WaveEveryMs
        // Every wave still on screen: the newest, and those before it not yet faded.
        for (n in newest - 3..newest) {
            val ageS = (frameMs - n * WaveEveryMs) / 1_000f
            if (ageS < 0f) continue
            // Its own speed, the same all its life; the stopping follows from it.
            val speed = deceleration * washS * (1f + WaveSpread * (2f * Random(n).nextFloat() - 1f))
            val stopS = speed / deceleration
            if (ageS >= stopS) continue
            val travelled = speed * ageS - deceleration * ageS * ageS / 2f
            // From [FadeFrom] of the way to its stop, gone by the stop itself.
            val fading = ((ageS / stopS - FadeFrom) / (1f - FadeFrom)).coerceIn(0f, 1f)
            drawCircle(
                colour,
                radius = radius,
                center = Offset(size.width / 2f, size.height - travelled + radius),
                // In at once at the edge; out smoothly as it slows.
                alpha = 0.32f * minOf(ageS / 0.15f, 1f) * (1f - FastOutSlowInEasing.transform(fading)),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

/**
 * How long it has been ringing, for a background that moves: every frame, from the ring's clock, so a
 * screen made again carries on from the same place. Still for one that does not move, and while
 * animations are off — then the picture holds where it is.
 */
@Composable
private fun rememberBackgroundClock(moves: Boolean, ring: RingClock): LongState {
    val clock = remember { mutableLongStateOf(ring.sinceMs()) }
    LaunchedEffect(moves, ring) {
        if (!moves) return@LaunchedEffect
        val scale = coroutineContext[MotionDurationScale]
        while (true) withFrameMillis {
            if ((scale?.scaleFactor ?: 1f) != 0f) clock.longValue = ring.sinceMs()
        }
    }
    return clock
}

/**
 * How far the ringing has got towards giving up, 0 to 1. A few times a second unless [everyFrame]:
 * the background's day comes on over minutes, and every step of it recolours the whole screen.
 */
@Composable
private fun rememberRingProgress(clock: RingClock, buildMs: Long, everyFrame: Boolean): Float {
    fun read() = (clock.sinceMs() / buildMs.toFloat()).coerceIn(0f, 1f)
    val progress by produceState(read(), clock, buildMs, everyFrame) {
        while (true) {
            if (everyFrame) withFrameMillis {} else delay(ProgressStepMs)
            value = read()
        }
    }
    return progress
}

/** The time now, as the clock reads it, turning over with each minute. */
@Composable
private fun rememberNow(timeSource: TimeSource): String {
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalLocale.current.platformLocale
    val now by produceState(timeSource.wallClockMs()) {
        while (true) {
            value = timeSource.wallClockMs()
            delay(60_000L - value % 60_000L)
        }
    }
    return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm a", locale))
}

private const val ReferenceChars = 8
private const val NeverGivesUpBuildMs = 5 * 60_000L
private const val ProgressStepMs = 250L
private const val ContentSwapMs = Motion.MoveMs
internal val PillHeight = 64.dp
private val CornerInset = 4.dp
private val HintHeight = 72.dp
/** A sheet's handle is 32 × 4; a little longer, for a whole screen. */
private val HandleWidth = 56.dp
private val HandleHeight = 5.dp
private val BlindFling = 600.dp // per second
private const val BlindMs = 320
private const val WaveEveryMs = 2_000L
/** How long the average wave would take to stop, and how far up the screen it would get by then. */
private const val WashMs = 3_400L
private const val WaveReach = 0.5f
/** How much a wave's speed in differs from the average, either way. */
private const val WaveSpread = 0.08f
/** How far through its slowing a wave starts to fade. */
private const val FadeFrom = 0.5f
/** The arc's radius in screen widths: higher is flatter. */
private const val WaveCurve = 1.4f
