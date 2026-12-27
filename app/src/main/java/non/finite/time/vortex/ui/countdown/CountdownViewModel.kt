package non.finite.time.vortex.ui.countdown

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import non.finite.time.vortex.core.engine.CountdownRun
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.RestoreGate

/** A countdown's page: its run as it changes, and the gestures on it, held until the restore. */
class CountdownViewModel(
    private val countdown: CountdownRun,
    engine: StopwatchEngine,
    private val gate: RestoreGate,
    val timeSource: TimeSource,
) : ViewModel() {
    val id: StopwatchId = countdown.counter

    val state: StateFlow<StopwatchState> = engine.states
        .map { it[id] ?: StopwatchState(id) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = countdown.state,
        )

    fun onToggle() = gate.whenRestored { countdown.toggle() }

    fun onReset() = gate.whenRestored { countdown.reset() }

    class Factory(
        /** The countdown of the timer this page shows (stage 13 step 3d). */
        private val countdown: CountdownRun,
        private val engine: StopwatchEngine,
        private val gate: RestoreGate,
        private val timeSource: TimeSource,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CountdownViewModel(countdown, engine, gate, timeSource) as T
    }
}
