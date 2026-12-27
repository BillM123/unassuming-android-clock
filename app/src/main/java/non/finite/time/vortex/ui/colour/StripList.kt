package non.finite.time.vortex.ui.colour

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import non.finite.time.vortex.ui.layout.fadingEdges

/**
 * The scrolling list a strip of chips is: from the corner outwards, fading at an edge it continues
 * past. A list and not a plain row, which wider than its room draws chips that show but cannot be
 * tapped.
 */
@Composable
internal fun StripList(
    vertical: Boolean,
    count: Int,
    modifier: Modifier = Modifier,
    chip: @Composable (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val items: LazyListScope.() -> Unit = { items(count, key = { it }) { chip(it) } }
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "stripBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "stripAfter")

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
            // At the corner's end when the chips are too few to fill the row.
            horizontalArrangement = Arrangement.spacedBy(SwatchGap, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = stripPadding(vertical = false),
            content = items,
        )
    }
}
