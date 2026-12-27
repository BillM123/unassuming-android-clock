package non.finite.time.vortex.ui.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp

/** The space a [BoxWithAnswer] has, for its question. */
internal class Space(val maxWidth: Dp, val maxHeight: Dp)

/**
 * [perf] A BoxWithConstraints whose contents are given one answer about the space rather than the
 * space, and recompose only when the answer changes.
 *
 * BoxWithConstraints recomposes everything inside it on every change of size. While the dock rises
 * the page is a little shorter each frame, and the whole page recomposed every frame to learn it was
 * still not side by side (PLAN §19).
 */
@Composable
internal fun <T> BoxWithAnswer(
    ask: Space.() -> T,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.(answer: T) -> Unit,
) {
    // Read through state, so new contents still reach the slot without a new answer.
    val currentContent by rememberUpdatedState(content)
    val currentAlignment by rememberUpdatedState(contentAlignment)
    val last = remember { LastAnswer<T>() }
    SubcomposeLayout(modifier) { constraints ->
        val space = Space(
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth.toDp() else Dp.Infinity,
            maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight.toDp() else Dp.Infinity,
        )
        val answer = space.ask()
        // The same lambda for the same answer: a slot recomposes only when handed a different one.
        val slot = last.contentFor(answer) { @Composable { Box(contentAlignment = currentAlignment) { currentContent(answer) } } }
        val placeables = subcompose(Unit, slot).map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        layout(width, height) { placeables.forEach { it.place(0, 0) } }
    }
}

private class LastAnswer<T> {
    private var answer: Any? = Unasked
    private var content: @Composable () -> Unit = {}

    fun contentFor(new: T, make: () -> @Composable () -> Unit): @Composable () -> Unit {
        if (new != answer) {
            answer = new
            content = make()
        }
        return content
    }

    private object Unasked
}
