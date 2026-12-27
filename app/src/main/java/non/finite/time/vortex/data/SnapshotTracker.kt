package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.data.db.StopwatchEntity

/**
 * Which stopwatches' restorable rows an engine emission actually changes, so the snapshot loop
 * writes those and leaves the rest alone.
 *
 * Compared as rows rather than as states: laps and [StopwatchState.heldMs] are not in the row (laps
 * have their own table, held time is recovered from the log), so a lap changes the state without
 * changing anything worth writing.
 *
 * Starts knowing nothing, so the first emission it sees writes every stopwatch. That one emission is
 * the restored map, which can differ from what was read — a run that died with a reboot comes back
 * fresh on a new `runId`, an event-driven one comes back stopped — and it costs one write per
 * stopwatch per process start. Seeding it from the rows the restore read would save those writes
 * and add a way for the stored rows and the engine to disagree with nothing correcting it.
 *
 * Not thread-safe; it belongs to the one collector of `engine.states`.
 */
internal class SnapshotTracker {
    private var written: Map<StopwatchId, StopwatchEntity> = emptyMap()

    /**
     * The stopwatches in [all] whose row differs from the one last recorded, recording [all] as
     * written. A stopwatch missing from [all] is forgotten rather than deleted: the engine has no way
     * to remove one, so a gap means a wholesale restore, not a user deleting a timer, and its row is
     * the only copy of a stopwatch that may come back. Forgetting it makes a reappearance write.
     */
    fun changed(all: Map<StopwatchId, StopwatchState>): List<StopwatchState> {
        val rows = all.mapValues { (_, state) -> state.toRow(bootInstantMs = null) }
        val changed = all.values.filter { written[it.id] != rows[it.id] }
        written = rows
        return changed
    }
}

/**
 * The restorable row for this state. [bootInstantMs] is null when only comparing: it is re-derived
 * from two clocks on every read and drifts by a millisecond or so, which would make every running
 * stopwatch look changed on every emission.
 */
internal fun StopwatchState.toRow(bootInstantMs: Long?) = StopwatchEntity(
    id = id.value,
    accumulatedMs = accumulatedMs,
    startedAtElapsedRt = startedAtElapsedRt,
    bootInstantMs = startedAtElapsedRt?.let { bootInstantMs },
    runId = runId,
    categoryId = categoryId,
    pairSessionId = pairSessionId,
)
