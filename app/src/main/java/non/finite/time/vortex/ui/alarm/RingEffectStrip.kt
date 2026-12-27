package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import non.finite.time.vortex.ui.layout.FrameLoop
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget

/** An alarm's ring-screen effect and how to change it; [background] is what the chips draw it over. */
class RingEffectChoice(
    /** An effect's key, or null for none. */
    val key: String?,
    val background: String?,
    val onSet: (String?) -> Unit,
    val pureBackground: Boolean,
)

val LocalRingEffect = compositionLocalOf<RingEffectChoice?> { null }

/**
 * None, then the effects, each a small live preview over the alarm's own background, its whole
 * journey over and over, as the background strip's chips are. A pick applies at once.
 */
@Composable
internal fun AnimatedVisibilityScope.RingEffectStrip(modifier: Modifier = Modifier) {
    val choice = LocalRingEffect.current ?: return
    val chosen = ringEffectFor(choice.key, choice.background)
    val options: List<RingEffect?> = listOf(null) + RingEffects
    val centre = remember { options.indexOf(chosen).coerceAtLeast(0) }
    val reach = maxOf(centre, options.lastIndex - centre)
    var frameMs by remember { mutableLongStateOf(0L) }
    FrameLoop { frameMs = it }
    val seed = LocalTimerColour.current?.colour
    val night = timerColorSchemeTarget(seed, choice.pureBackground, darkTheme = true)
    val day = timerColorSchemeTarget(seed, choice.pureBackground, darkTheme = false)
    val phone = MaterialTheme.colorScheme
    val background = remember(choice.background) { ringBackgroundFor(choice.background) }

    @Composable
    fun Chip(index: Int) {
        val (enter, exit) = arrivingSpec(index, centre, reach, vertical = false, leftToRight = true)
        val effect = options[index]
        val selected = effect == chosen
        val description = stringResource(effect?.labelRes ?: R.string.ring_effect_none)
        Surface(
            selected = selected,
            onClick = { choice.onSet(effect?.key) },
            shape = CircleShape,
            // surfaceVariant rather than a surface container, which pure black flattens away.
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .animateEnterExit(enter = enter, exit = exit)
                .size(SwatchSize)
                .semantics { contentDescription = description },
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (effect == null) {
                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(20.dp))
                } else {
                    Canvas(modifier = Modifier.fillMaxSize().padding(PreviewInset).clip(CircleShape)) {
                        val progress = (frameMs % PreviewLoopMs) / PreviewLoopMs.toFloat()
                        val scheme = background.dayness(progress, photoLight = null)?.let { lerpScheme(night, day, it, contentWants(night, day, it)) } ?: phone
                        drawRect(scheme.background)
                        with(background) { draw(progress, scheme, frameMs * PreviewMotionSpeed, index.toLong(), null) }
                        with(effect) { draw(progress, scheme, frameMs * PreviewMotionSpeed, index.toLong()) }
                    }
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "effectsBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "effectsAfter")
    LazyRow(
        state = listState,
        modifier = modifier.stripHeadroom(vertical = false).fadingEdges({ beforeFade }, { afterFade }, vertical = false),
        horizontalArrangement = Arrangement.spacedBy(SwatchGap),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = stripPadding(vertical = false),
    ) {
        items(options.indices.toList(), key = { it }) { Chip(it) }
    }
}

/** As the background strip's previews: a journey of minutes in a few seconds, motion sped to show. */
private const val PreviewLoopMs = 6_000L
private const val PreviewMotionSpeed = 8L
private val PreviewInset = 5.dp
