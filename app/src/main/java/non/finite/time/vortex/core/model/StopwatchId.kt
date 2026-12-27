package non.finite.time.vortex.core.model

/**
 * Identifies one stopwatch.
 *
 * The engine handles an arbitrary number of concurrent stopwatches from day one, even though stage 1
 * only ever shows [DEFAULT]. Stage 6 (one stopwatch per category) and stage 8 (a screen-on and a
 * screen-off stopwatch, which run at the same time by definition) both need this, and retrofitting it
 * onto a singleton later would mean rewriting the core.
 */
@JvmInline
value class StopwatchId(val value: String) {
    companion object {
        val DEFAULT = StopwatchId("default")

        /**
         * The built-in pair's two counters, as `TimerKind.PAIR` derives them from its id: already in the
         * session log, so they never change. Named for the shape, since a pair is not about screens.
         */
        val PAIR_FIRST = StopwatchId("pair-first")
        val PAIR_SECOND = StopwatchId("pair-second")
    }
}
