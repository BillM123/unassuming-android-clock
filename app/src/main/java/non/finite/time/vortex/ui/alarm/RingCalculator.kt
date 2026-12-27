package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.launch
import non.finite.time.vortex.R
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.MathOperation
import non.finite.time.vortex.core.model.Sum
import non.finite.time.vortex.core.model.makeSums
import kotlin.random.Random

/**
 * What a ring asking for sums keeps under its screen: pulled up, the screen catches above it and holds,
 * uncovering it. Sums one at a time, typed on its own keypad (the phone's keyboard is unreliable over a
 * locked screen), each with [CountdownMs] to answer along the seam it meets the screen at, filled
 * again by every key. A wrong answer shakes and clears; a right one sends the next in from the right;
 * the last calls [onSolved]. The countdown running out calls [onTimeout].
 *
 * [uncovered]: whether the screen is up off it — its countdown runs only then, and starts afresh each
 * time it is uncovered again. [besideClock]: the landscape arrangement, the sum beside the keypad.
 */
@Composable
internal fun RingCalculator(
    math: AlarmMath,
    uncovered: Boolean,
    besideClock: Boolean,
    onSolved: () -> Unit,
    onTimeout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sums = remember(math) { math.makeSums(Random.Default) }
    var index by remember(sums) { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // The countdown, on the frame clock: every key puts it back to full.
    var nowMs by remember { mutableLongStateOf(0L) }
    var fromMs by remember { mutableLongStateOf(-1L) }
    var left by remember { mutableFloatStateOf(1f) }
    val timeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(uncovered) {
        if (!uncovered) {
            fromMs = -1L
            left = 1f
            return@LaunchedEffect
        }
        while (true) {
            val stop = withFrameMillis { frame ->
                nowMs = frame
                if (fromMs < 0) fromMs = frame
                left = (1f - (frame - fromMs) / CountdownMs.toFloat()).coerceIn(0f, 1f)
                left <= 0f
            }
            if (stop) {
                timeout()
                return@LaunchedEffect
            }
        }
    }

    fun press(key: Key) {
        fromMs = nowMs
        when (key) {
            is Key.Digit -> if (typed.length < MaxTyped) typed += key.digit
            Key.Delete -> typed = typed.dropLast(1)
            Key.Check -> {
                val sum = sums[index]
                if (typed.toIntOrNull() == sum.answer) {
                    typed = ""
                    if (index == sums.lastIndex) onSolved() else index++
                } else {
                    typed = ""
                    scope.launch {
                        shake.snapTo(0f)
                        shake.animateTo(0f, keyframes { durationMillis = ShakeMs; 12f at 60; -10f at 130; 6f at 200; -3f at 260 })
                    }
                }
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .background(scheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        // The seam: how long is left to answer, along the edge the screen lifted off.
        Canvas(Modifier.fillMaxWidth().height(SeamHeight).align(Alignment.TopStart)) {
            val y = size.height / 2f
            drawLine(scheme.primary, Offset(0f, y), Offset(size.width * left, y), strokeWidth = size.height, cap = StrokeCap.Round)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
            val sumArea: @Composable (Modifier) -> Unit = { areaModifier ->
                Column(areaModifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (sums.size > 1) Progress(index, sums.size)
                    AnimatedContent(
                        targetState = index,
                        transitionSpec = { slideInHorizontally { it } togetherWith slideOutHorizontally { -it } },
                        label = "nextSum",
                    ) { shown ->
                        Text(
                            sums[shown].written(),
                            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    Text(
                        typed.ifEmpty { "?" },
                        style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (typed.isEmpty()) scheme.onSurfaceVariant else scheme.primary,
                        maxLines = 1,
                        modifier = Modifier
                            .graphicsLayer { translationX = shake.value * density }
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            val width = maxWidth
            val height = maxHeight
            if (besideClock) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    sumArea(Modifier.weight(1f).fillMaxHeight())
                    Keypad(keySize(width / 2, height), ::press)
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    sumArea(Modifier.weight(1f).fillMaxWidth())
                    Keypad(keySize(width, height * KeypadShare), ::press)
                }
            }
        }
    }
}

private sealed interface Key {
    data class Digit(val digit: Char) : Key
    data object Delete : Key
    data object Check : Key
}

private val KeyRows: List<List<Key>> = listOf(
    listOf(Key.Digit('1'), Key.Digit('2'), Key.Digit('3')),
    listOf(Key.Digit('4'), Key.Digit('5'), Key.Digit('6')),
    listOf(Key.Digit('7'), Key.Digit('8'), Key.Digit('9')),
    listOf(Key.Delete, Key.Digit('0'), Key.Check),
)

/** As big as fits three across and four down, and no bigger than a comfortable key. */
private fun keySize(width: Dp, height: Dp): Dp = min(min((width - KeyGap * 2) / 3, (height - KeyGap * 3) / 4), MaxKey)

@Composable
private fun Keypad(size: Dp, onKey: (Key) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
        KeyRows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                row.forEach { key ->
                    val check = key == Key.Check
                    Surface(
                        onClick = { onKey(key) },
                        shape = CircleShape,
                        // surfaceVariant rather than a surface container, which pure black flattens away.
                        color = if (check) scheme.primary else scheme.surfaceVariant,
                        contentColor = if (check) scheme.onPrimary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(size),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            when (key) {
                                is Key.Digit -> Text(key.digit.toString(), style = MaterialTheme.typography.headlineSmall)
                                Key.Delete -> Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = stringResource(R.string.ring_math_delete))
                                Key.Check -> Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.ring_math_check))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Which sum of how many: a dot each, the ones done and the current one filled. */
@Composable
private fun Progress(index: Int, count: Int) {
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.ring_math_progress, index + 1, count)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.semantics { contentDescription = description }) {
        repeat(count) { i ->
            val filled by animateFloatAsState(if (i <= index) 1f else 0f, label = "sumDot")
            Box(
                Modifier
                    .size(8.dp)
                    .background(androidx.compose.ui.graphics.lerp(scheme.surfaceVariant, scheme.primary, filled), CircleShape),
            )
        }
    }
}

private fun Sum.written(): String {
    val symbol = when (operation) {
        MathOperation.Add -> "+"
        MathOperation.Subtract -> "−"
        MathOperation.Multiply -> "×"
    }
    return "$left $symbol $right"
}

/** How long each sum waits for a key before the ring gives up on it and snoozes. */
internal const val CountdownMs = 45_000L

/** How much of the screen a sum needs uncovered: the share the screen catches at above it. */
internal const val CalculatorShare = 0.6f
internal const val CalculatorShareBeside = 0.75f

/** Enough for the largest answer, 9999 × 9999, and no more. */
private const val MaxTyped = 8
private const val KeypadShare = 0.7f
private const val ShakeMs = 320
private val KeyGap = 12.dp
private val MaxKey = 72.dp
private val SeamHeight = 3.dp
