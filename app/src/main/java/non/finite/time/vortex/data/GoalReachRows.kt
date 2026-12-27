package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.SessionEvent
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.data.db.GoalReachEntity

/**
 * The `goal_reaches` rows a finished segment produces (PLAN §13.9 step 2).
 *
 * A pure function rather than a few lines inside the repository, for the reason
 * [NotificationModel][non.finite.time.vortex.notification.NotificationModel] is one: it is the whole
 * decision, in something plain JUnit can assert, with no database anywhere near it.
 *
 * **Derived from the finished segment rather than observed as it happens**, because nothing is
 * watching in between — §1.1 forbids the tick that would be needed, and §13.4 deliberately makes the
 * alarm not the source of truth. A segment carries both of its ends, so the crossings are arithmetic
 * afterwards. Three consequences, all of them intended:
 *
 *  - **A goal is not in the log until the next pause or reset.** Invisible to statistics, which read
 *    the log long afterwards, and nothing watches it live. The *alert* does not wait for this — that
 *    is the alarm's job, and the two paths never have to agree with each other.
 *  - **A dropped alarm still produces the row.** The alert is lost, the fact is not. That is §13.4's
 *    whole claim, and this is the half of it that reaches disk.
 *  - **A goal added mid-run, below where the stopwatch has already got to, is logged as reached**
 *    although no alert ever fired for it. The right way round: the row records that the run passed
 *    the target, which it did, and §13.4 separates the fact from the announcement.
 *
 * [GoalReachEntity.atWallMs] is worked backwards from the end of the segment — a label, never a
 * measurement (§1.1). [GoalReachEntity.targetMs] is the monotonic number and the one to compute with.
 */
internal fun goalReachRows(event: SessionEvent.Stopped, goals: Goals): List<GoalReachEntity> {
    if (goals.isEmpty) return emptyList()
    val segmentStartElapsedMs = event.totalElapsedMs - event.segmentDurationMs
    return goals.crossedBetween(segmentStartElapsedMs, event.totalElapsedMs).map { targetMs ->
        GoalReachEntity(
            stopwatchId = event.stopwatchId.value,
            runId = event.runId,
            targetMs = targetMs,
            atWallMs = event.atWallClockMs - (event.totalElapsedMs - targetMs),
        )
    }
}
