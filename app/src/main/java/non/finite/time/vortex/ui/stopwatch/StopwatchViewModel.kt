package non.finite.time.vortex.ui.stopwatch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.RestoreGate
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import androidx.lifecycle.viewModelScope

/**
 * Stage 1 drives a single stopwatch. The id is threaded through explicitly rather than assumed, so
 * stages 6 and 8 only need to pass a different one.
 *
 * Note there is no timer or tick here. The ViewModel exposes *state*; the elapsed number is derived
 * per frame in the composable that draws it.
 */
class StopwatchViewModel(
    private val engine: StopwatchEngine,
    /** A press in the first moments of a cold start waits for the stopwatch it is aimed at. */
    private val gate: RestoreGate,
    val timeSource: TimeSource,
    /**
     * Public because per-timer settings are read and written outside this class — stage 7's symbol
     * clock is the first — and the alternative is a second place that hardcodes `DEFAULT`, which is
     * exactly what threading the id was meant to avoid.
     */
    val id: StopwatchId = StopwatchId.DEFAULT,
) : ViewModel() {

    val state: StateFlow<StopwatchState> = engine.states
        .map { it[id] ?: StopwatchState(id) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = engine.stateOf(id),
        )

    fun onToggle() = gate.whenRestored { engine.toggle(id) }

    fun onReset() = gate.whenRestored { engine.reset(id) }

    fun onLap() = gate.whenRestored { engine.lap(id) }

    class Factory(
        private val engine: StopwatchEngine,
        private val gate: RestoreGate,
        private val timeSource: TimeSource,
        /** The counter of the timer this page shows (stage 13 step 3d). */
        private val id: StopwatchId = StopwatchId.DEFAULT,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            StopwatchViewModel(engine, gate, timeSource, id) as T
    }
}
