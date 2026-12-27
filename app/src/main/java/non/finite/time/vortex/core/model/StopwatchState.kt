package non.finite.time.vortex.core.model

/**
 * The complete state of one stopwatch.
 *
 * Note what is NOT here: a running total that something increments. Elapsed time is *derived* from
 * [accumulatedMs] plus the length of the segment currently in flight. Nothing ticks.
 *
 * The consequences of that are the reason the app is built this way:
 *  - the process can be killed mid-run and the value is still correct on restore, because there was
 *    no counter to lose. This is the main defence against aggressive OEM battery killers.
 *  - a running stopwatch costs no battery and needs no wakelock.
 *  - the UI is a pure function of (state, now), so closing the screen costs nothing.
 */
data class StopwatchState(
    val id: StopwatchId,
    /** Total from all previously completed run segments. */
    val accumulatedMs: Long = 0L,
    /** [TimeSource.elapsedRealtimeMs] at which the current segment started; null means paused. */
    val startedAtElapsedRt: Long? = null,
    /**
     * For a pair's member, the finished part of its current holding: every segment since it last took
     * the baton, whatever pauses lie between them. Only a handover or a reset clears it, so **it is
     * not the last segment's length** — read as that, a resume sent the reset-mode clock back to zero.
     * Null if nothing has finished since.
     *
     * [accumulatedMs] cannot give it back, since a segment is not separable from the total once added. A
     * copy for display only: the segments are in the session log, and no elapsed time derives from it.
     */
    val heldMs: Long? = null,
    val laps: List<Lap> = emptyList(),
    /**
     * Groups run segments into one *run*.
     *
     * Pause and reset mean different things to a user: pausing is a break inside the thing you are
     * doing, resetting is declaring it over. A run therefore spans from the first start after a reset
     * until the next reset, and may contain any number of paused-and-resumed segments.
     *
     * This is recorded, not interpreted. The log keeps both levels — individual segments and the run
     * that groups them — so stage 2 can compute "average session" either way without a migration.
     */
    val runId: Long = 0L,
    /** Reserved for stage 6. Nullable now so no schema migration is needed then. */
    val categoryId: String? = null,
    /**
     * Which pair session this stopwatch's segments belong to, or null when it is not part of one.
     *
     * Opaque here and everywhere below: the engine copies it into the log and never reads it. It is
     * set by [DualStopwatch][non.finite.time.vortex.core.engine.DualStopwatch], which mints one per
     * session and puts the same value on both members, so that statistics can group a pair's two
     * halves back together (PLAN §12.3). Same arrangement as [categoryId], for the same reason.
     */
    val pairSessionId: Long? = null,
) {
    val isRunning: Boolean get() = startedAtElapsedRt != null

    /** Nothing has run since the reset: neither running nor paused with time on it. */
    val isIdle: Boolean get() = !isRunning && accumulatedMs == 0L

    /** Elapsed time as of [nowElapsedRt]. Cheap and pure — safe to call every frame. */
    fun elapsedMsAt(nowElapsedRt: Long): Long {
        val inFlight = startedAtElapsedRt?.let { (nowElapsedRt - it).coerceAtLeast(0L) } ?: 0L
        return accumulatedMs + inFlight
    }
}
