package non.finite.time.vortex.ui.layout

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * [keep] Hands each new value on to several readers: all at once normally, **one reader a frame** while
 * [follow]'s `staggering` holds. Under Settings every reader is a hidden page, and a write from Settings
 * recomposed all of them in the frame that drew the switch moving; staggered, each takes its turn in a
 * frame of its own.
 *
 * Each reader has its own state, so a turn recomposes that reader alone. Keys must be unique among the
 * readers composed at once.
 */
@Stable
class CatchUp<T>(initial: T) {
    private var latest = initial
    // Insertion order is turn order. Touched only on the main thread, by composition and by [follow].
    private val slots = LinkedHashMap<Any, MutableState<T>>()

    /** The value this reader has been handed so far. */
    @Composable
    fun take(key: Any): T {
        val slot = remember(key) { slots.getOrPut(key) { mutableStateOf(Snapshot.withoutReadObservation { latest }) } }
        DisposableEffect(key) { onDispose { slots.remove(key) } }
        return slot.value
    }

    suspend fun follow(values: Flow<T>, staggering: () -> Boolean, still: Stillness) {
        combine(values, snapshotFlow(staggering)) { value, slow -> value to slow }.collectLatest { (value, slow) ->
            latest = value
            for (slot in slots.values.toList()) {
                if (slot.value == value) continue
                if (slow) {
                    // A turn can outlast a frame (a page taking a new scheme redoes all of it), so none
                    // runs while what is on screen moves: the switch that made the change, its fade.
                    still.await()
                    withFrameNanos {}
                }
                slot.value = value
            }
        }
    }
}

/**
 * [keep] Whether the screen over the work has been left alone for [quietMs]: no finger down, none
 * lifted lately. Fed by [watchTouches]; nothing reads it in composition, so touches recompose nothing.
 */
@Stable
class Stillness(private val quietMs: Long = 500L) {
    private var pressed by mutableStateOf(false)
    private var lastTouchMs = 0L

    fun touched(down: Boolean) {
        pressed = down
        lastTouchMs = SystemClock.uptimeMillis()
    }

    suspend fun await() {
        while (true) {
            snapshotFlow { pressed }.first { !it }
            val left = lastTouchMs + quietMs - SystemClock.uptimeMillis()
            if (left <= 0) return
            delay(left)
        }
    }
}

/** Tells [still] of every touch here, before anything below sees it, and consumes none. */
fun Modifier.watchTouches(still: Stillness): Modifier = pointerInput(still) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            still.touched(event.changes.any { it.pressed })
        }
    }
}

/**
 * [keep] [live] with the pages of [held] it no longer has kept in their places — switched off under
 * Settings, a page stays built until Settings closes, so switching it straight back on builds nothing.
 */
fun <P> softMerge(held: List<P>, live: List<P>): List<P> {
    val result = live.toMutableList()
    var after: P? = null
    for (page in held) {
        if (page in result) {
            after = page
            continue
        }
        result.add(after?.let { result.indexOf(it) + 1 } ?: 0, page)
        after = page
    }
    return result
}

/** One step from [held] towards [softMerge]: at most one page added, so a frame builds one at most. */
fun <P> softStep(held: List<P>, live: List<P>): List<P> {
    val merged = softMerge(held, live)
    val adding = merged.firstOrNull { it !in held }
    return merged.filter { it in held || it == adding }
}
