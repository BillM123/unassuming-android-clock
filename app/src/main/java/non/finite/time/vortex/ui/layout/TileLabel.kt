package non.finite.time.vortex.ui.layout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import non.finite.time.vortex.ui.theme.Motion
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A small dot on a tile's top-end corner while [shown]: something behind it differs from the other
 * alarms at its time (PLAN §21). Grows in and out; drawn, so it moves nothing.
 */
@Composable
internal fun Modifier.cornerBadge(shown: Boolean): Modifier {
    val scale = animateFloatAsState(if (shown) 1f else 0f, Motion.small(), label = "cornerBadge")
    val colour = MaterialTheme.colorScheme.error
    return drawWithContent {
        drawContent()
        val s = scale.value
        if (s > 0f) {
            val radius = BadgeRadius.toPx()
            val inset = BadgeInset.toPx() + radius
            drawCircle(colour, radius * s, center = Offset(size.width - inset, inset))
        }
    }
}

private val BadgeRadius = 4.dp
private val BadgeInset = 4.dp

/** Whether the corner's tiles run down the page's side rather than along its top. Set by `TimerCorner`. */
internal val LocalCornerIsColumn = compositionLocalOf { false }

/**
 * A corner tile's name, shown on a long press: a tile is a glyph alone, and nothing else says what an
 * unfamiliar one is for. [text] says what pressing does, in a couple of words, as the tile's
 * description does at length.
 *
 * **Every tile's label is this one**, so how a label looks and where it stands is decided here alone.
 * Under the tile along the top of the page; in a column, where under it is the next tile, beside it
 * towards the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TileLabel(text: String, modifier: Modifier = Modifier, tile: @Composable () -> Unit) {
    val beside = LocalCornerIsColumn.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            if (beside) TooltipAnchorPosition.Start else TooltipAnchorPosition.Below,
        ),
        tooltip = {
            // A pill in a tile's own fill when off, so it reads as that tile's: Material's is a
            // square-cornered inverse, light in a dark theme. The scheme's pair, which keeps the
            // text's contrast whatever the timer's colour.
            PlainTooltip(
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                // Past the tooltip's own 8dp, which leaves the letters in the round of the ends.
                Text(
                    text,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = tile,
    )
}

/**
 * A corner toggle with its [label]: tonal, and filled while [checked] — the one language every toggle
 * in the corner says its state in.
 */
@Composable
internal fun ToggleTile(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    TileLabel(label, modifier) {
        FilledTonalIconToggleButton(checked = checked, onCheckedChange = { onClick() }, content = icon)
    }
}
