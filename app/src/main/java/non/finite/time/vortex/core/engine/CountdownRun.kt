package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState

/**
 * A countdown's run: one engine counter counting up, which the engine never learns is counting down.
 * What the run is set to do, and so what its elapsed time means, is `CountdownPlan`'s.
 *
 * Holds nothing of its own, so one made from a counter's id alone is as good as the registry's. The
 * notification's buttons rely on that: a press can wake a process that has not read the registry yet.
 */
class CountdownRun(private val engine: StopwatchEngine, val counter: StopwatchId) {
    val state: StopwatchState get() = engine.stateOf(counter)
    val elapsedMs: Long get() = engine.elapsedMs(counter)

    /** Logged as [SessionSource.TIMER], so the log can tell a countdown's runs from a stopwatch's. */
    fun start() = engine.start(counter, SessionSource.TIMER)

    fun pause() = engine.pause(counter)

    fun toggle() = if (state.isRunning) pause() else start()

    fun reset() = engine.reset(counter)
}
