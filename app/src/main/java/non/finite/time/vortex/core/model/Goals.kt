package non.finite.time.vortex.core.model

/**
 * The target elapsed times marked on one stopwatch — ascending, distinct, and all positive.
 *
 * Reaching a goal **alerts and does nothing else**: the stopwatch keeps running, no segment closes,
 * no run ends (PLAN §13.1). A target that *ended* the thing it measures would be a timer, which is a
 * separate kind with its own stage, and that difference lives here rather than in the scheduler —
 * the scheduler only knows "wake at this monotonic instant" and has no opinion about what it means
 * (§13.2).
 *
 * **Deliberately not a field of [StopwatchState].** Goals outlive any single run, so they are a
 * per-instance setting stored beside the state rather than in it (§13.7), and the engine neither
 * reads nor publishes them. Everything here is instead a pure query against an elapsed value, which
 * is what lets the ring, the scheduler and the log each ask their own question without any of them
 * having to agree on a shared "goal state" first.
 *
 * Several per stopwatch, and the mechanism does not care how many: only the next unreached one is
 * ever armed, so N goals still cost one alarm. N is small by construction — the cost of several is
 * UI, not arithmetic — which is why the queries below scan rather than binary-search.
 */
@JvmInline
value class Goals private constructor(val targetsMs: List<Long>) {

    val size: Int get() = targetsMs.size

    val isEmpty: Boolean get() = targetsMs.isEmpty()

    /**
     * How many goals have been reached at [elapsedMs]. A prefix count, since the list is sorted.
     *
     * Reached is **derived, never a stored flag**: at or past the target. Within a run elapsed time only
     * grows, so it cannot flicker, and a reset un-reaches every goal with no mark to clear. A dropped
     * alarm costs the alert, never the fact (PLAN §13.4).
     */
    fun reachedCountAt(elapsedMs: Long): Int = targetsMs.count { it <= elapsedMs }

    /**
     * The lowest target not yet reached at [elapsedMs], or null when all of them have been.
     *
     * The one computation the whole stage rests on: the alarm arms at this and nothing else, and
     * the ring measures progress toward this and nothing else. Null is the ordinary end state of a
     * run with goals, not an error — it means the stopwatch is past its last target and still
     * running, which §13.1 explicitly allows.
     */
    fun nextUnreachedAt(elapsedMs: Long): Long? = targetsMs.firstOrNull { it > elapsedMs }

    /**
     * The highest target already reached at [elapsedMs], or null before the first one.
     *
     * The ring's other end: progress toward [nextUnreachedAt] is measured *from* here rather than
     * from zero, so a reached goal rebases the sweep instead of restarting it (PLAN §13.8).
     */
    fun lastReachedAt(elapsedMs: Long): Long? = targetsMs.lastOrNull { it <= elapsedMs }

    /**
     * The targets a stretch of elapsed time from [fromElapsedMs] to [toElapsedMs] passed through.
     *
     * How a reached goal gets into the session log (PLAN §13.9 step 2). Nothing ticks, so nothing is
     * watching at the moment a goal is passed; instead the crossing is worked out afterwards from
     * the segment that has just ended, whose two ends
     * [Stopped][non.finite.time.vortex.core.engine.SessionEvent.Stopped] already carries. The
     * derivation is §1.1's trick applied to the log rather than to the clock.
     *
     * **Open at the bottom, closed at the top**, so that a target landing exactly on a pause belongs
     * to that segment and not also to the next one. That matches [reachedCountAt]'s `<=`: reached at
     * exactly the target, and reached only once.
     */
    fun crossedBetween(fromElapsedMs: Long, toElapsedMs: Long): List<Long> =
        targetsMs.filter { it > fromElapsedMs && it <= toElapsedMs }

    companion object {
        val EMPTY = Goals(emptyList())

        fun of(vararg targetsMs: Long): Goals = of(targetsMs.asList())

        /**
         * Normalises into the invariant: positive, distinct, ascending.
         *
         * Bad entries are **dropped rather than rejected**, because this is also the way stored
         * goals come back in (§13.9 step 2) and a single corrupt row should cost one goal, not the
         * whole app. Non-positive targets go because a goal at or below zero is reached the instant
         * it is created, which is not a thing a user can have meant.
         */
        fun of(targetsMs: Iterable<Long>): Goals =
            Goals(targetsMs.filter { it > 0L }.distinct().sorted())
    }
}
