package non.finite.time.vortex.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Live state of one stopwatch, so a killed process can be restored.
 *
 * This is the only table that is overwritten in place. Everything else is append-only history.
 */
@Entity(tableName = "stopwatches")
data class StopwatchEntity(
    @PrimaryKey val id: String,
    val accumulatedMs: Long,
    val startedAtElapsedRt: Long?,
    val bootInstantMs: Long?,
    val runId: Long,
    /** Reserved for stage 6; present from v1 so categories need no migration. */
    val categoryId: String?,
    /** Which pair session this stopwatch is currently part of, if any. PLAN §12.3. */
    val pairSessionId: Long?,
)

/**
 * One run segment: a single start-to-pause stretch. The append-only log everything downstream reads.
 *
 * Two levels of grouping are recorded, and neither is interpreted here:
 *  - a **segment** is one row, bounded by pause/resume;
 *  - a **run** is every row sharing a [runId], bounded by reset.
 *
 * Stage 2 can therefore answer "average session length" under either reading of the word without a
 * schema change.
 *
 * Durations are measured with the monotonic clock and stored as a computed [durationMs]; the
 * wall-clock columns exist only so sessions can be grouped by day and shown to a human. Storing an
 * elapsed-realtime value here would be meaningless across reboots.
 */
@Entity(
    tableName = "sessions",
    indices = [
        Index("stopwatchId"),
        Index("startedAtWallMs"),
        Index("categoryId"),
        Index("runId"),
        Index("pairSessionId"),
        // A stopwatch's open segment, and its segments over a range of time. Without these both reads
        // walk every row the stopwatch has, which for the screen tracker is nearly every row there is.
        Index("stopwatchId", "endedAtWallMs"),
        Index("stopwatchId", "startedAtWallMs"),
    ],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val stopwatchId: String,
    val runId: Long,
    val categoryId: String?,
    /** Name of a [non.finite.time.vortex.core.engine.SessionSource]. */
    val source: String,
    val startedAtWallMs: Long,
    val endedAtWallMs: Long?,
    /**
     * Null means this segment has no trustworthy measurement: either it is still running, or the
     * device rebooted while it was running and the monotonic measurement was lost. Statistics filter
     * these out rather than guessing at them.
     */
    val durationMs: Long?,
    /**
     * Ties this segment to the pair session it belongs to; null for a stopwatch that is not half of
     * a pair.
     *
     * The third level of grouping, and the only one that is not derivable from the rest (PLAN §12.3).
     * A pair's two members keep their own [runId]s, and those advance in lockstep only while every
     * reset reaches both — which the UI arranges and the notification's reset button can defeat. This
     * records the association instead of inferring it.
     */
    val pairSessionId: Long?,
)

/**
 * One goal being reached (PLAN §13.7). Append-only history, like [SessionEntity] and unlike [LapEntity].
 *
 * A table of its own rather than a flag on [LapEntity]: a lap and a reached goal are different
 * gestures, and folding them together would be interpreting at write time, which §1.4 forbids. Laps
 * are also live state — they are restored into the engine and cleared by a reset — whereas these are
 * history and are never cleared.
 *
 * Nothing reads it yet. It is here now because stage 11 (points) will want it and stage 2 may, and a
 * column added ahead of its stage is free where a migration is not.
 */
@Entity(tableName = "goal_reaches", indices = [Index("stopwatchId"), Index("runId")])
data class GoalReachEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val stopwatchId: String,
    val runId: Long,
    /**
     * The target, which is also the stopwatch's elapsed value at the moment it was reached — one
     * number doing both jobs, because a goal *is* an elapsed time.
     */
    val targetMs: Long,
    /**
     * Wall-clock label only, and derived rather than observed: nothing was watching at the instant
     * the goal was passed, so this is worked back from the end of the segment that crossed it. It
     * can be a little off if the clock was changed mid-segment, which is why it labels and never
     * measures (§1.1). The trustworthy number is [targetMs], and it is monotonic.
     */
    val atWallMs: Long,
)

/**
 * [s13] One timer the user has — the registry stage 13 is built on (PLAN §3 stage 13, step 2a).
 *
 * Which timers exist, of what kind, named what, in what order — and, since step 2b, how each is
 * configured; goals, being a list, are [GoalEntity]'s. Overwritten in place, like [StopwatchEntity]
 * and unlike the log — this is the current state of the user's collection, not a history of it.
 *
 * [s13b] The settings columns carry `defaultValue = "0"` because v5 adds them with `ALTER TABLE …
 * DEFAULT 0`, and Room validates the migrated table against these annotations: a column whose default
 * the entity does not declare fails that check and the app refuses to open.
 *
 * Which of the engine's stopwatches a timer owns is **not** a column: it is derived from [id] and
 * [kind] (`TimerKind.stopwatchIds`), so there is nothing here that could disagree with the log.
 */
@Entity(tableName = "timers")
data class TimerEntity(
    /** A `TimerId`. Never shown and never changed. */
    @PrimaryKey val id: String,
    /** A `TimerKind`, by name. Renaming a kind constant is therefore a migration. */
    val kind: String,
    /**
     * What the user called it, or null for "not named yet" — the screen then shows the kind's own
     * label. Null rather than a stored "Stopwatch", so that an unnamed timer's label stays a label
     * (it can follow the language, or a better word) instead of freezing into data.
     */
    val name: String?,
    /** Order in the overview list (PLAN §9c.3): by creation, then wherever the user drags it. */
    val position: Int,
    /** A label only (§1.1). For the two built-in timers, when they first ran, if they ever did. */
    val createdAtWallMs: Long,
    /** [s13b] Stage 7: symbols instead of the time while running (PLAN §11). */
    @ColumnInfo(defaultValue = "0") val symbolClock: Boolean = false,
    /** [s13b] Hold the screen on while running and on screen (PLAN §15b). */
    @ColumnInfo(defaultValue = "0") val keepAwake: Boolean = false,
    /** [s13b] A pair's display mode (§12.2). Meaningless on any other kind, and left false there. */
    @ColumnInfo(defaultValue = "0") val resetMode: Boolean = false,
    /**
     * [flip2] Whether this timer puts its ongoing notification in the shade (PLAN §18.1). On by default,
     * which is what every timer did before it existed. Only ever *narrows* the app-wide switch: the
     * shade shows a timer when both are on. Ignored by the screen tracker, whose notification is what
     * keeps it tracking.
     */
    @ColumnInfo(defaultValue = "1") val notification: Boolean = true,
    /**
     * [flip2] The seed colour (ARGB) this timer's whole scheme is derived from (§18.1), or null for the
     * app's default scheme. Added with [notification] so the two cost one migration; nothing reads it
     * until the picker exists (§18.1 step 3).
     */
    val colour: Int? = null,
    /**
     * [picker] The last colour made on the picker's ring (§18.1 step 3b), kept when a preset is chosen
     * after it, so the strip's custom slot can offer it back (the user's call, 2026-10-12). Null until
     * one is made. Separate from [colour], which is whatever the timer wears now.
     */
    val customColour: Int? = null,
    /**
     * A countdown's length, and so also the last one set: the picker opens at it. Null on every other
     * kind, and on a countdown nobody has set yet.
     */
    val durationMs: Long? = null,
    /** A countdown at zero rings until stopped, or alerts once. Meaningless on any other kind. */
    @ColumnInfo(defaultValue = "1") val ringUntilStopped: Boolean = true,
    /** What a countdown's add-time button adds. A setting, like the duration. */
    @ColumnInfo(defaultValue = "60000") val addStepMs: Long = 60_000L,
    /** The last step made on the picker, kept when a preset replaces it, as [customColour] is. */
    val customAddStepMs: Long? = null,
    /**
     * Time added to the countdown's current run, cleared when it resets. State rather than a setting,
     * kept here because it has to survive the process as the duration does, and folding it into the
     * duration instead would lengthen every later run as well.
     */
    @ColumnInfo(defaultValue = "0") val extraMs: Long = 0L,
    /** What a countdown rings with: a sound's URI, or null for the default alarm sound. */
    val ringtone: String? = null,
    /** [ringtone]'s title and artist, read once when it was picked, as an alarm's are. */
    val ringtoneTitle: String? = null,
    val ringtoneArtist: String? = null,
    /** A pair's target: the least share of a run, in percent, its first member should hold. Null for none. */
    val targetPercent: Int? = null,
    /**
     * When the user deleted it, a label only (§1.1), or null while it exists. The row is kept so that
     * history can still name and colour a deleted timer's runs; nothing else reads a deleted row.
     */
    val deletedAtWallMs: Long? = null,
    /** Off: out of the pages and the dock, and out of the overview outside edit mode. */
    @ColumnInfo(defaultValue = "1") val enabled: Boolean = true,
    /** Its page's panel (the laps or goals, the tracker's totals) folded away by the user. */
    @ColumnInfo(defaultValue = "0") val panelCollapsed: Boolean = false,
)

/**
 * [s13b] One target time on one timer (stage 5, PLAN §13.1).
 *
 * A table rather than a column because a timer has any number of them. The key is the pair, so a
 * target cannot be stored twice — the distinctness `Goals.of` enforced on the way out of DataStore is
 * now the schema's. Keyed by *timer*, not by counter: a goal is set on the thing the user sees.
 */
@Entity(tableName = "goals", primaryKeys = ["timerId", "targetMs"])
data class GoalEntity(
    val timerId: String,
    val targetMs: Long,
)

/**
 * One alarm's settings (PLAN §18.4.C), keyed by its registry row as goals are. A table rather than
 * columns on [TimerEntity], which would carry them, unused, on every other kind.
 */
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey val timerId: String,
    val hour: Int,
    val minute: Int,
    /** A bit per day, Monday lowest; 0 rings once. */
    val days: Int,
    val enabled: Boolean,
    /** What a one-time alarm's ring is counted from; see `Alarm.setAtWallMs`. */
    val setAtWallMs: Long,
    val ringtone: String?,
    val snoozedUntilWallMs: Long?,
    @ColumnInfo(defaultValue = "1") val vibrate: Boolean = true,
    /**
     * The ring screen's background, by its key (`RingBackgrounds`); null is the default. Added ahead
     * for a picture of one's own, which will be stored here too.
     */
    val background: String? = null,
    /** The ring screen's look, by its key; null is the default, `surprise` a new pick every ring. */
    val ringLook: String? = null,
    /** [ringtone]'s title and artist, read once when it was picked rather than every time it is shown. */
    val ringtoneTitle: String? = null,
    val ringtoneArtist: String? = null,
    /** How long before its ring the next-alarm notice shows; null is the default, a day. */
    val noticeMs: Long? = null,
    /** What moves over the ring screen's background, by its key (`RingEffects`); null is none. */
    val effect: String? = null,
    /** Its sums before stopping (`AlarmMath`); [mathOperations] a bit per operation, addition lowest. */
    @ColumnInfo(defaultValue = "0") val mathOn: Boolean = false,
    @ColumnInfo(defaultValue = "2") val mathDigits: Int = 2,
    @ColumnInfo(defaultValue = "1") val mathCount: Int = 1,
    @ColumnInfo(defaultValue = "3") val mathOperations: Int = 3,
    /** Chosen to win its set's ring at this instant (`Alarm.winsAtWallMs`); null for none. */
    val winsAtWallMs: Long? = null,
    /**
     * The group it is a member of (PLAN §22), or null. While set, the group's row holds everything a
     * group shares and this row's copies of those go unread — kept, not cleared, so a join undone
     * before it settles returns the alarm exactly as it was.
     */
    val groupId: String? = null,
)

/**
 * An alarm group (PLAN §22): what its members share, held once. Each member's own settings — sound,
 * look, background, effect, colour, and its own on/off — stay on its `alarms` and `timers` rows.
 */
@Entity(tableName = "alarm_groups")
data class AlarmGroupEntity(
    @PrimaryKey val id: String,
    /** The members' one name, or null for the kind's label. */
    val name: String?,
    val hour: Int,
    val minute: Int,
    /** As `AlarmEntity.days`. */
    val days: Int,
    /** The group's own switch, over its members' (§22): off, none rings, and each keeps its own. */
    val enabled: Boolean,
    /** As `AlarmEntity.setAtWallMs`, shared: so a one-time group is spent together. */
    val setAtWallMs: Long,
    val vibrate: Boolean,
    val noticeMs: Long?,
    val mathOn: Boolean,
    val mathDigits: Int,
    val mathCount: Int,
    val mathOperations: Int,
)

@Entity(tableName = "laps", indices = [Index("stopwatchId")])
data class LapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val stopwatchId: String,
    val runId: Long,
    val lapIndex: Int,
    val atElapsedMs: Long,
)
