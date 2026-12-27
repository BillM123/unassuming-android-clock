package non.finite.time.vortex.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis

/**
 * [keep] Whether the page this is on is on screen. Pages stay built while hidden (PLAN §19), so
 * anything that ticks every frame waits on this: hidden, it computes nothing, and one read on coming
 * back brings it up to date. True outside the pager.
 */
val LocalPageShown = compositionLocalOf { true }

/**
 * [keep] [LocalPageShown] as a state, for code that needs it only inside an effect: reading the value
 * recomposes the reader on every flip, and every page's and overview row's colour scheme asks.
 */
val LocalPageShownState = compositionLocalOf<State<Boolean>> { AlwaysShown }

private val AlwaysShown: State<Boolean> = mutableStateOf(true)

/**
 * [value] as it was the last time the page was on screen. A hidden page stays built but is not kept up
 * to date: [value] is not even worked out, so what it reads recomposes nothing, and one read on coming
 * back brings it level.
 */
@Composable
fun <T> whileShown(value: () -> T): T {
    val shown = LocalPageShown.current
    val held = remember { arrayOfNulls<Any?>(2) }
    if (shown || held[1] == null) {
        held[0] = value()
        held[1] = Unit
    }
    @Suppress("UNCHECKED_CAST")
    return held[0] as T
}

/**
 * A reading [take]n afresh whenever [keys] change or the page comes into view, and kept up to date by
 * [follow] while it is on screen. An equal reading is no change, so [follow] may update every frame
 * and still recompose only the frames where the reading moves.
 */
@Composable
fun <T> rememberReading(vararg keys: Any?, take: () -> T, follow: suspend Reading<T>.() -> Unit): State<T> {
    val shown = LocalPageShown.current
    val reading = remember { Reading(take) }
    reading.take = take
    // Here rather than at the start of [follow], which runs a frame later: for that frame a page coming
    // back into view drew the reading it was left with — a running clock's second jumped back and on.
    remember(*keys, shown) { reading.update() }
    LaunchedEffect(*keys, shown) {
        if (shown) reading.follow()
    }
    return reading.state
}

class Reading<T> internal constructor(internal var take: () -> T) {
    internal val state = mutableStateOf(take())

    /** Takes the reading again, and returns it. */
    fun update(): T = take().also { state.value = it }
}

/**
 * Calls [onFrame] with the frame clock's time on every frame, while [active] and the page is on
 * screen. A frame loop written by hand has to remember [LocalPageShown]; one written with this cannot
 * forget it.
 */
@Composable
fun FrameLoop(active: Boolean = true, onFrame: (frameMs: Long) -> Unit) {
    val shown = LocalPageShown.current
    val current by rememberUpdatedState(onFrame)
    LaunchedEffect(active, shown) {
        if (!active || !shown) return@LaunchedEffect
        while (true) withFrameMillis { current(it) }
    }
}
