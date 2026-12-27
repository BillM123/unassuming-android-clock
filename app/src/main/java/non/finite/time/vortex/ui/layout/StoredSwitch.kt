package non.finite.time.vortex.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue

/**
 * A stored on/off that moves the moment it is set. The stored value comes back a write and a read
 * later, and through the levels' turns later still, so a screen reading only that would start its
 * motion late. A stored value is taken while nothing is asked of it, or once it is what was last
 * asked: the ones in between, from taps faster than the store, would flick it back.
 */
@Stable
class StoredSwitch internal constructor(initial: Boolean, private val store: (Boolean) -> Unit) {
    var value by mutableStateOf(initial)
        private set
    private var asked: Boolean? = null

    fun set(to: Boolean) {
        if (to == value) return
        value = to
        asked = to
        store(to)
    }

    internal fun stored(now: Boolean) {
        if (asked == null || asked == now) {
            value = now
            asked = null
        }
    }
}

@Composable
fun rememberStoredSwitch(stored: Boolean, store: (Boolean) -> Unit): StoredSwitch {
    val latestStore by rememberUpdatedState(store)
    val switch = remember { StoredSwitch(stored) { latestStore(it) } }
    LaunchedEffect(stored) { switch.stored(stored) }
    return switch
}
