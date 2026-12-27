package non.finite.time.vortex.ui.egg

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.delay
import non.finite.time.vortex.ui.overview.LocalFlyingTimer
import non.finite.time.vortex.ui.overview.flying
import non.finite.time.vortex.ui.overview.rememberFlightEnd
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.layout.FrameLoop
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.stopwatch.HiddenArcLooks
import non.finite.time.vortex.ui.stopwatch.HiddenArcTurnMs
import non.finite.time.vortex.ui.stopwatch.HiddenRing
import non.finite.time.vortex.ui.stopwatch.RingStrokeFraction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/**
 * What the app shows with every page switched off (the user's idea, 2026-11-08). Laid out as the clock
 * page is, so the dock still rises from it to reach Settings.
 *
 * Three lines in an empty circle. The two words fade out between 10s and 20s, leaving the face; from 15s
 * to 45s a ring fades in around it, turning in one of the hidden clock's looks, picked at random. Then,
 * under the ring, how long this screen has been looked at, every visit together.
 */
@Composable
fun EggScreen(
    /** Every earlier visit's looking, together. */
    seenMs: Long,
    /** More looking to add to it: some of this visit's, saved as it goes and when it ends. */
    onSeen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            TimerLayout(
                panelVisible = false,
                panelSide = PanelSide.Start,
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                clock = { StaringContest(seenMs, onSeen) },
                panel = {},
                // The stopwatch's spacing around its 72dp control: the row is the dock's handle.
                controls = { Spacer(Modifier.height(24.dp + 72.dp + 32.dp)) },
            )
        }
    }
}

@Composable
private fun StaringContest(seenMs: Long, onSeen: (Long) -> Unit) {
    // On the frame clock, so it stands still while the app is not drawn, and read only in the draw
    // phase below, so nothing recomposes as it runs.
    var startMs by remember { mutableLongStateOf(-1L) }
    var nowMs by remember { mutableLongStateOf(0L) }
    FrameLoop { frameMs ->
        if (startMs < 0) startMs = frameMs
        nowMs = frameMs
    }
    val sinceMs = { if (startMs < 0) 0L else (nowMs - startMs).coerceAtLeast(0L) }

    // The total as it stood on arriving: this visit's own saves are already counted in what is shown.
    val before = remember { seenMs }
    // Saved every few seconds and on leaving, so a process killed mid-stare loses only the last few.
    // The frame clock's time, so a locked screen is not looking.
    val save by rememberUpdatedState(onSeen)
    var savedMs by remember { mutableLongStateOf(0L) }
    fun saveUpTo(atMs: Long) {
        if (atMs > savedMs) save(atMs - savedMs)
        savedMs = maxOf(savedMs, atMs)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(SaveEveryMs)
            saveUpTo(sinceMs())
        }
    }
    DisposableEffect(Unit) { onDispose { saveUpTo(sinceMs()) } }
    // Recomposes once a second, as the count turns over, rather than on every frame the clock does.
    val seconds by remember { derivedStateOf { (before + sinceMs()) / 1_000L } }

    val look = remember { HiddenArcLooks.random().begin(Random.Default) }
    val from = remember { Random.nextFloat() * 360f }

    // Android's "remove animations": turning is the motion it avoids, so the ring breathes instead.
    var still by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = coroutineContext[MotionDurationScale]
        snapshotFlow { (scale?.scaleFactor ?: 1f) == 0f }.collect { still = it }
    }

    val track = MaterialTheme.colorScheme.surfaceVariant
    val arcs = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val diameter = minOf(maxWidth, maxHeight)
        Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = sinceMs()
                val ring = fade(t, RingInMs, RingFullMs)
                if (ring <= 0f) return@Canvas
                val stroke = size.minDimension * RingStrokeFraction
                val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
                val topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)
                val band = Stroke(width = stroke)
                drawArc(track, -90f, 360f, false, topLeft, arcSize, alpha = ring, style = band)
                if (still) {
                    val breath = (1f - cos(2f * PI.toFloat() * (from / 360f + t / BreathMs))) / 2f
                    drawArc(arcs, -90f, 360f, false, topLeft, arcSize, alpha = ring * (0.2f + 0.55f * breath), style = band)
                } else {
                    val hidden = HiddenRing(
                        centre = Offset(size.width / 2f, size.height / 2f),
                        radius = arcSize.width / 2f,
                        width = stroke,
                    )
                    with(look) { draw(hidden, from + t * 360f / HiddenArcTurnMs, arcs, ring) }
                }
            }

            // The face at the circle's very centre, the words stacked above it: once they fade, the ring
            // is centred on the face.
            val gap = with(LocalDensity.current) { 16.dp.roundToPx() }
            Layout(
                content = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer { alpha = 1f - fade(sinceMs(), WordsOutMs, WordsGoneMs) },
                    ) {
                        Text(
                            stringResource(R.string.egg_now_what),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(R.string.egg_staring_contest),
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    // The face flies to and from its overview row, as a timer's time does.
                    val end = rememberFlightEnd(LocalFlyingTimer.current)
                    Text(
                        Face,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = if (end != null) Modifier.flying(end) else Modifier,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val words = measurables[0].measure(loose)
                val face = measurables[1].measure(loose)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val faceTop = (constraints.maxHeight - face.height) / 2
                    face.place((constraints.maxWidth - face.width) / 2, faceTop)
                    words.place((constraints.maxWidth - words.width) / 2, faceTop - gap - words.height)
                }
            }
        }

        // Under the ring, once the ring has fully arrived. Where there is no room under it — beside
        // the dock in landscape, the ring is as tall as the space — as low as it fits.
        Text(
            stringResource(R.string.egg_looking_for, formatSeen(seconds)),
            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = minOf(diameter / 2 + 28.dp, maxHeight / 2 - 20.dp))
                .padding(horizontal = 24.dp)
                .graphicsLayer { alpha = fade(sinceMs(), CountInMs, CountFullMs) },
        )
    }
}

/** Hours, minutes and seconds; the hours keep counting past a day. */
private fun formatSeen(seconds: Long): String =
    "%02d:%02d:%02d".format(seconds / 3_600, seconds / 60 % 60, seconds % 60)

/** The face, here and on its overview row. */
internal const val Face = "(0_0)"

/** 0 before [fromMs], 1 after [toMs], eased between. */
private fun fade(t: Long, fromMs: Long, toMs: Long): Float =
    FastOutSlowInEasing.transform(((t - fromMs).toFloat() / (toMs - fromMs)).coerceIn(0f, 1f))

private const val WordsOutMs = 10_000L
private const val WordsGoneMs = 20_000L
private const val RingInMs = 15_000L
private const val RingFullMs = 45_000L
private const val BreathMs = 8_000f
private const val CountInMs = 45_000L
private const val CountFullMs = 50_000L
private const val SaveEveryMs = 10_000L
