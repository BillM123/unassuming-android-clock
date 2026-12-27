package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.R
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.colour.stripHeadroom
import non.finite.time.vortex.ui.colour.stripPadding
import non.finite.time.vortex.ui.colour.SwatchGap
import non.finite.time.vortex.ui.colour.SwatchSize
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.layout.fadingEdges

/** An alarm's ring look and how to change it. Provided by its page, as a countdown's add-time step is. */
class RingLookChoice(
    /** A look's key, [SurpriseRingLook], or null for the default. */
    val key: String?,
    val onSet: (String) -> Unit,
    /** For the previews' clock. */
    val timeSource: TimeSource,
)

val LocalRingLook = compositionLocalOf<RingLookChoice?> { null }

/**
 * The looks, each a small live preview starting over every few seconds so the whole of it shows, then
 * "surprise me" last, apart from them as the colours keep their custom one. Unrolls from the current
 * choice outwards; a pick applies at once and the strip stays open.
 */
@Composable
internal fun AnimatedVisibilityScope.RingLookStrip(modifier: Modifier = Modifier) {
    val choice = LocalRingLook.current ?: return
    val surpriseIndex = RingLooks.size
    val chosen = choice.key ?: DefaultRingLook.key
    val centre = remember {
        if (chosen == SurpriseRingLook) surpriseIndex else RingLooks.indexOfFirst { it.key == chosen }.coerceAtLeast(0)
    }
    val reach = maxOf(centre, surpriseIndex - centre)
    // Shared, so the previews keep step with each other.
    val startedAt = remember { choice.timeSource.wallClockMs() }

    @Composable
    fun Chip(index: Int) {
        val (enter, exit) = arrivingSpec(index, centre, reach, vertical = false, leftToRight = true)
        val motion = Modifier.animateEnterExit(enter = enter, exit = exit)
        val surprise = index == surpriseIndex
        val key = if (surprise) SurpriseRingLook else RingLooks[index].key
        val selected = key == chosen
        val description = stringResource(if (surprise) R.string.ring_look_surprise else RingLooks[index].labelRes)
        Surface(
            selected = selected,
            onClick = { choice.onSet(key) },
            shape = CircleShape,
            // surfaceVariant rather than a surface container, which pure black flattens away.
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = motion
                .size(SwatchSize)
                .semantics { contentDescription = description },
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (surprise) {
                    Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                } else if (RingLooks[index] == NoRingLook) {
                    // Nothing to preview: the sign for none.
                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(20.dp))
                } else {
                    RingLookDisplay(
                        look = RingLooks[index],
                        startedAtWallMs = startedAt,
                        timeSource = choice.timeSource,
                        buildMs = PreviewLoopMs,
                        looping = true,
                        strokeFraction = PreviewStrokeFraction,
                        modifier = Modifier.fillMaxSize().padding(2.dp),
                    )
                }
            }
        }
    }

    // A scrolling list, as the colour strip is: a plain row wider than the room would draw chips that
    // show but cannot be tapped.
    val listState = rememberLazyListState()
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "looksBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "looksAfter")
    LazyRow(
        state = listState,
        modifier = modifier.stripHeadroom(vertical = false).fadingEdges({ beforeFade }, { afterFade }, vertical = false),
        horizontalArrangement = Arrangement.spacedBy(SwatchGap),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = stripPadding(vertical = false),
    ) {
        items((0..surpriseIndex).toList(), key = { it }) { Chip(it) }
    }
}

/** Long enough to see a look build, short enough to watch it again. */
private const val PreviewLoopMs = 8_000L
private const val PreviewStrokeFraction = 0.08f
