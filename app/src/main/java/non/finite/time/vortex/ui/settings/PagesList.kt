package non.finite.time.vortex.ui.settings

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import non.finite.time.vortex.core.model.TimerKind

/** One page in the list: what it is, and whether it is on. */
class PageRow(val kind: TimerKind, val icon: ImageVector, val title: String, val on: Boolean)

/**
 * The pages, in the dock's order, each draggable by its handle and switched by the rest of its row.
 *
 * **Dragging moves only the order held here**; the stored order is written once, on the drop, so the
 * dock does not rearrange itself under every swap. The dragged row follows the finger above the others
 * while they slide aside into its old place, rather than the rows trading places in jumps. A screen
 * reader gets the same through "Move up" and "Move down" actions, since a drag is not something it can
 * make.
 */
@Composable
internal fun PagesList(
    pages: List<PageRow>,
    onSetOn: (TimerKind, Boolean) -> Unit,
    onReorder: (List<TimerKind>) -> Unit,
    /**
     * The segments' tint, at rest and lifted. Passed in rather than read from the theme, because pure
     * black flattens every surface role to black, and the group needs its tint to read as a group.
     */
    segment: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    segmentLifted: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val stored = pages.map { it.kind }
    // One state for the list's whole life, brought into line with the stored order only while nothing
    // is held. Remembered *by* the stored order, it was a new state after every drop, while each row's
    // drag handler kept writing to the one it started with: the screen drew the new order, the drag
    // moved the old, and a row snapped back at every neighbour it passed.
    var order by remember { mutableStateOf(stored) }
    val currentStored by rememberUpdatedState(stored)
    var dragging by remember { mutableStateOf<TimerKind?>(null) }
    LaunchedEffect(stored) { if (dragging == null) order = stored }
    val byKind = pages.associateBy { it.kind }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { (PageRowHeight + SegmentGap).toPx() }

    fun move(from: Int, to: Int): List<TimerKind> =
        order.toMutableList().apply { add(to, removeAt(from)) }.also { order = it }

    // Fixed height and no scrolling of its own: it sits inside the settings' scroll, and five rows are
    // all there is.
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(PageRowHeight * order.size + SegmentGap * (order.size - 1).coerceAtLeast(0)),
        verticalArrangement = Arrangement.spacedBy(SegmentGap),
        userScrollEnabled = false,
    ) {
        items(order, key = { it }) { kind ->
            val row = byKind[kind] ?: return@items
            val dragged = dragging == kind
            val at = order.indexOf(kind)
            PageRowItem(
                row = row,
                first = at == 0,
                last = at == order.lastIndex,
                onSetOn = onSetOn,
                handle = Modifier.pointerInput(kind) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = kind
                            dragOffset = 0f
                        },
                        onDragEnd = {
                            dragging = null
                            dragOffset = 0f
                            onReorder(order)
                        },
                        onDragCancel = {
                            dragging = null
                            dragOffset = 0f
                            order = currentStored
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragOffset += amount.y
                            var at = order.indexOf(kind)
                            // Past half a row, it takes the neighbour's place; the offset gives back
                            // that row's height so the row stays under the finger. A loop, so a fast
                            // flick passes several rows in one event.
                            while (dragOffset > rowPx / 2 && at < order.lastIndex) {
                                move(at, at + 1)
                                at++
                                dragOffset -= rowPx
                            }
                            while (dragOffset < -rowPx / 2 && at > 0) {
                                move(at, at - 1)
                                at--
                                dragOffset += rowPx
                            }
                            // Held inside the group: the first row cannot leave over the top, nor the
                            // last under the bottom, where it was clipped and lost from under the finger.
                            dragOffset = dragOffset.coerceIn(
                                if (at == 0) 0f else -rowPx / 2,
                                if (at == order.lastIndex) 0f else rowPx / 2,
                            )
                        },
                    )
                },
                moveActions = listOfNotNull(
                    CustomAccessibilityAction(stringResource(R.string.action_move_up)) {
                        val at = order.indexOf(kind)
                        if (at > 0) onReorder(move(at, at - 1))
                        at > 0
                    },
                    CustomAccessibilityAction(stringResource(R.string.action_move_down)) {
                        val at = order.indexOf(kind)
                        if (at < order.lastIndex) onReorder(move(at, at + 1))
                        at < order.lastIndex
                    },
                ),
                modifier = if (dragged) {
                    Modifier
                        .zIndex(1f)
                        .graphicsLayer {
                            translationY = dragOffset
                            shadowElevation = 8.dp.toPx()
                            shape = RoundedCornerShape(OuterRadius)
                            clip = true
                        }
                } else {
                    Modifier.animateItem()
                },
                lifted = dragged,
                colour = if (dragged) segmentLifted else segment,
            )
        }
    }
}

/**
 * One segment of the group: a tinted block, rounded strongly where it is the group's outer edge and
 * slightly where it meets a neighbour. The corners follow its place and ease there, so a row dragged
 * to the top rounds as it arrives; lifted, it rounds all over, a card picked up off the stack.
 */
@Composable
private fun PageRowItem(
    row: PageRow,
    first: Boolean,
    last: Boolean,
    onSetOn: (TimerKind, Boolean) -> Unit,
    handle: Modifier,
    moveActions: List<CustomAccessibilityAction>,
    modifier: Modifier,
    lifted: Boolean,
    colour: Color,
) {
    val top by animateDpAsState(if (first || lifted) OuterRadius else InnerRadius, label = "segmentTop")
    val bottom by animateDpAsState(if (last || lifted) OuterRadius else InnerRadius, label = "segmentBottom")
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    // The switch's press, drawn over the whole segment, handle included: the segment is the one
    // thing being pressed, though the handle is kept out of the target so a drag never flips it.
    val presses = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(PageRowHeight)
            .clip(shape)
            .background(colour)
            .indication(presses, ripple())
            .semantics { customActions = moveActions },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The handle is its own target, outside the toggle, so a drag never flips the switch.
        Box(
            modifier = handle.size(width = 56.dp, height = PageRowHeight).padding(start = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.DragHandle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .toggleable(
                    value = row.on,
                    interactionSource = presses,
                    indication = null,
                    role = Role.Switch,
                    onValueChange = { onSetOn(row.kind, it) },
                )
                .padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(row.icon, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Text(row.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(checked = row.on, onCheckedChange = null)
        }
    }
}

private val PageRowHeight = 56.dp
private val SegmentGap = 2.dp
private val OuterRadius = 20.dp
private val InnerRadius = 4.dp
