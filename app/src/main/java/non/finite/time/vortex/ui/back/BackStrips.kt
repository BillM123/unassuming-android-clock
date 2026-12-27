package non.finite.time.vortex.ui.back

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import non.finite.time.vortex.ui.colour.ColourButton
import non.finite.time.vortex.ui.colour.ColourStrip
import non.finite.time.vortex.ui.colour.ColourStripThickness
import non.finite.time.vortex.ui.countdown.AddTimeButton
import non.finite.time.vortex.ui.countdown.AddTimeStrip
import non.finite.time.vortex.ui.dual.UsageRangeButton
import non.finite.time.vortex.ui.dual.UsageRangeStrip
import non.finite.time.vortex.ui.layout.CornerReserve
import non.finite.time.vortex.ui.layout.CornerStrips
import non.finite.time.vortex.ui.layout.StripClearance
import non.finite.time.vortex.ui.name.NameButton
import non.finite.time.vortex.ui.name.NameField
import non.finite.time.vortex.ui.name.NameFieldHeight
import non.finite.time.vortex.ui.name.NameFieldWidth

/** [name] What a tile on the corner's back can unroll. One at a time: they share the slot. */
enum class BackStrip { Colours, Name, AddTime, Range }

/**
 * [name] Everything a screen needs for the strips its corner's back unrolls, in one object: which is
 * out, the tiles that open them, the strip itself for the corner, and the room it takes for the layout.
 * It began as the colour strip's alone (`[strip]`, 2026-10-12) — five near-identical pieces wired into
 * each screen by hand until then — and took the name field in when that arrived, since the two share
 * the slot under the corner and **only one is out at a time**: opening one puts the other away.
 *
 * A screen puts the tiles it offers on its corner's back, hands itself and [close] to the corner, and
 * [reserve] to its `TimerLayout` — the same few lines on every kind.
 */
@Stable
class BackStripsState internal constructor(private val state: MutableState<BackStrip?>) : CornerStrips {
    val open: BackStrip? get() = state.value

    /** Tiles on the back with something of theirs open: a menu, a sheet, another app asked. */
    private var holds by mutableIntStateOf(0)

    override val isOpen: Boolean get() = state.value != null || holds > 0

    /**
     * Keeps the back from turning over while [active]: a tile whose menu, sheet or request to another
     * app is out goes when the back does, and with it the menu, the sheet — or the answer, when the
     * app asked comes back to find nothing waiting for it.
     */
    @Composable
    fun HoldWhile(active: Boolean) {
        DisposableEffect(active) {
            if (active) holds++
            onDispose { if (active) holds-- }
        }
    }

    /**
     * Each strip in a place of its own, so switching straight from the colours to the name plays one
     * leaving and the other arriving together (see [CornerStrips]). Overlaid rather than side by side:
     * they are the same place, taking turns.
     */
    @Composable
    override fun Draw(vertical: Boolean, backShowing: Boolean) {
        // **Filled and anchored at the corner's end** — the right of the row, the top of the column —
        // both the box and each strip in it. Left to size themselves, a strip that was briefly narrower
        // than the box (the colours starting to arrive while the name was leaving) sat at the box's
        // start: the far end of the name pill, away from the corner (seen on the phone, 2026-10-13).
        val fill = if (vertical) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()
        Box(modifier = fill, contentAlignment = Alignment.TopEnd) {
            AnimatedVisibility(
                visible = backShowing && state.value == BackStrip.Colours,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = fill,
            ) {
                ColourStrip(vertical = vertical, modifier = fill)
            }
            AnimatedVisibility(
                visible = backShowing && state.value == BackStrip.Name,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
            ) {
                NameField(vertical = vertical, onDone = ::close)
            }
            // A front strip: its tile is one of the quick toggles, which stay usable beside the back, so
            // it shows whichever face is turned. Gated on the back, it opened unseen from there and only
            // took its room.
            AnimatedVisibility(
                visible = state.value == BackStrip.AddTime,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = fill,
            ) {
                AddTimeStrip(vertical = vertical, modifier = fill)
            }
            // A front strip too, as add-time is.
            AnimatedVisibility(
                visible = state.value == BackStrip.Range,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = fill,
            ) {
                UsageRangeStrip(vertical = vertical, modifier = fill)
            }
        }
    }

    /** The room the open strip takes in each arrangement, as a target; `TimerLayout` animates it. */
    val reserve: CornerReserve
        get() = when (state.value) {
            null -> CornerReserve.None
            BackStrip.Colours, BackStrip.AddTime, BackStrip.Range ->
                (ColourStripThickness + StripClearance).let { CornerReserve(it, it) }
            BackStrip.Name -> CornerReserve(NameFieldHeight + StripClearance, NameFieldWidth + StripClearance)
        }

    fun close() {
        state.value = null
    }

    private fun toggle(strip: BackStrip) {
        state.value = if (state.value == strip) null else strip
    }

    /** The palette tile, for the corner's back. */
    @Composable
    fun ColourTile() = ColourButton(open = state.value == BackStrip.Colours, onClick = { toggle(BackStrip.Colours) })

    /** The add-time tile, among a countdown's front toggles. */
    @Composable
    fun AddTimeTile() = AddTimeButton(open = state.value == BackStrip.AddTime, onClick = { toggle(BackStrip.AddTime) })

    /** The range tile, among the tracker's front toggles. */
    @Composable
    fun RangeTile() = UsageRangeButton(open = state.value == BackStrip.Range, onClick = { toggle(BackStrip.Range) })

    /** The name tile, for the corner's back of a kind that can be named. */
    @Composable
    fun NameTile() = NameButton(open = state.value == BackStrip.Name, onClick = { toggle(BackStrip.Name) })
}

/** Saveable, so a rotation while choosing or typing does not put the strip away. */
@Composable
fun rememberBackStrips(): BackStripsState {
    val open = rememberSaveable { mutableStateOf<BackStrip?>(null) }
    return remember(open) { BackStripsState(open) }
}
