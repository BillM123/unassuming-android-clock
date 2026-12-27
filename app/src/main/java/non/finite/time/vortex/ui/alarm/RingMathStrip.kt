package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import non.finite.time.vortex.core.model.difficultyLevel
import non.finite.time.vortex.core.model.clamped
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.ripple
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import non.finite.time.vortex.ui.layout.FrameLoop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import non.finite.time.vortex.R
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.MathOperation
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.colour.stripHeadroom
import non.finite.time.vortex.ui.colour.stripPadding
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.theme.Motion

/** An alarm's sums before stopping and how to change them. Provided by the preview, as its look is. */
class RingMathChoice(val math: AlarmMath, val onTry: () -> Unit = {}, val onSet: (AlarmMath) -> Unit)

val LocalRingMath = compositionLocalOf<RingMathChoice?> { null }

/** The folded groups, one open at a time. */
private enum class MathGroup { Operations, Digits, Count }

/** Where a button sits in its connected group: its outer side is fully round, its inner ones barely. */
private enum class Segment { Leading, Middle, Trailing }

/**
 * Off or on, then a folded group each for the operations, the digits and how many in a row: a
 * connected pair of its name and a chevron, whose choices slide out into the gap between the two
 * while the other groups make room. **Difficulty is shape**: a picked choice swells out of its
 * segment into its group's family of shapes, further along it the harder that choice is; On, into a
 * shape as hostile as the problems as a whole. Off, the groups stay in
 * reach, grey rather than faded, so the sums can be set up before they are asked.
 */
@Composable
internal fun AnimatedVisibilityScope.RingMathStrip(modifier: Modifier = Modifier) {
    val choice = LocalRingMath.current ?: return
    val math = choice.math
    val strip = this
    fun arriving(index: Int): Modifier {
        val (enter, exit) = arrivingSpec(index, centre = 0, reach = 3, vertical = false, leftToRight = true)
        return with(strip) { Modifier.bobRoom().animateEnterExit(enter = enter, exit = exit).padding(vertical = BobRoom) }
    }
    var open by rememberSaveable { mutableStateOf<MathGroup?>(null) }
    fun toggle(group: MathGroup) {
        open = if (open == group) null else group
    }
    val onness by animateFloatAsState(if (math.on) 1f else 0f, Motion.small(), label = "mathOff")
    val scheme = MaterialTheme.colorScheme
    val accent = lerp(scheme.outline, scheme.primary, onness)
    val onAccent = lerp(scheme.surface, scheme.onPrimary, onness)
    // On, the folds light up with the rest. Off, surfaceVariant rather than a surface container,
    // which pure black flattens away.
    val pill = lerp(scheme.surfaceVariant, scheme.primary, onness)
    val onPill = lerp(scheme.outline, scheme.onPrimary, onness)
    val onShape = math.onShape()
    var frameMs by remember { mutableLongStateOf(0L) }
    // Off, everything settles, and there is no frame to wait for.
    FrameLoop(active = onness > 0f) { frameMs = it }
    var touched by remember { mutableStateOf(false) }
    val swing by animateFloatAsState(if (touched) 0f else 1f, Motion.small(), label = "mathSwing")
    val beat = remember { Beat(frameMs = { frameMs }, swing = { swing }, live = { onness }) }

    val scroll = rememberScrollState()
    val beforeFade by animateFloatAsState(if (scroll.canScrollBackward) 1f else 0f, label = "mathBefore")
    val afterFade by animateFloatAsState(if (scroll.canScrollForward) 1f else 0f, label = "mathAfter")
    BoxWithConstraints(
        modifier = modifier
            .bobRoom()
            .stripHeadroom(vertical = false)
            .fadingEdges({ beforeFade }, { afterFade }, vertical = false)
            .pointerInput(Unit) {
                // Still while a finger is down, as the beads are, so nothing moves under a tap.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touched = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        touched = false
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(scroll)
                .padding(stripPadding(vertical = false))
                .padding(vertical = BobRoom)
                // Centred while it fits; scrolling once a group opens too wide.
                .widthIn(min = maxWidth - StripSidePadding * 2),
            horizontalArrangement = Arrangement.spacedBy(GroupGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(arriving(0), horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
                listOf(false, true).forEachIndexed { i, on ->
                    MorphButton(
                        label = stringResource(if (on) R.string.ring_math_on_short else R.string.ring_math_off_short),
                        description = stringResource(if (on) R.string.ring_math_on else R.string.ring_math_off),
                        picked = math.on == on,
                        shape = if (on) onShape else RoundShape,
                        segment = if (i == 0) Segment.Leading else Segment.Trailing,
                        beat = beat,
                        onClick = { choice.onSet(math.copy(on = on)) },
                    )
                }
            }
            val operations = MathOperation.entries
            Fold(
                name = { Text(stringResource(R.string.ring_math_operations), style = MaterialTheme.typography.labelLarge) },
                value = operations.filter { it in math.operations }.joinToString(" ") { it.symbol },
                description = stringResource(R.string.ring_math_operations),
                open = open == MathGroup.Operations,
                onToggle = { toggle(MathGroup.Operations) },
                modifier = arriving(1),
                container = pill,
                content = onPill,
            ) {
                operations.forEachIndexed { i, op ->
                    MorphButton(
                        label = op.symbol,
                        description = stringResource(op.labelRes),
                        picked = op in math.operations,
                        accent = accent,
                        onAccent = onAccent,
                        beat = beat,
                        shape = op.shape,
                        onClick = {
                            val now = if (op in math.operations) math.operations - op else math.operations + op
                            // The last one stays: a sum needs an operation.
                            if (now.isNotEmpty()) choice.onSet(math.copy(operations = now))
                        },
                        many = true,
                    )
                }
            }
            val digits = AlarmMath.DigitRange.toList()
            Fold(
                name = { Text(stringResource(R.string.ring_math_digits), style = MaterialTheme.typography.labelLarge) },
                value = math.digits.toString(),
                description = stringResource(R.string.ring_math_digits),
                open = open == MathGroup.Digits,
                onToggle = { toggle(MathGroup.Digits) },
                modifier = arriving(2),
                container = pill,
                content = onPill,
            ) {
                digits.forEachIndexed { i, n ->
                    MorphButton(
                        label = n.toString(),
                        description = stringResource(R.string.ring_math_digits_title, n),
                        picked = math.digits == n,
                        accent = accent,
                        onAccent = onAccent,
                        beat = beat,
                        shape = digitsShape(n, jagged = MathOperation.Multiply in math.operations),
                        onClick = { choice.onSet(math.copy(digits = n)) },
                    )
                }
            }
            val counts = AlarmMath.CountRange.toList()
            Fold(
                name = { Text(stringResource(R.string.ring_math_count), style = MaterialTheme.typography.labelLarge) },
                value = math.count.toString(),
                description = stringResource(R.string.ring_math_count),
                open = open == MathGroup.Count,
                onToggle = { toggle(MathGroup.Count) },
                modifier = arriving(3),
                container = pill,
                content = onPill,
            ) {
                counts.forEachIndexed { i, n ->
                    MorphButton(
                        label = n.toString(),
                        description = stringResource(R.string.ring_math_count_title, n),
                        picked = math.count == n,
                        accent = accent,
                        onAccent = onAccent,
                        beat = beat,
                        shape = CountShapes[i],
                        onClick = { choice.onSet(math.copy(count = n)) },
                    )
                }
            }
            // Off too: the sums can be tried before they are asked.
            Surface(
                onClick = choice.onTry,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = arriving(3).height(ButtonSize),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ring_math_try), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * A folded group: a connected pair of its [name] with its [value], and a chevron. Opening slides the
 * choices out between the two — the chevron carried along at the group's end, turning to point back —
 * and the value folds away, since the picked choice now says it.
 */
@Composable
private fun Fold(
    name: @Composable () -> Unit,
    value: String,
    description: String,
    open: Boolean,
    onToggle: () -> Unit,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    choices: @Composable () -> Unit,
) {
    val turn by animateFloatAsState(if (open) 180f else 0f, Motion.layout(), label = "foldChevron")
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        // Once unrolled, so the whole of it is brought into view rather than its first frame.
        delay(Motion.LayoutMs.toLong())
        requester.bringIntoView()
    }
    Row(modifier = modifier.bringIntoViewRequester(requester), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = onToggle,
            shape = segmentShape(Segment.Leading),
            color = container,
            contentColor = content,
            modifier = Modifier.height(ButtonSize).semantics { contentDescription = "$description, $value" },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp)) {
                name()
                AnimatedVisibility(
                    visible = !open,
                    enter = expandHorizontally(Motion.layout(), expandFrom = Alignment.Start) + fadeIn(Motion.layout()),
                    exit = shrinkHorizontally(Motion.layout(), shrinkTowards = Alignment.Start) + fadeOut(Motion.small()),
                ) {
                    Text(
                        value,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = open,
            // Cut at the sides only: a picked choice bobs and turns past the row's top and bottom.
            modifier = Modifier.clip(SidesOnly).bobRoom(),
            enter = expandHorizontally(Motion.layout(), expandFrom = Alignment.Start, clip = false) + fadeIn(Motion.layout()),
            exit = shrinkHorizontally(Motion.layout(), shrinkTowards = Alignment.Start, clip = false) + fadeOut(Motion.small()),
        ) {
            Row(Modifier.padding(vertical = BobRoom), horizontalArrangement = Arrangement.spacedBy(ConnectedGap)) {
                Spacer(Modifier.width(0.dp))
                choices()
            }
        }
        Spacer(Modifier.width(ConnectedGap))
        Surface(
            onClick = onToggle,
            shape = segmentShape(Segment.Trailing),
            color = container,
            contentColor = content,
            modifier = Modifier.size(width = ChevronWidth, height = ButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp).rotate(turn),
                )
            }
        }
    }
}

/**
 * One choice in a connected group: its segment while not picked, and picked, swelling out of it into
 * [shape] in the picked colour. One number drives the shape, the fill and the label together, so the
 * colour travels with the shape rather than switching at the end. [many]: one of several that can be
 * on together, rather than one of a choice.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphButton(
    label: String,
    description: String,
    picked: Boolean,
    shape: RoundedPolygon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    segment: Segment = Segment.Middle,
    many: Boolean = false,
    accent: Color = MaterialTheme.colorScheme.primary,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    beat: Beat,
) {
    val scheme = MaterialTheme.colorScheme
    val centre = remember { floatArrayOf(0f) }
    val swell by animateFloatAsState(if (picked) 1f else 0f, Motion.small(), label = "mathPick")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val target = shape
    // A new star morphs from the last one; picking swells from the segment into whichever is current.
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val change = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (to === target) return@LaunchedEffect
        from = to
        to = target
        change.snapTo(0f)
        change.animateTo(1f, Motion.move())
    }
    val morph = remember(segment, rtl, to) { Morph(segmentPolygon(segment, rtl), to) }
    val starMorph = remember(from, to) { Morph(from, to) }
    val path = remember { Path() }
    val labelColour = lerp(scheme.onSurfaceVariant, onAccent, swell)
    val ripple = ripple(color = labelColour)
    val press = if (many) {
        Modifier.toggleable(value = picked, interactionSource = null, indication = ripple, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.selectable(selected = picked, interactionSource = null, indication = ripple, role = Role.RadioButton, onClick = onClick)
    }
    fun angle() = if (swell > 0f) beat.turn() * swell else 0f
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(ButtonSize)
            .onGloballyPositioned { centre[0] = it.positionInWindow().x + it.size.width / 2f }
            // The label bobs with its shape but does not turn with it, as the beads' icons do.
            .graphicsLayer { translationY = beat.bob(centre[0], BeadBob.toPx(), BeadWavelength.toPx()) * swell }
            .drawBehind {
                val changing = change.value
                if (swell >= 1f && changing < 1f) starMorph.toPath(changing, path) else morph.toPath(swell, path)
                withTransform({
                    rotate(angle(), pivot = center)
                    scale(size.width, size.height, pivot = Offset.Zero)
                }) {
                    drawPath(path, lerp(scheme.surfaceVariant, accent, swell))
                }
            },
    ) {
        // The ripple, cut to the shape just drawn: drawn after it, so `path` is this frame's.
        Box(
            Modifier
                .matchParentSize()
                .drawWithContent {
                    val w = size.width
                    val h = size.height
                    val angle = angle()
                    withTransform({
                        rotate(angle, pivot = center)
                        scale(w, h, pivot = Offset.Zero)
                    }) {
                        clipPath(path) {
                            // Back to the box's own space for the ripple, which knows where the finger went.
                            withTransform({
                                scale(1f / w, 1f / h, pivot = Offset.Zero)
                                rotate(-angle, pivot = Offset(w / 2f, h / 2f))
                            }) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                }
                .then(press)
                .semantics { contentDescription = description },
        )
        Text(label, style = MaterialTheme.typography.labelLarge, color = labelColour)
    }
}

/** A segment of a connected group, in a unit square, clockwise from the top right as Material's shapes run. */
private fun segmentPolygon(segment: Segment, rtl: Boolean): RoundedPolygon {
    val outer = CornerRounding(0.5f)
    val inner = CornerRounding(InnerCorner)
    val startOuter = segment == Segment.Leading
    val endOuter = segment == Segment.Trailing
    val leftOuter = if (rtl) endOuter else startOuter
    val rightOuter = if (rtl) startOuter else endOuter
    val left = if (leftOuter) outer else inner
    val right = if (rightOuter) outer else inner
    return RoundedPolygon(
        vertices = floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f),
        perVertexRounding = listOf(right, right, left, left),
    )
}

private fun segmentShape(segment: Segment): RoundedCornerShape {
    val outer = CornerSize(50)
    val inner = CornerSize(InnerCorner * 100)
    return when (segment) {
        Segment.Leading -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
        Segment.Trailing -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
        Segment.Middle -> RoundedCornerShape(inner)
    }
}

private val MathOperation.symbol: String
    get() = when (this) {
        MathOperation.Add -> "+"
        MathOperation.Subtract -> "−"
        MathOperation.Multiply -> "×"
    }

private val MathOperation.labelRes: Int
    get() = when (this) {
        MathOperation.Add -> R.string.ring_math_add
        MathOperation.Subtract -> R.string.ring_math_subtract
        MathOperation.Multiply -> R.string.ring_math_multiply
    }

/**
 * The beads' beat, so picked choices turn and bob with them. [swing] calms the bob under a finger;
 * [live] settles both while the sums are off.
 */
private class Beat(val frameMs: () -> Long, val swing: () -> Float, val live: () -> Float) {
    /** Half a turn either way of upright, so settling or swelling in never passes a wrap. */
    fun turn(): Float = ((360f * (frameMs() % TurnMs) / TurnMs + 180f) % 360f - 180f) * live()

    /** sin(kx − ωt): the wave runs left to right, as along the beads' row. */
    fun bob(x: Float, amplitude: Float, wavelength: Float): Float {
        val phase = 2f * PI.toFloat() * (frameMs() % WaveMs) / WaveMs
        return amplitude * swing() * live() * sin(2f * PI.toFloat() * x / wavelength - phase)
    }
}

/**
 * Laid out [BobRoom] shorter above and below than what it wraps, which pads itself by as much: a layer
 * just inside (a fade, the edge fade) draws offscreen no bigger than its box, and would cut a picked
 * choice bobbing and turning past the row. Nothing around it moves.
 */
private fun Modifier.bobRoom(): Modifier = layout { measurable, constraints ->
    val extra = BobRoom.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = 2 * extra))
    layout(placeable.width, (placeable.height - 2 * extra).coerceAtLeast(0)) { placeable.place(0, -extra) }
}

/** A bob, and a turning point's reach past its box. */
private val BobRoom = 6.dp

private object SidesOnly : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val far = 4f * size.height
        return Outline.Rectangle(Rect(0f, -far, size.width, size.height + far))
    }
}

/**
 * The problems as a whole, as hostile as they are hard: a rung of [SoftLadder] without ×, which only
 * gets so hard, or of [PointedLadder] with it.
 */
private fun AlarmMath.onShape(): RoundedPolygon {
    val level = difficultyLevel()
    val pointed = MathOperation.Multiply in clamped().operations
    val ladder = if (pointed) PointedLadder else SoftLadder
    val top = if (pointed) 1f else HardestWithoutMultiply
    return ladder[(level / top * ladder.size).toInt().coerceIn(0, ladder.lastIndex)]
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val SoftLadder = listOf(MaterialShapes.Circle, MaterialShapes.Cookie4Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Puffy)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val PointedLadder = listOf(
    MaterialShapes.Sunny, MaterialShapes.VerySunny, MaterialShapes.SoftBurst, MaterialShapes.Burst, MaterialShapes.Boom,
)

private val HardestWithoutMultiply = AlarmMath(
    digits = AlarmMath.DigitRange.last,
    count = AlarmMath.CountRange.last,
    operations = setOf(MathOperation.Add, MathOperation.Subtract),
).difficultyLevel()

/**
 * Each its own symbol, told apart by character rather than angle, since they turn: + soft and blunt,
 * × pointed, − a dash. All within the circle the button turns in.
 */
private val MathOperation.shape: RoundedPolygon
    get() = when (this) {
        MathOperation.Add -> PlusShape
        MathOperation.Subtract -> MinusShape
        MathOperation.Multiply -> TimesShape
    }

private val PlusShape: RoundedPolygon = run {
    val w = 0.2f
    val lo = 0.5f - w
    val hi = 0.5f + w
    // Clockwise from the top arm's right edge; round arm ends keep it inside the circle as it turns.
    val vertices = floatArrayOf(
        hi, 0f, hi, lo, 1f, lo, 1f, hi, hi, hi, hi, 1f,
        lo, 1f, lo, hi, 0f, hi, 0f, lo, lo, lo, lo, 0f,
    )
    val end = CornerRounding(w)
    val inner = CornerRounding(0.06f)
    RoundedPolygon(
        vertices = vertices,
        perVertexRounding = listOf(end, inner, end, end, inner, end, end, inner, end, end, inner, end),
    )
}

private val MinusShape = RoundedPolygon(
    vertices = floatArrayOf(1f, 0.25f, 1f, 0.75f, 0f, 0.75f, 0f, 0.25f),
    rounding = CornerRounding(0.25f),
)

/** Four sharp points on the diagonals, upright at rest. */
private val TimesShape: RoundedPolygon = run {
    val inner = 0.45f
    val vertices = FloatArray(16)
    for (k in 0 until 8) {
        val angle = PI.toFloat() / 4f * k
        val radius = if (k % 2 == 1) 0.5f else 0.5f * inner
        vertices[2 * k] = 0.5f + radius * cos(angle)
        vertices[2 * k + 1] = 0.5f + radius * sin(angle)
    }
    RoundedPolygon(
        vertices = vertices,
        perVertexRounding = List(8) { if (it % 2 == 1) CornerRounding(0.03f) else CornerRounding(0.08f) },
    )
}

/** Soft to pointed; the hard end jagged once × is in, soft without. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun digitsShape(digits: Int, jagged: Boolean): RoundedPolygon = when (digits) {
    1 -> MaterialShapes.Clover4Leaf
    2 -> MaterialShapes.Flower
    3 -> if (jagged) MaterialShapes.Burst else MaterialShapes.SoftBurst
    else -> if (jagged) MaterialShapes.Boom else MaterialShapes.SoftBoom
}

/** Nearly circles: another problem adds little. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val CountShapes = listOf(MaterialShapes.Cookie6Sided, MaterialShapes.Cookie7Sided, MaterialShapes.Cookie9Sided)

/** Picked in a plain choice: fully round, as Material's connected buttons are. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val RoundShape = MaterialShapes.Circle

/** A segment's inner corners, as a share of its side. */
private const val InnerCorner = 0.2f
private val ButtonSize = 40.dp
private val ChevronWidth = 32.dp
private val ConnectedGap = 2.dp
private val GroupGap = 8.dp
private val StripSidePadding = 4.dp
