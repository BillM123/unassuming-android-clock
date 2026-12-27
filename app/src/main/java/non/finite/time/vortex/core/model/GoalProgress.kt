package non.finite.time.vortex.core.model

/**
 * Where the goal ring stands, as fractions of one sweep (PLAN §13b.1).
 *
 * Everything is a fraction because the ring is a circle and knows nothing about milliseconds. Pure,
 * so the shape of the thing can be asserted without a device.
 */
data class GoalProgress(
    /** How much of the sweep is filled, clockwise from the top. 0..1. */
    val filled: Float,
    /** Where the reached colour hands over to the live one. 0..[filled]. */
    val reachedSplit: Float,
    /**
     * Marks for the goals reached *before* the most recent one, as fractions of [reachedSplit]
     * rather than of the sweep.
     *
     * Relative on purpose, and it is the detail that makes the animation possible. Every position on
     * the ring is `target / sweep`, and reaching a goal changes the *denominator* — so absolute
     * positions all jump at once while the arc glides, and the marks visibly detach from it. Divided
     * by the last reached target instead, the sweep cancels: a mark is `reachedSplit × ratio` at draw
     * time, and follows whatever the split is currently animating through.
     *
     * The highest reached target is excluded because its position *is* [reachedSplit], where the
     * colour already changes hands.
     */
    val reachedMarkRatios: List<Float>,
)

/**
 * The ring at [elapsedMs], or null when there should be no ring at all.
 *
 * **One formula, two behaviours** (§13b.1). The full sweep always represents some duration `D`:
 *
 * ```
 * D      = nextUnreachedAt(elapsed) ?: elapsed
 * filled = elapsed / D
 * split  = lastReachedAt(elapsed) / D
 * ```
 *
 * Before the last goal `D` is a constant that *jumps* at each reach, so the split moves suddenly and
 * wants an animation to carry it. After the last goal `D` is elapsed time itself, so `filled` is
 * permanently 1 and the split drifts continuously — a hyperbola, not a decay, which is why the
 * reached colour can never be squeezed out of existence however long the run goes on. There is always
 * some arc saying a goal was met.
 *
 * Written as one expression rather than two cases deliberately: a special-cased "past the last goal"
 * renderer would hold its own idea of what the ring means, and the seam between the two is exactly
 * where a later rewrite gets it wrong.
 *
 * **Null means no goals**, which is the one real special case and is checked rather than left to fall
 * out. With no goals `D` would be `elapsed`, `filled` would be permanently 1, and a full ring that
 * means nothing is worse than no ring.
 */
fun Goals.progressAt(elapsedMs: Long): GoalProgress? {
    if (isEmpty) return null

    val elapsed = elapsedMs.coerceAtLeast(0L)
    // Positive by construction: every target is, and `elapsed` can only be the sweep once a target
    // at or below it has been reached.
    val sweep = nextUnreachedAt(elapsed) ?: elapsed
    if (sweep <= 0L) return null

    val lastReached = lastReachedAt(elapsed)
    val filled = (elapsed.toFloat() / sweep).coerceIn(0f, 1f)
    val split = ((lastReached ?: 0L).toFloat() / sweep).coerceIn(0f, filled)

    val marks = if (lastReached == null || lastReached == 0L) {
        emptyList()
    } else {
        targetsMs
            .filter { it <= elapsed && it != lastReached }
            .map { it.toFloat() / lastReached }
    }

    return GoalProgress(filled = filled, reachedSplit = split, reachedMarkRatios = marks)
}
