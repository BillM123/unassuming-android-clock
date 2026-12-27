package non.finite.time.vortex.core.model

/**
 * A marked point in a stopwatch's run.
 *
 * [atElapsedMs] is the stopwatch's own elapsed value at the moment the lap was taken, not a
 * timestamp. That makes it meaningful across reboots and immune to clock changes, and it is what the
 * UI wants to show anyway.
 */
data class Lap(
    val index: Int,
    val atElapsedMs: Long,
) {
    /** Time since the previous lap, i.e. the length of this lap on its own. */
    fun splitMs(previous: Lap?): Long = atElapsedMs - (previous?.atElapsedMs ?: 0L)
}
