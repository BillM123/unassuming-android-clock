package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Edit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import non.finite.time.vortex.ui.layout.FrameLoop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.colour.SwatchGap
import non.finite.time.vortex.ui.colour.SwatchSize
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.colour.stripHeadroom
import non.finite.time.vortex.ui.colour.stripPadding
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role

/** An alarm's ring-screen background and how to change it. Provided by its page, as its ring look is. */
class RingBackgroundChoice(
    /** A background's key, or null for the default. */
    val key: String?,
    val onSet: (String) -> Unit,
    val pureBackground: Boolean,
    /** The alarm's own photo, small, or null while it has none. */
    val photo: ImageBitmap? = null,
    /** Opens the photo picker for a background; a photo picked makes it the background, its colour the alarm's. */
    val onPickPhoto: (background: String) -> Unit = {},
    /** Whether a photo background's light or dark is the photo's here, rather than the phone's. */
    val coloursFromPhoto: Boolean = true,
)

val LocalRingBackground = compositionLocalOf<RingBackgroundChoice?> { null }

/**
 * The backgrounds, each a small live preview of its whole journey, over and over: one that turns from
 * night to day does so in a few seconds here. A pick applies at once and the strip stays open.
 */
@Composable
internal fun AnimatedVisibilityScope.RingBackgroundStrip(modifier: Modifier = Modifier) {
    val choice = LocalRingBackground.current ?: return
    RingBackgroundLevels(choice, choice.key ?: DefaultRingBackground.key, rememberChipPaint(choice), modifier)
}

/** What every chip's live preview is painted with, shared so the previews keep step with each other. */
private class ChipPaint(
    val frameMs: () -> Long,
    val night: ColorScheme,
    val day: ColorScheme,
    val phone: ColorScheme,
    val photoLight: Boolean?,
) {
    /** [background]'s colours [progress] of the way through its journey. */
    fun schemeOf(background: RingBackground, progress: Float): ColorScheme =
        background.dayness(progress, photoLight)?.let { lerpScheme(night, day, it, contentWants(night, day, it)) } ?: phone
}

@Composable
private fun rememberChipPaint(choice: RingBackgroundChoice): ChipPaint {
    var frameMs by remember { mutableLongStateOf(0L) }
    FrameLoop { frameMs = it }
    val seed = LocalTimerColour.current?.colour
    val photoLight by produceState<Boolean?>(null, choice.photo) {
        value = choice.photo?.let { withContext(Dispatchers.Default) { photoIsLight(it) } }
    }
    return ChipPaint(
        frameMs = { frameMs },
        night = timerColorSchemeTarget(seed, choice.pureBackground, darkTheme = true),
        day = timerColorSchemeTarget(seed, choice.pureBackground, darkTheme = false),
        phone = MaterialTheme.colorScheme,
        photoLight = photoLight.takeIf { choice.coloursFromPhoto },
    )
}

/** One background, a small live preview of its whole journey; [index] keeps each one's arrangement its own. */
@Composable
private fun BackgroundChip(
    background: RingBackground,
    index: Int,
    choice: RingBackgroundChoice,
    chosen: String,
    paint: ChipPaint,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val phone = paint.phone
    val selected = background.key == chosen
    // A background of one's own photo asks for one until there is one; chosen, tapped again, it
    // asks for another — the pencil says so, as the add-time strip's custom chip does.
    val asks = background.wantsPhoto && (choice.photo == null || selected)
    val description = stringResource(
        when {
            background.wantsPhoto && choice.photo == null -> R.string.ring_background_choose_photo
            asks -> R.string.ring_background_change_photo
            else -> background.labelRes
        },
    )
    // As the ring-look strip's chips: a brighter grey, and the deeper accent when chosen, round a
    // preview set inside — drawn edge to edge, a dark preview hid the chip it was on.
    Surface(
        selected = selected,
        onClick = { if (asks) choice.onPickPhoto(background.key) else choice.onSet(background.key) },
        enabled = enabled,
        shape = CircleShape,
        // surfaceVariant rather than a surface container, which pure black flattens away.
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .size(SwatchSize)
            .semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize().padding(PreviewInset).clip(CircleShape)) {
                val frameMs = paint.frameMs()
                val progress = (frameMs % PreviewLoopMs) / PreviewLoopMs.toFloat()
                val scheme = paint.schemeOf(background, progress)
                drawRect(scheme.background)
                with(background) { draw(progress, scheme, frameMs * PreviewMotionSpeed, index.toLong(), choice.photo) }
            }
            // The default follows the phone: A, for automatic.
            if (background == DefaultRingBackground) {
                Text("A", style = MaterialTheme.typography.labelLarge, color = phone.onBackground)
            }
            if (background.wantsPhoto && choice.photo == null) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = phone.onBackground, modifier = Modifier.size(20.dp))
            }
            // Over the photo, so on a backing of its own.
            AnimatedVisibility(visible = background.wantsPhoto && choice.photo != null && selected, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = null,
                    tint = phone.onSurface,
                    modifier = Modifier.background(phone.surface.copy(alpha = 0.7f), CircleShape).padding(4.dp).size(14.dp),
                )
            }
        }
    }
}

/**
 * The preview's backgrounds on two levels, side by side as one strip: the plain ones, then a bead with
 * an arrow, then the ways night can turn. The bead slides the strip along to them, and again back; so
 * does a swipe. The level shown is
 * centred; the other's chips dim and wait past the edge, which fades to say they are there.
 */
@Composable
private fun AnimatedVisibilityScope.RingBackgroundLevels(
    choice: RingBackgroundChoice,
    chosen: String,
    paint: ChipPaint,
    modifier: Modifier,
) {
    val plain = remember { RingBackgrounds.filterNot { it.transition } }
    val transitions = remember { RingBackgrounds.filter { it.transition } }
    val group = plain.size
    val scope = rememberCoroutineScope()
    var deep by rememberSaveable { mutableStateOf(ringBackgroundFor(chosen).transition) }
    val depth = remember { Animatable(if (deep) 1f else 0f) }
    fun settle(toDeep: Boolean) {
        deep = toDeep
        scope.launch { depth.animateTo(if (toDeep) 1f else 0f, Motion.move()) }
    }
    // The distance between the two levels' places, as last laid out, for a swipe to move by.
    val span = remember { floatArrayOf(1f) }
    val flingPx = with(LocalDensity.current) { LevelFling.toPx() }

    val count = plain.size + 1 + transitions.size
    val centre = remember { if (deep) group else plain.indexOfFirst { it.key == chosen }.coerceAtLeast(0) }
    val reach = maxOf(centre, count - 1 - centre)
    fun arriving(index: Int): Modifier {
        val (enter, exit) = arrivingSpec(index, centre, reach, vertical = false, leftToRight = true)
        return Modifier.animateEnterExit(enter = enter, exit = exit)
    }

    Layout(
        modifier = modifier
            .stripHeadroom(vertical = false)
            .fadingEdges({ depth.value }, { 1f - depth.value }, vertical = false)
            // The other level waits past the edge, unseen but still touchable without this: over a
            // neighbouring strip, it took that strip's taps.
            .clipToBounds()
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    scope.launch { depth.snapTo((depth.value - delta / span[0]).coerceIn(0f, 1f)) }
                },
                onDragStopped = { velocity ->
                    settle(if (abs(velocity) > flingPx) velocity < 0f else depth.value > 0.5f)
                },
            )
            .padding(stripPadding(vertical = false)),
        content = {
            plain.forEachIndexed { i, background ->
                BackgroundChip(background, i, choice, chosen, paint, arriving(i), enabled = !deep)
            }
            LevelBead(
                paint = paint,
                depth = { depth.value },
                deep = deep,
                onClick = { settle(!deep) },
                modifier = arriving(group),
            )
            transitions.forEachIndexed { j, background ->
                BackgroundChip(background, group + 1 + j, choice, chosen, paint, arriving(group + 1 + j), enabled = deep)
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = SwatchGap.roundToPx()
        val items = measurables.map { it.measure(Constraints()) }
        val height = items.maxOf { it.height }
        val xs = items.runningFold(0) { x, item -> x + item.width + gap }
        fun centred(first: Int, last: Int) = (width - (xs[last] + items[last].width - xs[first])) / 2f - xs[first]
        val shallow = centred(0, group)
        val down = centred(group, items.lastIndex)
        span[0] = (shallow - down).coerceAtLeast(1f)
        layout(width, height) {
            items.forEachIndexed { i, item ->
                item.placeWithLayer(xs[i], (height - item.height) / 2) {
                    translationX = lerp(shallow, down, depth.value)
                    alpha = when {
                        i < group -> lerp(1f, OtherLevelAlpha, depth.value)
                        i > group -> lerp(OtherLevelAlpha, 1f, depth.value)
                        else -> 1f
                    }
                }
            }
        }
    }
}

/**
 * Between the levels, and no background itself, so a bead rather than a swatch: the Customize row's,
 * turning and bobbing on its beat. Its arrow points to the other level, turning round as the strip
 * moves — a swipe turns it as far as it has gone.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LevelBead(paint: ChipPaint, depth: () -> Float, deep: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val description = stringResource(if (deep) R.string.ring_background_transitions_back else R.string.ring_background_transitions)
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialShapes.Cookie4Sided.toShape()
    val centre = remember { floatArrayOf(0f) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(SwatchSize)
            .onGloballyPositioned { centre[0] = it.positionInWindow().x + it.size.width / 2f }
            .graphicsLayer {
                // sin(kx − ωt), as the beads' wave.
                val phase = 2f * PI.toFloat() * (paint.frameMs() % WaveMs) / WaveMs
                translationY = BeadBob.toPx() * sin(2f * PI.toFloat() * centre[0] / BeadWavelength.toPx() - phase)
            }
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = 360f * (paint.frameMs() % TurnMs) / TurnMs }
                .background(scheme.secondaryContainer, shape),
        )
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = scheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f * depth() },
        )
    }
}

/** How faint the level not shown is, waiting past the strip's edge. */
private const val OtherLevelAlpha = 0.35f
private val LevelFling = 400.dp // per second

/** A journey a ring takes minutes over, seen in a few seconds. */
private const val PreviewLoopMs = 6_000L

// A moving background at its own pace would look still in a chip this small.
private const val PreviewMotionSpeed = 8L
private val PreviewInset = 5.dp
