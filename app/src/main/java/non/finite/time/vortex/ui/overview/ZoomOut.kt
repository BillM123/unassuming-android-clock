package non.finite.time.vortex.ui.overview

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import non.finite.time.vortex.ui.layout.TileLabel

/**
 * What the corner's zoom-out button does, or null while there is no overview to go to (many timers
 * off). Provided by the pager for every page, so no screen is handed it — the same way the dock's
 * state reaches the controls row.
 */
internal val LocalZoomOut = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Up a level, to the overview (PLAN §9c). A stand-in for step 5's pinch, which replaces it rather than
 * joining it. Emits nothing while there is nowhere to go, so the corner keeps no gap for it.
 *
 * Filled in the FAB's container colour, as the flip arrow is: both are about the corner rather than
 * this timer's state.
 */
@Composable
internal fun ZoomOutButton(modifier: Modifier = Modifier) {
    val zoomOut = LocalZoomOut.current ?: return
    val container = FloatingActionButtonDefaults.containerColor

    TileLabel(text = stringResource(R.string.overview_all_timers), modifier = modifier) {
        FilledIconButton(
            onClick = zoomOut,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = container,
                contentColor = contentColorFor(container),
            ),
        ) {
            Icon(imageVector = Icons.Filled.ZoomOutMap, contentDescription = stringResource(R.string.overview_show_all))
        }
    }
}
