package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.Lap
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.StopwatchId
import kotlin.math.abs

/** Exactly what has to be written to disk to bring a stopwatch back. */
data class PersistedStopwatch(
    val id: StopwatchId,
    val accumulatedMs: Long,
    val startedAtElapsedRt: Long?,
    /** Boot instant observed when the running segment was started; null when it was not running. */
    val bootInstantMs: Long?,
    val runId: Long = 0L,
    val laps: List<Lap> = emptyList(),
    val categoryId: String? = null,
    val pairSessionId: Long? = null,
    /**
     * `StopwatchState.heldMs`, summed out of the session log (`SessionDao.heldMs`) rather than stored
     * beside the rest of this (PLAN §12.2): the log already records every segment's duration.
     */
    val heldMs: Long? = null,
)

object StopwatchRestore {
    /**
     * The wall clock drifts against the monotonic clock whenever it is corrected, so the derived boot
     * instant wanders by a few seconds over a long uptime. Anything within this window is the same
     * boot; anything beyond it is a reboot.
     */
    const val BOOT_TOLERANCE_MS = 30_000L

    /**
     * [s8h] How long an interrupted segment ran before the process died, or null if the death cannot
     * be placed inside it (PLAN §16b.3 — narrowing the gap).
     *
     * For an event-driven stopwatch, [restore] throws the whole in-flight segment away, but only the
     * part *after* the death is truly unknown: up to it, the events were arriving. Android reports the
     * death on the wall clock ([deathWallMs]), so it is moved onto the monotonic one through the boot
     * instant — the same conversion reboot detection rests on, and as good as it: within the clock's
     * drift. The length is then monotonic end minus monotonic start, as every other segment's is.
     *
     * Null — keep the whole segment unknown — for anything that does not add up: not running, a
     * different boot, or a death before the segment began or after now. An exit record that belongs
     * to some earlier death is the realistic way to get one of those, and it must not be believed.
     */
    fun measuredUntilDeath(
        persisted: PersistedStopwatch,
        deathWallMs: Long,
        currentBootInstantMs: Long,
        nowElapsedRt: Long,
    ): Long? {
        val startedAt = persisted.startedAtElapsedRt ?: return null
        val bootInstant = persisted.bootInstantMs ?: return null
        if (abs(bootInstant - currentBootInstantMs) > BOOT_TOLERANCE_MS) return null
        val deathElapsedRt = deathWallMs - currentBootInstantMs
        if (deathElapsedRt < startedAt || deathElapsedRt > nowElapsedRt) return null
        return deathElapsedRt - startedAt
    }

    /**
     * Restores a persisted stopwatch, deciding whether its in-flight segment is still valid.
     *
     * **Process death is survivable.** [android.os.SystemClock.elapsedRealtime] keeps running whether
     * or not the app exists, so a stored start value is still comparable to the current one and the
     * stopwatch resumes with the correct time and no gap. This is the whole reason nothing ticks, and
     * the answer to aggressive OEM battery killers.
     *
     * **A reboot is not.** The monotonic clock restarts from zero, so the stored value belongs to a
     * different epoch and is unusable. A stopwatch that was *running* therefore comes back fresh: its
     * run was interrupted and never properly ended, and reporting a partial number would be inventing
     * one. A stopwatch that was *paused* is left exactly as it was — the user parked it deliberately
     * and has not said it is over.
     *
     * [s8f] **Unless [survivesProcessDeath] is false**: a stopwatch driven by events rather than by a
     * user (the screen tracker's members, PLAN §16b.3). For those the clock surviving is not enough —
     * the *events* did not survive, so which side the time belonged to is unknown from the death on,
     * and resuming would credit the whole gap to whichever side happened to hold the baton. Such a
     * stopwatch comes back as a reboot leaves one: fresh, its stretch closed unmeasured by the caller.
     */
    fun restore(
        persisted: PersistedStopwatch,
        currentBootInstantMs: Long,
        survivesProcessDeath: Boolean = true,
    ): StopwatchState {
        val wasRunning = persisted.startedAtElapsedRt != null
        val sameBoot = persisted.bootInstantMs != null &&
            abs(persisted.bootInstantMs - currentBootInstantMs) <= BOOT_TOLERANCE_MS

        return when {
            // Killed and restarted, same boot: pick up exactly where it was.
            wasRunning && sameBoot && survivesProcessDeath -> StopwatchState(
                id = persisted.id,
                accumulatedMs = persisted.accumulatedMs,
                startedAtElapsedRt = persisted.startedAtElapsedRt,
                laps = persisted.laps,
                runId = persisted.runId,
                categoryId = persisted.categoryId,
                pairSessionId = persisted.pairSessionId,
                heldMs = persisted.heldMs,
            )

            // Rebooted while running: the run is over. Start clean, on a new run id. [s8f] Also an
            // event-driven stopwatch killed while running — the same loss, of events rather than time.
            wasRunning -> StopwatchState(
                id = persisted.id,
                accumulatedMs = 0L,
                startedAtElapsedRt = null,
                laps = emptyList(),
                runId = persisted.runId + 1,
                categoryId = persisted.categoryId,
                // The run is over, so the pair session it belonged to is over with it. The other
                // member may still be carrying the old tag, which is harmless: the pair is idle now,
                // and DualStopwatch stamps both members when the next session starts, so no row can
                // be written under a session only one half agrees it is in (PLAN §12.3).
                pairSessionId = null,
                // Same reasoning: the new run has completed no stretches, so it has no last one.
                heldMs = null,
            )

            // Was paused. Nothing in flight to lose, reboot or not.
            else -> StopwatchState(
                id = persisted.id,
                accumulatedMs = persisted.accumulatedMs,
                startedAtElapsedRt = null,
                laps = persisted.laps,
                runId = persisted.runId,
                categoryId = persisted.categoryId,
                pairSessionId = persisted.pairSessionId,
                heldMs = persisted.heldMs,
            )
        }
    }
}
