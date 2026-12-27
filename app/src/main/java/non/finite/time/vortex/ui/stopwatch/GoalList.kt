package non.finite.time.vortex.ui.stopwatch

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedContent
import non.finite.time.vortex.ui.layout.fadingEdges // [flip3]
import non.finite.time.vortex.ui.layout.rememberReading
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource

/**
 * The goals for this stopwatch, in the panel the laps otherwise occupy (PLAN §13b.4).
 *
 * Rows are targets, ascending — free, since [Goals] is sorted by construction — each with a tick when
 * it has been reached, a cross that deletes it, and a tap that **edits** it (PLAN §13e.2): the picker
 * opens on the goal's own value, so a target set a minute short is corrected rather than deleted and
 * set again.
 *
 * **Reached is shown even under a hidden clock** (§13.9f). §13b.4 originally obscured it, on the
 * grounds that a list saying the first two are met and the third is not has bracketed the elapsed time
 * between two numbers on screen. That is true and was too cautious: the bracket is between the user's
 * *own* targets and requires them to remember what they set, which is a different thing from reading
 * the digits. What stage 7 withholds is the number, not the goals.
 */
@Composable
internal fun GoalList(
    goals: Goals,
    state: StopwatchState,
    timeSource: TimeSource,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reachedCount by rememberReachedCount(goals, state, timeSource)
    val listState = rememberLazyListState()

    // [ui] The same fading edges the lap list has. It is the only thing saying a list continues past
    // its cap, and having it on one of the two panels and not the other was what made the swap read
    // as two different surfaces rather than one panel changing contents.
    val topFade by animateFloatAsState(
        targetValue = if (listState.canScrollBackward) 1f else 0f,
        label = "goalTopFade",
    )
    val bottomFade by animateFloatAsState(
        targetValue = if (listState.canScrollForward) 1f else 0f,
        label = "goalBottomFade",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f, fill = false)
                .fadingEdges(topFade, bottomFade),
        ) {
            items(goals.targetsMs, key = { it }) { target ->
                GoalRow(
                    targetMs = target,
                    // Positional rather than a second elapsed comparison: the list is ascending, so
                    // the first `reachedCount` of them are exactly the reached ones. One read of the
                    // clock for the whole list instead of one per row.
                    reached = goals.targetsMs.indexOf(target) < reachedCount,
                    onEdit = { onEdit(target) },
                    onRemove = { onRemove(target) },
                    modifier = Modifier.animateItem(),
                )
                HorizontalDivider(thickness = 1.dp)
            }
        }

        // [ui] Below the list, not in it. As a row it scrolled away with the goals, which is wrong
        // twice over: it is an action rather than an entry, and it is the thing you reach for when
        // the list is *long* — exactly when scrolling had hidden it.
        AddGoalRow(onClick = onAdd)
    }
}

@Composable
private fun GoalRow(
    targetMs: Long,
    reached: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // [ui] Reached rows step back rather than lighting up: what the user is looking for in this list
    // is the goals still ahead, and the met ones are history. Dimming is also what makes the tick
    // legible without a second colour.
    val alpha by animateFloatAsState(
        targetValue = if (reached) 0.55f else 1f,
        label = "goalRowAlpha",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(GoalRowHeight)
            // The whole row rather than the pencil (PLAN §13e.2): a 15dp glyph is a hint about what
            // the row does, not a target to hit, and a second tappable thing beside the delete cross
            // is how a mis-tap deletes a goal someone meant to edit.
            .clickable(onClickLabel = stringResource(R.string.goal_edit), onClick = onEdit)
            .graphicsLayer { this.alpha = alpha },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // [ui] The glyph swaps in place. A goal being reached is the one moment this row changes at
        // all, so it is worth the animation — and scaling rather than crossfading says the mark was
        // *made* rather than that one icon dissolved into another.
        AnimatedContent(
            targetState = reached,
            transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
            label = "goalReached",
        ) { met ->
            Icon(
                imageVector = if (met) Icons.Filled.Check else Icons.Filled.RadioButtonUnchecked,
                contentDescription = stringResource(if (met) R.string.goal_reached else R.string.goal_not_reached),
                modifier = Modifier.size(20.dp),
                tint = if (met) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        // [ui] The pencil rides with the number rather than sitting at the far end of the row, which
        // is why the weight is on this pair and not on the text. Beside the value it is a mark on the
        // thing it edits; against the right edge — half a screen away in landscape — it would read as
        // a button belonging to the row's controls, which is exactly what it is not.
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatElapsedCoarse(targetMs),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            )
            Icon(
                imageVector = Icons.Filled.Edit,
                // Named by the row's own click label instead: to a screen reader this glyph is not a
                // separate thing to be told about.
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.goal_delete),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The last row, always present.
 *
 * A row rather than a floating button because it is also the **empty state**: a stopwatch with no
 * goals shows exactly this and nothing else, so the panel says what it is for instead of being blank.
 */
@Composable
private fun AddGoalRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(GoalRowHeight)
            .clickable(onClick = onClick)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.goal_add),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * How many goals are reached, recomposing only when that *changes*.
 *
 * The list needs a live answer and must not become a second per-frame reader — that is the trap
 * `ElapsedDisplay` exists to contain, and a list redrawn sixty times a second would be a worse
 * offender than the clock because it has rows. So the frame clock is read here in the producer, where
 * it costs a few comparisons, and the value is only written when it moves. Within a run that happens
 * once per goal.
 */
@Composable
internal fun rememberReachedCount(
    goals: Goals,
    state: StopwatchState,
    timeSource: TimeSource,
): State<Int> = rememberReading(
    goals,
    state,
    take = { goals.reachedCountAt(state.elapsedMsAt(timeSource.elapsedRealtimeMs())) },
) {
    // A paused stopwatch crosses nothing, so there is nothing to watch for.
    if (state.isRunning) while (true) withFrameMillis { update() }
}

private val GoalRowHeight = 44.dp
