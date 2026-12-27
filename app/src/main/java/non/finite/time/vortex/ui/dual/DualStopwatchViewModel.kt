package non.finite.time.vortex.ui.dual

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.RestoreGate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The pair, for the screen. PLAN §12.
 *
 * Two states rather than one, because the two members are separate stopwatches in the engine and the
 * screen draws them as such. What makes them a pair is [DualStopwatch]'s rules, not a combined value
 * — so this exposes the rules as callbacks and leaves the arithmetic where it already lives.
 *
 * No tick here either, for the reason [StopwatchViewModel][non.finite.time.vortex.ui.stopwatch.StopwatchViewModel]
 * gives: the elapsed number is derived per frame in the leaf that draws it.
 */
class DualStopwatchViewModel(
    private val pair: DualStopwatch,
    engine: StopwatchEngine,
    /** A press in the first moments of a cold start waits for the pair it is aimed at. */
    private val gate: RestoreGate,
    val timeSource: TimeSource,
) : ViewModel() {

    val first: StateFlow<StopwatchState> = engine.stateFlowOf(pair.first)
    val second: StateFlow<StopwatchState> = engine.stateFlowOf(pair.second)

    /**
     * Hands the baton to [member].
     *
     * Named for what it does rather than "toggle": the member that already holds it does not give it
     * up — that is what [onPauseResume] is for now (§13c.2), and it is a separate request.
     */
    fun onTake(member: StopwatchId) = gate.whenRestored { pair.start(member) }

    fun onSwap() = gate.whenRestored { pair.swap() }

    /** Which member the screen should draw, including while paused. See [DualStopwatch.heldBy]. */
    val heldBy: StopwatchId? get() = pair.heldBy

    /**
     * One button, both directions. Which one it means is read off the pair rather than passed in, so
     * the button and the engine cannot disagree about what the press did.
     */
    fun onPauseResume() = gate.whenRestored {
        // Read inside the gate: before the restore every pair looks idle.
        if (pair.isIdle) pair.resume() else pair.pause()
    }

    fun onReset() = gate.whenRestored { pair.reset() }

    private fun StopwatchEngine.stateFlowOf(id: StopwatchId): StateFlow<StopwatchState> =
        states
            .map { it[id] ?: StopwatchState(id) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = stateOf(id),
            )

    class Factory(
        private val pair: DualStopwatch,
        private val engine: StopwatchEngine,
        private val gate: RestoreGate,
        private val timeSource: TimeSource,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DualStopwatchViewModel(pair, engine, gate, timeSource) as T
    }
}
