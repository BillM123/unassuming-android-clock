package non.finite.time.vortex.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

/**
 * The app's few speeds. Things that move together read the same constant here, rather than each
 * holding a number that has to be kept equal to another file's by hand.
 *
 * All on the standard curve: an eased tween rather than a spring, which starts with a pause.
 */
object Motion {
    /** One thing sliding over or replacing another: a page, a panel, the dock, a level. */
    const val MoveMs = 300

    /** The layout itself rearranging: the clock and its panel, a ring changing what it shows. */
    const val LayoutMs = 420

    /** Something small arriving in its place: a chip, a swatch, a field. */
    const val SmallMs = 240

    /** One colour dissolving into another. */
    const val ColourMs = 350

    fun <T> move(): TweenSpec<T> = tween(MoveMs, easing = FastOutSlowInEasing)

    fun <T> layout(): TweenSpec<T> = tween(LayoutMs, easing = FastOutSlowInEasing)

    fun <T> small(): TweenSpec<T> = tween(SmallMs, easing = FastOutSlowInEasing)
}
