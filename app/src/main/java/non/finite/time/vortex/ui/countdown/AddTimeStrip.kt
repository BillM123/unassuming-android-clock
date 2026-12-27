package non.finite.time.vortex.ui.countdown

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.layout.fadingEdges
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreTime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.core.model.CountdownAddSteps
import non.finite.time.vortex.ui.colour.stripHeadroom
import non.finite.time.vortex.ui.colour.stripPadding
import non.finite.time.vortex.ui.colour.SwatchGap
import non.finite.time.vortex.ui.colour.SwatchSize
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.stopwatch.formatAddStep
import non.finite.time.vortex.ui.theme.Motion

/** A countdown's add-time step and how to change it. Provided by its page, as the colour is by the pager. */
class AddTimeStep(
    val stepMs: Long,
    val onSet: (Long) -> Unit,
    /** The last step made on the picker, offered back after a preset replaces it. */
    val custom: Long?,
    /** Opens the picker, on [custom] or the current step. */
    val onMakeCustom: () -> Unit,
)

val LocalAddTimeStep = compositionLocalOf<AddTimeStep?> { null }

/** The tile on a countdown's corner back that opens [AddTimeStrip]. Filled while the strip is out. */
@Composable
internal fun AddTimeButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (open) R.string.countdown_add_step_close else R.string.countdown_add_step_open)
    ToggleTile(label = label, checked = open, onClick = onClick, modifier = modifier) {
        Icon(Icons.Filled.MoreTime, contentDescription = label)
    }
}

/**
 * What the add-time button adds, chosen from a strip that unrolls where the colours do and arrives the
 * same way, from the current choice outwards. Smallest nearest the corner, and the custom step last,
 * as the colours keep theirs apart from the presets. A pick applies at once and the strip stays open.
 */
@Composable
internal fun AnimatedVisibilityScope.AddTimeStrip(vertical: Boolean, modifier: Modifier = Modifier) {
    val step = LocalAddTimeStep.current ?: return
    val customIndex = CountdownAddSteps.size
    val centre = remember {
        CountdownAddSteps.indexOf(step.stepMs).takeIf { it >= 0 } ?: customIndex
    }
    val reach = maxOf(centre, customIndex - centre)

    @Composable
    fun Chip(index: Int) {
        val (enter, exit) = arrivingSpec(index, centre, reach, vertical)
        val motion = Modifier.animateEnterExit(enter = enter, exit = exit)
        if (index == customIndex) {
            val custom = step.custom
            StepChip(
                label = custom?.let { formatAddStep(it) },
                selected = custom != null && step.stepMs == custom && custom !in CountdownAddSteps,
                onClick = {
                    custom?.let { if (step.stepMs != it) step.onSet(it) }
                    step.onMakeCustom()
                },
                description = custom?.let { stringResource(R.string.countdown_add_step_custom_set, formatAddStep(it)) }
                    ?: stringResource(R.string.countdown_add_step_custom),
                pencil = true,
                modifier = motion,
            )
        } else {
            val ms = CountdownAddSteps[index]
            StepChip(
                label = formatAddStep(ms),
                selected = ms == step.stepMs,
                onClick = { step.onSet(ms) },
                description = stringResource(R.string.countdown_add, formatAddStep(ms)),
                modifier = motion,
            )
        }
    }

    // A scrolling list, as the colour strip is, not a plain row: a row wider than the room under the
    // corner draws its far chips past its own edge, where they show but cannot be tapped.
    val listState = rememberLazyListState()
    val items: LazyListScope.() -> Unit = {
        items((0..customIndex).toList(), key = { it }) { Chip(it) }
    }
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "stepsBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "stepsAfter")

    if (vertical) {
        LazyColumn(
            state = listState,
            modifier = modifier.stripHeadroom(vertical = true).fadingEdges({ beforeFade }, { afterFade }, vertical = true),
            verticalArrangement = Arrangement.spacedBy(SwatchGap),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = stripPadding(vertical = true),
            content = items,
        )
    } else {
        // From the corner leftwards, as the colour strip's reversed row is.
        LazyRow(
            state = listState,
            modifier = modifier.stripHeadroom(vertical = false).fadingEdges({ afterFade }, { beforeFade }, vertical = false),
            reverseLayout = true,
            horizontalArrangement = Arrangement.spacedBy(SwatchGap),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = stripPadding(vertical = false),
            content = items,
        )
    }
}

/** A strip's text chip; the usage ranges are drawn with it too. */
@Composable
internal fun StepChip(
    label: String?,
    selected: Boolean,
    onClick: () -> Unit,
    description: String,
    modifier: Modifier,
    pencil: Boolean = false,
    restWidth: Dp = StepChipWidth,
) {
    // The custom chip grows to take its amount and shrinks back without one, rather than switching size.
    val width by animateDpAsState(
        targetValue = if (pencil && label != null) CustomChipWidth else restWidth,
        animationSpec = tween(ChipMs, easing = FastOutSlowInEasing),
        label = "stepChipWidth",
    )
    Surface(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        // surfaceVariant rather than a surface container, which pure black flattens away.
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .height(SwatchSize)
            .width(width)
            .semantics { contentDescription = description },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pencil) Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            AnimatedContent(
                targetState = label,
                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) using SizeTransform(clip = false) },
                label = "stepChipLabel",
            ) { shown -> if (shown != null) Text(shown, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

internal val StepChipWidth = 48.dp
private val CustomChipWidth = 76.dp

// The colour strip's swatch length.
private const val ChipMs = Motion.SmallMs
