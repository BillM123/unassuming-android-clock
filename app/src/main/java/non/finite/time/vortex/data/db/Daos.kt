package non.finite.time.vortex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StopwatchDao {
    @Query("SELECT * FROM stopwatches")
    suspend fun all(): List<StopwatchEntity>

    /** All in one transaction, as Room runs every list write. */
    @Upsert
    suspend fun upsert(stopwatches: List<StopwatchEntity>)
}

/**
 * One member's half of one pair session. Two rows per session, one per member (PLAN §12.3).
 *
 * The pair's shape is the comparison between them: how long each side held the baton, and how many
 * times it changed hands.
 */
data class PairSessionSummary(
    val pairSessionId: Long,
    val stopwatchId: String,
    val segments: Int,
    val totalMs: Long,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long?,
)

/**
 * Each member's latest ended row is the first one met going back through its rows by `id`, so this
 * reads a row or two however long the log is. The `+` keeps SQLite from answering the `IS NOT NULL`
 * through the (stopwatchId, endedAtWallMs) index, which would mean sorting every row the member has.
 *
 * A constant, like [MeasuredBetweenSql], so `SessionQueriesTest` runs the same text Room does.
 */
internal const val LastEndedInterruptedSql = """
    SELECT durationMs IS NULL OR source IN (:rebuilt) FROM sessions
    WHERE id = MAX(
        COALESCE((SELECT id FROM sessions WHERE stopwatchId = :first AND +endedAtWallMs IS NOT NULL
                  ORDER BY id DESC LIMIT 1), -1),
        COALESCE((SELECT id FROM sessions WHERE stopwatchId = :second AND +endedAtWallMs IS NOT NULL
                  ORDER BY id DESC LIMIT 1), -1))
"""

/**
 * The last condition only spares reading the whole log, and takes nothing the others would keep: one
 * stopwatch's segments do not overlap, so none that began before its latest start at or before the
 * range can reach into the range.
 */
internal const val MeasuredBetweenSql = """
    SELECT * FROM sessions
    WHERE stopwatchId IN (:first, :second) AND durationMs IS NOT NULL
      AND startedAtWallMs < :toWallMs AND startedAtWallMs + durationMs > :fromWallMs
      AND startedAtWallMs >= MIN(
          COALESCE((SELECT MAX(startedAtWallMs) FROM sessions
                    WHERE stopwatchId = :first AND startedAtWallMs <= :fromWallMs), :fromWallMs),
          COALESCE((SELECT MAX(startedAtWallMs) FROM sessions
                    WHERE stopwatchId = :second AND startedAtWallMs <= :fromWallMs), :fromWallMs))
    ORDER BY startedAtWallMs
"""

/** One completed run, assembled from its segments. See [SessionEntity] for what a run is. */
data class RunSummary(
    val stopwatchId: String,
    val runId: Long,
    val segments: Int,
    val totalMs: Long,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long?,
)

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity): Long

    /** Closes the most recent still-open segment for this stopwatch. */
    @Query(
        """
        UPDATE sessions
        SET endedAtWallMs = :endedAtWallMs, durationMs = :durationMs
        WHERE id = (
            SELECT id FROM sessions
            WHERE stopwatchId = :stopwatchId AND endedAtWallMs IS NULL
            ORDER BY id DESC LIMIT 1
        )
        """,
    )
    suspend fun closeOpenSession(stopwatchId: String, endedAtWallMs: Long, durationMs: Long): Int

    /**
     * Closes segments left open by a reboot, recording that they ended but deliberately leaving
     * [SessionEntity.durationMs] null — the measurement was lost with the monotonic clock and there
     * is no honest value to put there.
     */
    @Query(
        """
        UPDATE sessions
        SET endedAtWallMs = :endedAtWallMs
        WHERE stopwatchId = :stopwatchId AND endedAtWallMs IS NULL
        """,
    )
    suspend fun abandonOpenSessions(stopwatchId: String, endedAtWallMs: Long): Int

    /** [s8h] This stopwatch's still-open segment, if any — the one [closeOpenSession] would close. */
    @Query(
        """
        SELECT * FROM sessions
        WHERE stopwatchId = :stopwatchId AND endedAtWallMs IS NULL
        ORDER BY id DESC LIMIT 1
        """,
    )
    suspend fun openSession(stopwatchId: String): SessionEntity?

    /**
     * Which of a pair's two members most recently *started* a segment — the one holding the baton
     * (PLAN §13c.2).
     *
     * **Ordered by `id`, not by a timestamp**, and that is the point rather than a shortcut. Rows are
     * inserted on `Started`, so the autoincrement primary key is insertion order and therefore start
     * order; a wall-clock column would be a second, worse answer to the same question, since it can
     * be dragged around by the user or by NTP between two handovers seconds apart.
     *
     * Scoped by [pairSessionId] rather than by `runId`, which would be the obvious choice and is the
     * wrong one: a pair's two members keep their *own* run ids (§12.3), so there is no single run to
     * scope to. The pair session is the grouping that exists precisely because it is not derivable
     * from the rest — and a reset clears it, so a baton from a session the user has declared over
     * cannot be handed back.
     */
    @Query(
        """
        SELECT stopwatchId FROM sessions
        WHERE pairSessionId = :pairSessionId
        ORDER BY id DESC LIMIT 1
        """,
    )
    suspend fun lastPairHolder(pairSessionId: Long): String?

    /**
     * How long this stopwatch has been holding the baton, summed across any pauses inside the
     * holding — what `StopwatchState.heldMs` carries, brought back after a process kill (PLAN
     * §13c.4).
     *
     * **A holding ends at the other member's last segment**, which is what the subquery finds: a
     * handover is the only thing that ends one, and a handover is the other member starting. Every
     * segment of ours with a higher `id` therefore belongs to the current holding. `id` again rather
     * than a timestamp, for [lastPairHolder]'s reason — rows are inserted on `Started`, so the
     * primary key is start order and no clock is involved.
     *
     * For a stopwatch that is not half of a pair, [pairSessionId] is null, the subquery matches
     * nothing and this sums the whole run. Harmless: nothing outside the pair reads `heldMs`.
     *
     * `durationMs IS NOT NULL` for the usual reason — a segment a reboot destroyed has no
     * trustworthy measurement and must not be coalesced to zero.
     */
    @Query(
        """
        SELECT SUM(durationMs) FROM sessions
        WHERE stopwatchId = :stopwatchId AND runId = :runId AND durationMs IS NOT NULL
          AND id > COALESCE(
              (SELECT MAX(id) FROM sessions
               WHERE stopwatchId <> :stopwatchId AND pairSessionId = :pairSessionId),
              0)
        """,
    )
    suspend fun heldMs(stopwatchId: String, runId: Long, pairSessionId: Long?): Long?

    @Query("SELECT * FROM sessions ORDER BY id DESC LIMIT :limit")
    fun recent(limit: Int = 100): Flow<List<SessionEntity>>

    /**
     * [s8b] Whether the latest segment of either stopwatch ended **without a measurement** — which,
     * once a reboot's restore has run, means it was still running when the phone went down (the
     * restore closes it with no duration, by design). Null when there are no segments at all.
     *
     * How the screen tracker tells "was tracking at the reboot" from "the user had stopped it", with
     * no flag of its own: a stop leaves a measured segment, a reboot leaves an unmeasured one. `id`
     * order, because rows are inserted on start (see [lastPairHolder]).
     *
     * [s8i] A gap filled from Android's record ends on a *rebuilt* row, which has a duration but is
     * just as much the mark of an interruption — a user's stop is never rebuilt. So [rebuilt], the
     * sources such rows carry, count as unmeasured here.
     */
    @Query(LastEndedInterruptedSql)
    suspend fun lastEndedInterrupted(first: String, second: String, rebuilt: List<String>): Boolean?

    /**
     * The measured segments of two stopwatches that overlap [fromWallMs] until [toWallMs], oldest
     * first — what usage over a range is read from (PLAN §15, §16 step 4). A segment is laid out from
     * its start for its measured length, so its stored end is not consulted.
     */
    @Query(MeasuredBetweenSql)
    fun measuredBetween(first: String, second: String, fromWallMs: Long, toWallMs: Long): Flow<List<SessionEntity>>

    /** Wipes history. Used by the debug sample-data receiver; a "clear history" setting may want it. */
    @Query("DELETE FROM sessions")
    suspend fun deleteAll(): Int

    // ---- Stage 2 lives here. Every statistic is a query over this one table. ----

    /** "Average session" read as one uninterrupted stretch between pauses. */
    @Query("SELECT AVG(durationMs) FROM sessions WHERE durationMs IS NOT NULL")
    fun averageSegmentMs(): Flow<Double?>

    /** "Average session" read as everything between two resets. */
    @Query(
        """
        SELECT AVG(total) FROM (
            SELECT SUM(durationMs) AS total FROM sessions
            WHERE durationMs IS NOT NULL
            GROUP BY stopwatchId, runId
        )
        """,
    )
    fun averageRunMs(): Flow<Double?>

    @Query("SELECT COUNT(*) FROM sessions WHERE durationMs IS NOT NULL")
    fun completedSegmentCount(): Flow<Int>

    /**
     * How often the user reaches for start/stop — one of the stage 2 questions.
     *
     * `COUNT(DISTINCT runId)` would be wrong: `runId` counts up per stopwatch and starts at zero for
     * each, so one stopwatch's run 3 and another's run 3 are different runs sharing a number. A pair
     * (§12) resets both members together and would therefore have been undercounted by about half.
     * The real key is `(stopwatchId, runId)`, which is what `runs()` below already groups by.
     */
    @Query("SELECT COUNT(*) FROM (SELECT DISTINCT stopwatchId, runId FROM sessions)")
    fun runCount(): Flow<Int>

    @Query("SELECT SUM(durationMs) FROM sessions WHERE durationMs IS NOT NULL")
    fun totalTrackedMs(): Flow<Long?>

    /** Segments whose measurement was lost to a reboot. Worth surfacing rather than hiding. */
    @Query("SELECT COUNT(*) FROM sessions WHERE endedAtWallMs IS NOT NULL AND durationMs IS NULL")
    fun abandonedSegmentCount(): Flow<Int>

    // ---- The same questions, scoped to one stopwatch. ----
    //
    // The unscoped versions above answer "everything this app has ever tracked", which stays a real
    // question. They are the wrong tool for one member of a pair (§12): averaging one member's
    // stretches together with the other's mixes two different questions into a number that describes
    // neither. Stage 6's per-category stopwatches will want these for the same reason. Others follow
    // this shape when something needs them.

    /** For a pair, the swap interval *is* the segment, so this is "how long before the baton passes". */
    @Query(
        "SELECT AVG(durationMs) FROM sessions WHERE stopwatchId = :stopwatchId AND durationMs IS NOT NULL",
    )
    fun averageSegmentMs(stopwatchId: String): Flow<Double?>

    @Query(
        "SELECT SUM(durationMs) FROM sessions WHERE stopwatchId = :stopwatchId AND durationMs IS NOT NULL",
    )
    fun totalTrackedMs(stopwatchId: String): Flow<Long?>

    /** `DISTINCT runId` is safe here, unlike in the unscoped version: the stopwatch is already fixed. */
    @Query("SELECT COUNT(DISTINCT runId) FROM sessions WHERE stopwatchId = :stopwatchId")
    fun runCount(stopwatchId: String): Flow<Int>

    /**
     * How a pair's day alternated: one row per member per session, in session order.
     *
     * The query §12.3 is written for, here for the same reason the rest of stage 2's are (§8) — Room
     * type-checks it against the schema, so "the log can answer this" is compiler-verified rather
     * than asserted. Nothing reads it yet.
     */
    @Query(
        """
        SELECT pairSessionId,
               stopwatchId,
               COUNT(*) AS segments,
               SUM(durationMs) AS totalMs,
               MIN(startedAtWallMs) AS startedAtWallMs,
               MAX(endedAtWallMs) AS endedAtWallMs
        FROM sessions
        WHERE pairSessionId IS NOT NULL AND durationMs IS NOT NULL
        GROUP BY pairSessionId, stopwatchId
        ORDER BY pairSessionId DESC, stopwatchId
        """,
    )
    fun pairSessions(): Flow<List<PairSessionSummary>>

    @Query(
        """
        SELECT stopwatchId,
               runId,
               COUNT(*) AS segments,
               SUM(durationMs) AS totalMs,
               MIN(startedAtWallMs) AS startedAtWallMs,
               MAX(endedAtWallMs) AS endedAtWallMs
        FROM sessions
        WHERE durationMs IS NOT NULL
        GROUP BY stopwatchId, runId
        ORDER BY startedAtWallMs DESC
        """,
    )
    fun runs(): Flow<List<RunSummary>>
}

@Dao
interface GoalReachDao {
    @Insert
    suspend fun insert(reach: GoalReachEntity)

    @Query("SELECT * FROM goal_reaches WHERE stopwatchId = :stopwatchId ORDER BY id DESC LIMIT :limit")
    fun recent(stopwatchId: String, limit: Int = 100): Flow<List<GoalReachEntity>>

    /**
     * How many goals this stopwatch has ever met. Stage 11's raw material, and written the way the
     * rest of stage 2's queries are (§8) — present so Room type-checks the claim that the log can
     * answer it, called by nothing yet.
     */
    @Query("SELECT COUNT(*) FROM goal_reaches WHERE stopwatchId = :stopwatchId")
    fun count(stopwatchId: String): Flow<Int>

    /** Wipes history, for the debug sample-data receiver's CLEAR alongside [SessionDao.deleteAll]. */
    @Query("DELETE FROM goal_reaches")
    suspend fun deleteAll(): Int
}

/**
 * [s13] The timer registry. The built-ins are seeded by the database itself; a deleted timer's row
 * stays, marked, and only [deletedIds] still sees it.
 */
@Dao
interface TimerDao {
    @Query("SELECT * FROM timers WHERE deletedAtWallMs IS NULL ORDER BY position")
    fun all(): Flow<List<TimerEntity>>

    /** Deleted timers, so a deleted built-in is not put back as one the rows do not list yet. */
    @Query("SELECT id FROM timers WHERE deletedAtWallMs IS NOT NULL")
    fun deletedIds(): Flow<List<String>>

    @Query("UPDATE timers SET deletedAtWallMs = :atWallMs WHERE id = :id")
    suspend fun markDeleted(id: String, atWallMs: Long)

    @Query("UPDATE timers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("SELECT position FROM timers WHERE id IN (:ids) ORDER BY position")
    suspend fun positionsOf(ids: List<String>): List<Int>

    @Query("UPDATE timers SET position = :position WHERE id = :id")
    suspend fun setPosition(id: String, position: Int)

    /** [s13b] A one-off read, for the DataStore copy, which must know which timers exist. */
    @Query("SELECT id FROM timers")
    suspend fun ids(): List<String>

    /**
     * [s8] Adds a timer, or leaves an existing one with that id exactly as it is — its name, place
     * and settings included. That is what lets the screen tracker's switch be turned off and on
     * again without the tracker forgetting how it was set up.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(timer: TimerEntity)

    /** [s8] One past the last place in the list, for a timer being added at the end. */
    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM timers")
    suspend fun nextPosition(): Int

    // [s13b] One setter per flag rather than an @Update of the whole row: a toggle changes one column,
    // and a whole-row write would carry every *other* column's value as of whenever it was read.

    @Query("UPDATE timers SET symbolClock = :enabled WHERE id = :id")
    suspend fun setSymbolClock(id: String, enabled: Boolean)

    @Query("UPDATE timers SET keepAwake = :enabled WHERE id = :id")
    suspend fun setKeepAwake(id: String, enabled: Boolean)

    @Query("UPDATE timers SET panelCollapsed = :collapsed WHERE id = :id")
    suspend fun setPanelCollapsed(id: String, collapsed: Boolean)

    @Query("UPDATE timers SET resetMode = :enabled WHERE id = :id")
    suspend fun setResetMode(id: String, enabled: Boolean)

    @Query("UPDATE timers SET notification = :enabled WHERE id = :id") // [flip2]
    suspend fun setNotification(id: String, enabled: Boolean)

    @Query("UPDATE timers SET colour = :colour WHERE id = :id") // [colour] null is the default scheme
    suspend fun setColour(id: String, colour: Int?)

    @Query("UPDATE timers SET name = :name WHERE id = :id") // [name] null is "not named": the kind's label
    suspend fun setName(id: String, name: String?)

    /** [picker] Wears a colour made on the ring *and* remembers it, in one write so the two cannot part. */
    @Query("UPDATE timers SET colour = :colour, customColour = :colour WHERE id = :id")
    suspend fun setCustomColour(id: String, colour: Int)

    @Query("UPDATE timers SET durationMs = :durationMs WHERE id = :id")
    suspend fun setDuration(id: String, durationMs: Long)

    @Query("UPDATE timers SET ringUntilStopped = :enabled WHERE id = :id")
    suspend fun setRingUntilStopped(id: String, enabled: Boolean)

    @Query("UPDATE timers SET addStepMs = :stepMs WHERE id = :id")
    suspend fun setAddStep(id: String, stepMs: Long)

    /** Uses a step made on the picker *and* remembers it, in one write, as [setCustomColour] does. */
    @Query("UPDATE timers SET addStepMs = :stepMs, customAddStepMs = :stepMs WHERE id = :id")
    suspend fun setCustomAddStep(id: String, stepMs: Long)

    @Query("UPDATE timers SET extraMs = :extraMs WHERE id = :id")
    suspend fun setExtra(id: String, extraMs: Long)

    @Query("UPDATE timers SET ringtone = :ringtone, ringtoneTitle = :title, ringtoneArtist = :artist WHERE id = :id")
    suspend fun setRingtone(id: String, ringtone: String?, title: String?, artist: String?)

    /** How many timers play [ringtone]: a countdown's is in its own row, an alarm's in `alarms`. */
    @Query(
        "SELECT COUNT(*) FROM timers LEFT JOIN alarms ON alarms.timerId = timers.id " +
            "WHERE timers.deletedAtWallMs IS NULL AND (timers.ringtone = :ringtone OR alarms.ringtone = :ringtone)",
    )
    suspend fun playing(ringtone: String): Int

    @Query("UPDATE timers SET targetPercent = :percent WHERE id = :id")
    suspend fun setTargetPercent(id: String, percent: Int?)

    @Query("SELECT * FROM timers WHERE id = :id AND deletedAtWallMs IS NULL")
    suspend fun get(id: String): TimerEntity?

    /** Room for a timer at [position], it and everything after moving on, deleted rows too. */
    @Query("UPDATE timers SET position = position + 1 WHERE position >= :position")
    suspend fun makeRoomAt(position: Int)
}

/** [s13b] Every timer's targets. */
@Dao
interface GoalDao {
    @Query("SELECT * FROM goals")
    fun all(): Flow<List<GoalEntity>>

    /** Ignore, not replace: the row *is* its key, so an existing one is already exactly this. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(goal: GoalEntity)

    @Query("DELETE FROM goals WHERE timerId = :timerId AND targetMs = :targetMs")
    suspend fun delete(timerId: String, targetMs: Long)
}

/** Every alarm's settings. Deleted alarms' rows stay, and are dropped where they meet the registry. */
@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms")
    fun all(): Flow<List<AlarmEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(alarm: AlarmEntity)

    /** On again counts a one-time alarm's ring from now, so it is not spent the moment it is on. */
    @Query("UPDATE alarms SET enabled = :enabled, setAtWallMs = :atWallMs, snoozedUntilWallMs = NULL WHERE timerId = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, atWallMs: Long)

    /** Setting a time is meaning it: on, counted from now, and any snooze for the old time dropped. */
    @Query(
        "UPDATE alarms SET hour = :hour, minute = :minute, enabled = 1, setAtWallMs = :atWallMs, " +
            "snoozedUntilWallMs = NULL WHERE timerId = :id",
    )
    suspend fun setTime(id: String, hour: Int, minute: Int, atWallMs: Long)

    @Query("UPDATE alarms SET snoozedUntilWallMs = :untilWallMs WHERE timerId = :id")
    suspend fun setSnooze(id: String, untilWallMs: Long?)

    /** A repeating alarm's ring skipped: see `Alarm.setAtWallMs`. */
    @Query("UPDATE alarms SET setAtWallMs = :atWallMs WHERE timerId = :id")
    suspend fun setCountedFrom(id: String, atWallMs: Long)

    @Query("UPDATE alarms SET winsAtWallMs = :atWallMs WHERE timerId = :id")
    suspend fun setWinner(id: String, atWallMs: Long)

    @Query("UPDATE alarms SET winsAtWallMs = NULL WHERE timerId = :id AND winsAtWallMs = :atWallMs")
    suspend fun clearWinner(id: String, atWallMs: Long)

    @Query("UPDATE alarms SET noticeMs = :noticeMs WHERE timerId = :id")
    suspend fun setNotice(id: String, noticeMs: Long?)

    @Query("UPDATE alarms SET vibrate = :vibrate WHERE timerId = :id")
    suspend fun setVibrate(id: String, vibrate: Boolean)

    /** Null is the default alarm sound. Its name goes with it, so the two cannot part. */
    @Query("UPDATE alarms SET ringtone = :ringtone, ringtoneTitle = :title, ringtoneArtist = :artist WHERE timerId = :id")
    suspend fun setRingtone(id: String, ringtone: String?, title: String?, artist: String?)

    @Query("UPDATE alarms SET ringLook = :look WHERE timerId = :id")
    suspend fun setRingLook(id: String, look: String?)

    @Query("UPDATE alarms SET background = :background WHERE timerId = :id")
    suspend fun setBackground(id: String, background: String?)

    @Query("UPDATE alarms SET effect = :effect WHERE timerId = :id")
    suspend fun setEffect(id: String, effect: String?)

    @Query("UPDATE alarms SET mathOn = :on, mathDigits = :digits, mathCount = :count, mathOperations = :operations WHERE timerId = :id")
    suspend fun setMath(id: String, on: Boolean, digits: Int, count: Int, operations: Int)

    /** Counted from now as well: a one-time alarm made from a repeating one rings at its next time. */
    @Query("UPDATE alarms SET days = :days, setAtWallMs = :atWallMs WHERE timerId = :id")
    suspend fun setDays(id: String, days: Int, atWallMs: Long)

    @Query("SELECT * FROM alarms WHERE timerId = :id")
    suspend fun get(id: String): AlarmEntity?

    @Query("SELECT groupId FROM alarms WHERE timerId = :id")
    suspend fun groupOf(id: String): String?

    /** Joins a group, or with null undoes a join: the row's own values were never touched. */
    @Query("UPDATE alarms SET groupId = :groupId WHERE timerId = :id")
    suspend fun setGroup(id: String, groupId: String?)

    /** A group's members that still exist, in the registry's order. */
    @Query(
        "SELECT alarms.* FROM alarms JOIN timers ON timers.id = alarms.timerId " +
            "WHERE alarms.groupId = :groupId AND timers.deletedAtWallMs IS NULL ORDER BY timers.position",
    )
    suspend fun members(groupId: String): List<AlarmEntity>

    @Query("UPDATE alarms SET snoozedUntilWallMs = NULL WHERE groupId = :groupId")
    suspend fun clearSnoozes(groupId: String)

    /**
     * Out of its group, keeping what it had in it (PLAN §22): the group's shared values become its own,
     * and it rings only if both switches said so.
     */
    @Query(
        "UPDATE alarms SET hour = :hour, minute = :minute, days = :days, setAtWallMs = :setAtWallMs, " +
            "vibrate = :vibrate, noticeMs = :noticeMs, mathOn = :mathOn, mathDigits = :mathDigits, " +
            "mathCount = :mathCount, mathOperations = :mathOperations, enabled = enabled AND :groupOn, " +
            "groupId = NULL WHERE timerId = :id",
    )
    suspend fun leave(
        id: String,
        hour: Int,
        minute: Int,
        days: Int,
        setAtWallMs: Long,
        vibrate: Boolean,
        noticeMs: Long?,
        mathOn: Boolean,
        mathDigits: Int,
        mathCount: Int,
        mathOperations: Int,
        groupOn: Boolean,
    )
}

/** The alarm groups (PLAN §22): what their members share. A group with no members is deleted with its last. */
@Dao
interface AlarmGroupDao {
    @Query("SELECT * FROM alarm_groups")
    fun all(): Flow<List<AlarmGroupEntity>>

    @Query("SELECT * FROM alarm_groups WHERE id = :id")
    suspend fun get(id: String): AlarmGroupEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(group: AlarmGroupEntity)

    @Query("DELETE FROM alarm_groups WHERE id = :id")
    suspend fun delete(id: String)

    /** As `AlarmDao.setEnabled`: on again counts a one-time group's ring from now. */
    @Query("UPDATE alarm_groups SET enabled = :enabled, setAtWallMs = :atWallMs WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, atWallMs: Long)

    /** As `AlarmDao.setTime`: setting a time is meaning it. */
    @Query("UPDATE alarm_groups SET hour = :hour, minute = :minute, enabled = 1, setAtWallMs = :atWallMs WHERE id = :id")
    suspend fun setTime(id: String, hour: Int, minute: Int, atWallMs: Long)

    @Query("UPDATE alarm_groups SET setAtWallMs = :atWallMs WHERE id = :id")
    suspend fun setCountedFrom(id: String, atWallMs: Long)

    @Query("UPDATE alarm_groups SET days = :days, setAtWallMs = :atWallMs WHERE id = :id")
    suspend fun setDays(id: String, days: Int, atWallMs: Long)

    @Query("UPDATE alarm_groups SET noticeMs = :noticeMs WHERE id = :id")
    suspend fun setNotice(id: String, noticeMs: Long?)

    @Query("UPDATE alarm_groups SET vibrate = :vibrate WHERE id = :id")
    suspend fun setVibrate(id: String, vibrate: Boolean)

    @Query("UPDATE alarm_groups SET mathOn = :on, mathDigits = :digits, mathCount = :count, mathOperations = :operations WHERE id = :id")
    suspend fun setMath(id: String, on: Boolean, digits: Int, count: Int, operations: Int)

    @Query("UPDATE alarm_groups SET name = :name WHERE id = :id")
    suspend fun setName(id: String, name: String?)
}

@Dao
interface LapDao {
    @Query("SELECT * FROM laps WHERE stopwatchId = :stopwatchId ORDER BY lapIndex")
    suspend fun forStopwatch(stopwatchId: String): List<LapEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(lap: LapEntity)

    @Query("DELETE FROM laps WHERE stopwatchId = :stopwatchId")
    suspend fun clear(stopwatchId: String)
}
