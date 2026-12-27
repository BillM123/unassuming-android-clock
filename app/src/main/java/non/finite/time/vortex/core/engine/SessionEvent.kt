package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId

/**
 * Where a run segment came from. Stage 1 only ever produces [MANUAL]; the rest exist so that the
 * session log's shape does not change when later stages start writing to it.
 */
enum class SessionSource {
    MANUAL,
    SCREEN_ON,
    SCREEN_OFF,

    /**
     * [s8i] Screen-tracker stretches the app did not see, rebuilt afterwards from the screen events
     * Android itself recorded (PLAN §16b.3). Their own values, so a statistic can tell them from
     * measured ones: their lengths come from the wall clock, which §1.1 forbids for measuring — taken
     * only because the monotonic measurement was lost with the process, and labelled for that reason.
     */
    SCREEN_ON_REBUILT,
    SCREEN_OFF_REBUILT,
    POMODORO,
    TIMER,
}

/**
 * What the engine announces to anyone who wants to persist or react to it.
 *
 * The engine itself never touches storage. The repository turns these into rows in the session log,
 * which is the single table that stage 2 (statistics), stage 6 (per-category totals), stage 8
 * (screen-on vs screen-off) and stage 11 (points) all query.
 */
sealed interface SessionEvent {
    val stopwatchId: StopwatchId
    val atWallClockMs: Long

    data class Started(
        override val stopwatchId: StopwatchId,
        override val atWallClockMs: Long,
        val source: SessionSource,
        val runId: Long,
        val categoryId: String?,
        /** Copied from the state, never interpreted. See [StopwatchState.pairSessionId]. */
        val pairSessionId: Long? = null,
    ) : SessionEvent

    data class Stopped(
        override val stopwatchId: StopwatchId,
        override val atWallClockMs: Long,
        /** Measured with the monotonic clock, so this is trustworthy even if the wall clock moved. */
        val segmentDurationMs: Long,
        val totalElapsedMs: Long,
        /**
         * The run this segment belonged to, carried rather than looked up.
         *
         * [Started] has always had it. This one needs it too as of stage 5, and reading it back off
         * the engine instead would be a race: `reset()` pauses first, so the [Stopped] it emits is
         * *about* the run the very next mutation ends. A collector getting to the event afterwards
         * would file the segment's goals under the run that had not started yet.
         */
        val runId: Long,
    ) : SessionEvent

    data class LapRecorded(
        override val stopwatchId: StopwatchId,
        override val atWallClockMs: Long,
        val runId: Long,
        val index: Int,
        val atElapsedMs: Long,
    ) : SessionEvent

    /** Ends a run. The segments already logged under [endedRunId] stay in the log. */
    data class Reset(
        override val stopwatchId: StopwatchId,
        override val atWallClockMs: Long,
        val endedRunId: Long,
        val totalElapsedMs: Long,
    ) : SessionEvent
}
