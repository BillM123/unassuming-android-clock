package non.finite.time.vortex.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey // [lastgoal]
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import non.finite.time.vortex.core.engine.UsageDays
import non.finite.time.vortex.core.engine.UsageRange
import non.finite.time.vortex.core.engine.UsageSpan
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmGroup
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.DefaultAddStepMs
import non.finite.time.vortex.core.model.DefaultCountdownMs
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.AlarmGroupEntity
import non.finite.time.vortex.data.db.GoalEntity
import non.finite.time.vortex.data.db.StopwatchDatabase
import non.finite.time.vortex.data.db.TimerEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * The single DataStore instance for the process.
 *
 * It has to be a property delegate on [Context] and it has to be top-level: DataStore throws if two
 * instances are ever opened over the same file, and the delegate is what guarantees there is only
 * one. [AppContainer][non.finite.time.vortex.AppContainer] reads it once and hands the result to
 * [SettingsRepository], so nothing else in the app ever touches this.
 */
internal val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
)

/**
 * Every user setting, as one value.
 *
 * A data class rather than a flow per setting, so that a screen reading three settings recomposes on
 * one emission instead of three, and so adding a setting is one field rather than one more plumbing
 * chain. Defaults live here and nowhere else — a missing key and a fresh install take the same path.
 */
data class Settings(
    val pureBackground: Boolean = false,
    /** Whether a running stopwatch puts a notification in the shade. */
    val notificationEnabled: Boolean = true,
    /**
     * Whether the runtime notification permission has already been asked for once.
     *
     * Stored rather than derived because there is nothing to derive it from: the platform can say
     * whether the permission is granted, but not whether *we* have ever put the dialog in front of
     * this user. Without it, every launch of a stopwatch would re-ask someone who has already said no.
     *
     * Only meaningful on API 33+, where the permission exists at all.
     */
    val notificationPermissionRequested: Boolean = false,
    /**
     * [s8] Whether the app offers the screen tracker at all (PLAN §16) — a capability switch, not the
     * tracker's own on/off. Off hides it and stops it; whether it is tracking *now* is the tracker's.
     */
    val screenTracking: Boolean = false,
    /**
     * [s8b] Whether a lit screen counts as use without an unlock (PLAN §3 stage 8). Off by default:
     * the unlock is what says the phone is being used. On, for the user breaking a habit of
     * glancing at the time, where the glance is exactly what they want counted.
     */
    val screenLitCounts: Boolean = false,
    /**
     * [s8j] Whether the tracker's notification pops up when a screen-on stretch begins (PLAN §16b.4),
     * so the stretch that just ended is harder to ignore. App-wide rather than on the tracker's
     * registry row: there is only ever one tracker, and a new column would wipe a debug build's log.
     * Its home may move — a quick tile is in mind.
     */
    val screenPopUp: Boolean = false,
    /**
     * The range the tracker's totals and ring are read over (PLAN §20), or null for none shown.
     * App-wide for [screenPopUp]'s reason.
     */
    val screenUsageSpan: UsageSpan? = UsageSpan.TODAY,
    /** The days last picked on the range's calendar: what [UsageSpan.CUSTOM] reads. Kept under any range. */
    val screenCustomDays: UsageDays? = null,
    /** The tracker's week begins on the other of Sunday and Monday than the locale's. */
    val screenWeekFlipped: Boolean = false,
    /** How long a day the screen is meant to stay off, or null for no goal. A range's is this per day. */
    val screenOffGoalMs: Long? = null,
    /**
     * The ranges whose off goal the ring has already celebrated, each with the highest goal it
     * celebrated there, so a reach is celebrated once and not at every look, and a lower goal is
     * inside what was already celebrated. Not "reached", which stays derived: this is only what was
     * shown.
     */
    val screenCelebrated: Map<UsageRange, Long> = emptyMap(),
    /**
     * [lastgoal] The last goal target confirmed in the picker, where the next new goal starts (PLAN
     * §15c), or null before any. Stored so it outlives closing the app (the user's call, 2026-10-13).
     * App-wide while there is one stopwatch; per timer is stage 13's question, and a column then.
     */
    val lastGoalTarget: Long? = null,
    /**
     * The pages in the user's order, by kind name (PLAN §18.4: pages are per kind). Kinds missing from
     * it, such as one added in a later version, follow in their own order.
     */
    val pageOrder: List<String> = emptyList(),
    /** The pages switched off, by kind name. The tracker's is [screenTracking] instead. */
    val pagesOff: Set<String> = emptySet(),
    /**
     * Many timers (PLAN §9c.5): adds the overview above the pages. A capability rather than a mode, so
     * off is the app exactly as it was.
     */
    val manyTimers: Boolean = false,
    /** With [manyTimers] on, whether the dock stays. Off, the overview is the only way between pages. */
    val manyTimersDock: Boolean = true,
    /**
     * With [manyTimers] off, whether the alarms' page is a list of them rather than the first alone
     * (PLAN §18.4.D). Wanting more than one alarm is far commoner than wanting more than one stopwatch.
     */
    val severalAlarms: Boolean = false,
    /**
     * Alarms listed by time of day rather than in the user's order. Only the lists: the one alarm a page
     * shows with [severalAlarms] off stays the first made, so sorting never swaps it out.
     */
    val sortAlarms: Boolean = false,
    /** The app a sound is fetched from in one tap, as a flattened component; null until one is starred. */
    val soundSource: String? = null,
    /**
     * How long the egg — every page off — has been looked at, all visits together. Added to as it is
     * looked at rather than derived (§1.1 is about the timers' measurements, and this is a joke's).
     */
    val eggSeenMs: Long = 0L,
    /**
     * How long a countdown set to ring until stopped rings before giving up, or 0 for until stopped
     * after all. App-wide, as a stock clock's "silence after" is: it is about the phone being left,
     * not about any one countdown. Five minutes, the user's call (Google's Clock gives alarms ten).
     */
    val ringForMs: Long = DefaultRingForMs,
    /**
     * How long an alarm rings before giving up, 0 for never: apart from a countdown's [ringForMs], since
     * one meant to get someone out of bed can want longer. Ten minutes, as Google's Clock gives.
     */
    val alarmRingForMs: Long = 10 * 60_000L,
    /** How long an alarm's Snooze waits. */
    val snoozeMs: Long = 10 * 60_000L,
    /** An alarm starts quiet and rises to the alarm volume, rather than starting at it. */
    val risingVolume: Boolean = false,
    /** A ring's preview opens silent. Its own mute tile is this same setting. */
    val previewMuted: Boolean = false,
    /** Alarms may ask for sums before they stop (an alarm's own `math`); off, none does, whatever it holds. */
    val annoyingAlarms: Boolean = false,
    /** Where a photo background's light or dark comes from: the photo, or the phone. */
    val photoColours: PhotoColours = PhotoColours.Always,
    /**
     * An alarm rings at least [alarmRingForMs], and a track still playing then plays to its end before
     * it gives up. A short sound loops the whole time either way, so nobody misses an alarm for having
     * picked a short one.
     */
    val finishTrack: Boolean = false,

    // [s13b] ---- Per-timer, and no longer in DataStore ----
    //
    // Everything below is read from the timer registry (`timers`, `goals`, `alarms` and `alarm_groups` in
    // Room) and assembled by [withTimers]. What belongs to a counter is keyed by the counter's id, what
    // belongs to the timer by the timer's: the key's type says which.

    /**
     * Timers switched off (stage 13 step 4c): out of the pages and the dock. A kind's page is on while
     * any of its timers is, so its Settings switch is "all of this kind".
     */
    val timersOff: Set<TimerId> = emptySet(),
    /** The stopwatches showing symbols instead of digits (stage 7, PLAN §11). */
    val symbolClockIds: Set<StopwatchId> = emptySet(),
    /**
     * The pairs in reset mode (PLAN §12.2): showing only the stretch since a member took the baton,
     * rather than its running total. By pair timer, each from its own row (stage 13 step 3b).
     */
    val resetModePairs: Set<TimerId> = emptySet(),
    /** Each stopwatch's target times (stage 5, PLAN §13.7). A stopwatch with no entry has none. */
    val goals: Map<StopwatchId, Goals> = emptyMap(),
    /** The stopwatches that keep the screen awake while they run and are on screen (§15b). */
    val keepAwakeIds: Set<StopwatchId> = emptySet(),
    /**
     * The pairs that keep the screen awake. By timer rather than spread over a pair's two counters,
     * which would invent a per-member setting nobody set.
     */
    val awakePairs: Set<TimerId> = emptySet(),
    /** The timers whose page has its panel folded away. */
    val collapsedPanels: Set<TimerId> = emptySet(),
    /**
     * [flip2] The stopwatches whose own notification toggle is off (PLAN §18.1). Stored the other way
     * round from the column on purpose: empty is "every timer may show", which is what a default
     * `Settings` — a preview, a test, the instant before the registry is read — ought to mean, and
     * what the app did before per-timer notifications existed.
     */
    val silencedIds: Set<StopwatchId> = emptySet(),
    /** [flip2] The pairs whose own notification toggle is off, or whose page is. By timer, as [awakePairs]. */
    val silencedPairs: Set<TimerId> = emptySet(),
    /**
     * [colour] Each timer's seed colour (ARGB), by timer rather than by counter: a colour belongs to
     * the page the user sees, and the pair's and tracker's are one each, not one per member. A timer
     * with no entry draws in the app's default scheme (PLAN §18.1).
     */
    val colours: Map<TimerId, Int> = emptyMap(),
    /** [picker] Each timer's last colour made on the picker's ring, worn or not. */
    val customColours: Map<TimerId, Int> = emptyMap(),
    /**
     * [name] What the user has called each timer (PLAN §18.1 step 3c). A timer with no entry is not
     * named, and shows its kind's label wherever a name would go.
     */
    val names: Map<TimerId, String> = emptyMap(),
    /** Each countdown's length, which is also the last one set. A countdown with no entry has none yet. */
    val durations: Map<TimerId, Long> = emptyMap(),
    /** Countdowns that alert once at zero instead of ringing until stopped. Empty is "every one rings". */
    val singleAlertIds: Set<TimerId> = emptySet(),
    /** Each countdown's add-time step. */
    val addSteps: Map<TimerId, Long> = emptyMap(),
    /** Each countdown's last step made on the picker. */
    val customAddSteps: Map<TimerId, Long> = emptyMap(),
    /** Time added to each countdown's current run; see `TimerEntity.extraMs`. */
    val extras: Map<TimerId, Long> = emptyMap(),
    /** What each countdown rings with. A countdown with no entry rings with the default alarm sound. */
    val countdownSounds: Map<TimerId, TimerSound> = emptyMap(),
    /** Each pair's target: the least share of a run, in percent, its first member should hold. */
    val pairTargets: Map<TimerId, Int> = emptyMap(),
    /** Every alarm, off ones included, in the registry's order. */
    val alarms: List<Alarm> = emptyList(),
    /** Every alarm group with a member (PLAN §22), by id. */
    val alarmGroups: Map<String, AlarmGroup> = emptyMap(),
    // [s8c] No screenResetMode: the tracker is always in reset mode (PLAN §16b.1), decided by its
    // kind on the page and in the shade. Its row's `resetMode` column is left as it is and not read.
)

/**
 * Whether a photo background takes its light or dark from the photo. [RingOnly]: a preview, looked at
 * in the evening, keeps the phone's, while the morning's ring is as light as its photo.
 */
enum class PhotoColours {
    Always, RingOnly, Never;

    fun onRing() = this != Never
    fun inPreview() = this == Always
}

/** A sound of a timer's own: its URI, and its title and artist as read when it was picked. */
data class TimerSound(val ringtone: String, val title: String?, val artist: String?)

/** [name] The longest name a timer keeps: enough for "Reading, chapter 3", short enough to fit a title. */
const val TimerNameMaxLength = 24

/** What a countdown is set to do this run. The fields it is made from are read nowhere else. */
fun Settings.countdown(timer: TimerId) = CountdownPlan(
    lengthMs = durations[timer] ?: DefaultCountdownMs,
    addedMs = extras[timer] ?: 0L,
    addStepMs = addSteps[timer] ?: DefaultAddStepMs,
    ringsUntilStopped = timer !in singleAlertIds,
    ringForMs = ringForMs,
)

const val DefaultRingForMs = 5 * 60_000L

/** Whether this stopwatch shows symbols rather than its time. */
fun Settings.usesSymbolClock(id: StopwatchId): Boolean = id in symbolClockIds

/** Whether this stopwatch keeps the screen awake while it runs. [awake] */
fun Settings.keepsAwake(id: StopwatchId): Boolean = id in keepAwakeIds

/**
 * [flip2] Whether this stopwatch's ongoing notification may be in the shade: the app-wide switch and
 * its own toggle both on. The switch is the kill switch (§18.1) — it can only take a timer away.
 */
fun Settings.notifies(id: StopwatchId): Boolean = notificationEnabled && id !in silencedIds

/** [flip2] The same for a pair, whose toggle is on its one row. */
fun Settings.pairNotifies(pair: TimerId): Boolean = notificationEnabled && pair !in silencedPairs

/** Whether this pair shows the current stretch rather than the running total (PLAN §12.2). */
fun Settings.inResetMode(pair: TimerId): Boolean = pair in resetModePairs

/** Whether this pair keeps the screen awake while it runs. */
fun Settings.pairKeepsAwake(pair: TimerId): Boolean = pair in awakePairs

/**
 * The alarms that may ring: those with a page. A page switched off stops what is on it, as it pauses
 * a timer; derived rather than switched off, so turning the page back on brings them back as they were.
 */
val Settings.ringingAlarms: List<Alarm>
    get() = liveTimers(alarms.map { it.id to TimerKind.ALARM }).let { live -> alarms.filter { it.id in live } }

/** This stopwatch's goals, ascending. Empty rather than null, so callers need no branch. */
fun Settings.goalsFor(id: StopwatchId): Goals = goals[id] ?: Goals.EMPTY

/**
 * [s13b] The registry's rows, as the per-timer half of [Settings].
 *
 * Each flag reaches the counters its timer owns, through `TimerKind.stopwatchIds` — the one place that
 * relation is defined. Two deliberate narrowings:
 *
 * - **Goals and keep-awake key only stopwatch timers' counters.** A pair's goals are not supported
 *   (§13.10), and a pair's keep-awake is [Settings.awakePairs]; spreading either over the pair's
 *   two counters would invent a per-member setting nobody set.
 * - **A row whose kind this build does not know is skipped**, not fatal — a newer version may have
 *   written it, and one timer losing its settings beats the app refusing to load any.
 */
internal fun Settings.withTimers(
    timers: List<TimerEntity>,
    goalRows: List<GoalEntity>,
    alarmRows: List<AlarmEntity> = emptyList(),
    groupRows: List<AlarmGroupEntity> = emptyList(),
): Settings {
    val kinds = timers.associate { row ->
        row.id to TimerKind.entries.firstOrNull { it.name == row.kind }
    }
    val timersOff = timers.filter { !it.enabled }.map { TimerId(it.id) }.toSet()
    val live = copy(timersOff = timersOff)
        .liveTimers(timers.mapNotNull { row -> kinds[row.id]?.let { TimerId(row.id) to it } })
    fun TimerEntity.silenced() = !notification || TimerId(id) !in live
    fun counters(rows: List<TimerEntity>, kind: TimerKind? = null): Set<StopwatchId> =
        rows.flatMapTo(mutableSetOf()) { row ->
            val rowKind = kinds[row.id] ?: return@flatMapTo emptyList()
            if (kind != null && rowKind != kind) emptyList() else rowKind.stopwatchIds(TimerId(row.id))
        }
    val pairs = timers.filter { kinds[it.id] == TimerKind.PAIR }
    val alarmsRead = readAlarms(timers.filter { kinds[it.id] == TimerKind.ALARM }.map { it.id }, alarmRows, groupRows)

    return copy(
        symbolClockIds = counters(timers.filter { it.symbolClock }),
        keepAwakeIds = counters(timers.filter { it.keepAwake }, TimerKind.STOPWATCH) +
            counters(timers.filter { it.keepAwake }, TimerKind.COUNTDOWN),
        // Pairs only: the tracker is always in reset mode by its kind (§16b.1), and has no keep-awake.
        resetModePairs = pairs.filter { it.resetMode }.map { TimerId(it.id) }.toSet(),
        awakePairs = pairs.filter { it.keepAwake }.map { TimerId(it.id) }.toSet(),
        collapsedPanels = timers.filter { it.panelCollapsed }.map { TimerId(it.id) }.toSet(),
        // [flip2] Stopwatch and countdown timers here; a pair's is [Settings.silencedPairs], and the
        // tracker has no toggle at all.
        // One that is not live is silenced too: it is paused, and a Resume in the shade would bring back
        // a timer whose page is not there.
        silencedIds = counters(timers.filter { it.silenced() }, TimerKind.STOPWATCH) +
            counters(timers.filter { it.silenced() }, TimerKind.COUNTDOWN),
        silencedPairs = pairs.filter { it.silenced() }.map { TimerId(it.id) }.toSet(),
        timersOff = timersOff,
        // [colour] Every kind, unknown ones included — a colour needs nothing from the kind.
        colours = timers.mapNotNull { row -> row.colour?.let { TimerId(row.id) to it } }.toMap(),
        customColours = timers.mapNotNull { row -> row.customColour?.let { TimerId(row.id) to it } }.toMap(),
        names = timers.mapNotNull { row -> row.name?.let { TimerId(row.id) to it } }.toMap() - // [name]
            alarmsRead.memberNames.keys +
            alarmsRead.memberNames.mapNotNull { (id, name) -> name?.let { id to it } },
        durations = timers.mapNotNull { row -> row.durationMs?.let { TimerId(row.id) to it } }.toMap(),
        singleAlertIds = timers
            .filter { kinds[it.id] == TimerKind.COUNTDOWN && !it.ringUntilStopped }
            .map { TimerId(it.id) }
            .toSet(),
        addSteps = timers.filter { kinds[it.id] == TimerKind.COUNTDOWN }.associate { TimerId(it.id) to it.addStepMs },
        customAddSteps = timers.mapNotNull { row -> row.customAddStepMs?.let { TimerId(row.id) to it } }.toMap(),
        extras = timers.filter { it.extraMs > 0 }.associate { TimerId(it.id) to it.extraMs },
        countdownSounds = timers.mapNotNull { row ->
            row.ringtone?.let { TimerId(row.id) to TimerSound(it, row.ringtoneTitle, row.ringtoneArtist) }
        }.toMap(),
        pairTargets = timers.filter { kinds[it.id] == TimerKind.PAIR }
            .mapNotNull { row -> row.targetPercent?.let { TimerId(row.id) to it } }
            .toMap(),
        goals = goalRows
            .groupBy({ it.timerId }, { it.targetMs })
            .filterKeys { kinds[it] == TimerKind.STOPWATCH }
            .mapKeys { (timerId, _) -> TimerKind.STOPWATCH.stopwatchIds(TimerId(timerId)).single() }
            .mapValues { (_, targets) -> Goals.of(targets) }
            .filterValues { !it.isEmpty },
        alarms = alarmsRead.alarms,
        alarmGroups = alarmsRead.groups,
    )
}

// [s13b] ---- Legacy: per-timer settings as DataStore held them, before stage 13 step 2b ----
//
// Read once, by [legacyCopy], to move them into the registry; nothing writes this format any more.
// Kept until no install can still be carrying it — which for a single-user app is "soon", but an
// F-Droid release would make it "for a while".

/**
 * [s13b] What the old DataStore keys say, as registry writes.
 *
 * Pure, so the copy's logic is testable without Room. The old keys held *counter* ids; for a stopwatch
 * timer the counter's id is the timer's, so each maps straight across. Anything naming a timer that
 * does not exist — a pair member's id, which only the debug receiver could ever have written — is
 * dropped rather than stored against nothing.
 */
internal data class LegacyCopy(
    val symbolClock: Set<String>,
    val keepAwake: Set<String>,
    val resetMode: Set<String>,
    val goals: List<GoalEntity>,
)

internal fun legacyCopy(preferences: Preferences, timerIds: Set<String>): LegacyCopy {
    val pair = TimerId.PAIR.value
    return LegacyCopy(
        symbolClock = (preferences[LegacyKeys.SymbolClockIds] ?: emptySet()).intersect(timerIds),
        keepAwake = ((preferences[LegacyKeys.KeepAwakeIds] ?: emptySet()) +
            listOfNotNull(pair.takeIf { preferences[LegacyKeys.PairKeepAwake] == true }))
            .intersect(timerIds),
        resetMode = setOfNotNull(pair.takeIf { preferences[LegacyKeys.PairResetMode] == true })
            .intersect(timerIds),
        goals = decodeGoals(preferences[LegacyKeys.GoalTargets] ?: emptySet())
            .filterKeys { it.value in timerIds }
            .flatMap { (id, goals) -> goals.targetsMs.map { GoalEntity(id.value, it) } },
    )
}

/** [s13b] The keys step 2b retires. Deleted from DataStore once the copy has committed. */
internal object LegacyKeys {
    val SymbolClockIds = stringSetPreferencesKey("symbol_clock_ids")
    val PairResetMode = booleanPreferencesKey("pair_reset_mode")
    val GoalTargets = stringSetPreferencesKey("goal_targets")
    val KeepAwakeIds = stringSetPreferencesKey("keep_awake_ids")
    val PairKeepAwake = booleanPreferencesKey("pair_keep_awake")
    val all: List<Preferences.Key<*>> =
        listOf(SymbolClockIds, PairResetMode, GoalTargets, KeepAwakeIds, PairKeepAwake)
}

/**
 * Separator between a stopwatch id and one of its targets, on disk. [s13b] Legacy format.
 *
 * Preferences has no map type, so the goals are stored as a flat set of `id/targetMs` strings — one
 * entry per goal, not per stopwatch, which is what makes the read-modify-write in `editGoals` a set
 * operation rather than a parse-edit-reserialise. Decoding splits at the *last* separator, so an id
 * containing one (stage 6 may well derive ids from category names) still round-trips.
 */
private const val GoalSeparator = '/'

internal fun encodeGoals(goals: Map<StopwatchId, Goals>): Set<String> =
    goals.flatMapTo(mutableSetOf()) { (id, targets) ->
        targets.targetsMs.map { "${id.value}$GoalSeparator$it" }
    }

/**
 * Entries that do not parse are dropped, one by one.
 *
 * The same reasoning as [Goals.of]'s: this is a file on a user's phone that a future version of the
 * app may have written differently, and losing one goal is a far better failure than refusing to
 * load the settings. Everything else on [Settings] already degrades to a default this way.
 */
internal fun decodeGoals(encoded: Set<String>): Map<StopwatchId, Goals> =
    encoded
        .mapNotNull { entry ->
            val split = entry.lastIndexOf(GoalSeparator)
            if (split <= 0) return@mapNotNull null
            val target = entry.substring(split + 1).toLongOrNull() ?: return@mapNotNull null
            StopwatchId(entry.substring(0, split)) to target
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, targets) -> Goals.of(targets) }
        .filterValues { !it.isEmpty }

/**
 * Reads and writes [Settings].
 *
 * Takes the [DataStore] rather than a [Context] for the same reason the engine takes a `TimeSource`
 * (PLAN §1.5): it makes the thing testable without a device.
 *
 * [s13b] Two stores behind one face: app-wide settings in DataStore, per-timer ones in the registry.
 * The alarms are read here with the rest and written through [AlarmStore].
 * Callers never learn which is which — that is the point of keeping [Settings] whole.
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val database: StopwatchDatabase, // [s13b]
    private val alarms: AlarmStore,
    private val files: TimerFiles,
) {
    private val timerDao = database.timerDao() // [s13b]
    private val goalDao = database.goalDao() // [s13b]
    private val alarmDao = database.alarmDao()
    private val groupDao = database.alarmGroupDao()

    private val appWide: Flow<Settings> = dataStore.data
        // A corrupt or unreadable preferences file is recoverable — it holds nothing that cannot be
        // defaulted — so it degrades to defaults rather than taking down whatever is collecting.
        // Only IOException: anything else is a bug here, not a disk problem, and should be loud.
        .catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }
        .map { preferences ->
            Settings(
                pureBackground = preferences[PureBackground] ?: Settings().pureBackground,
                notificationEnabled = preferences[NotificationEnabled]
                    ?: Settings().notificationEnabled,
                notificationPermissionRequested = preferences[NotificationPermissionRequested]
                    ?: Settings().notificationPermissionRequested,
                screenTracking = preferences[ScreenTracking] ?: Settings().screenTracking, // [s8]
                screenLitCounts = preferences[ScreenLitCounts] ?: Settings().screenLitCounts, // [s8b]
                screenPopUp = preferences[ScreenPopUp] ?: Settings().screenPopUp, // [s8j]
                screenUsageSpan = when (val stored = preferences[ScreenUsageSpan]) {
                    null -> Settings().screenUsageSpan
                    // A name this build does not know reads as none, like the word stored for none.
                    else -> UsageSpan.entries.firstOrNull { it.name == stored }
                },
                screenCustomDays = preferences[ScreenCustomFirst]?.let { first ->
                    preferences[ScreenCustomLast]?.let { last -> UsageDays(first, last) }
                },
                screenWeekFlipped = preferences[ScreenWeekFlipped] ?: Settings().screenWeekFlipped,
                screenOffGoalMs = preferences[ScreenOffGoal],
                screenCelebrated = celebratedOf(preferences[ScreenCelebrated].orEmpty()),
                lastGoalTarget = preferences[LastGoalTarget], // [lastgoal]
                pageOrder = preferences[PageOrder]?.split(',')?.filter { it.isNotEmpty() } ?: emptyList(),
                pagesOff = preferences[PagesOff] ?: emptySet(),
                manyTimers = preferences[ManyTimers] ?: Settings().manyTimers,
                manyTimersDock = preferences[ManyTimersDock] ?: Settings().manyTimersDock,
                severalAlarms = preferences[SeveralAlarms] ?: Settings().severalAlarms,
                sortAlarms = preferences[SortAlarms] ?: Settings().sortAlarms,
                soundSource = preferences[SoundSource],
                eggSeenMs = preferences[EggSeenMs] ?: Settings().eggSeenMs,
                ringForMs = preferences[RingForMs] ?: Settings().ringForMs,
                alarmRingForMs = preferences[AlarmRingForMs] ?: Settings().alarmRingForMs,
                snoozeMs = preferences[SnoozeMs] ?: Settings().snoozeMs,
                risingVolume = preferences[RisingVolume] ?: Settings().risingVolume,
                previewMuted = preferences[PreviewMuted] ?: Settings().previewMuted,
                annoyingAlarms = preferences[AnnoyingAlarms] ?: Settings().annoyingAlarms,
                photoColours = PhotoColours.entries.firstOrNull { it.name == preferences[PhotoColoursKey] }
                    ?: Settings().photoColours,
                finishTrack = preferences[FinishTrack] ?: Settings().finishTrack,
            )
        }

    /**
     * [s13b] **Emits nothing until the legacy copy has run.** Before it, every per-timer flag reads as
     * its default — and the default for a hidden clock is *shown*, so emitting early would put one
     * frame of the real time on a clock the user asked to hide. Every surface already treats "no
     * settings yet" as the cautious case; this keeps it that way for one startup longer.
     */
    val settings: Flow<Settings> = flow {
        ensureLegacyCopied()
        emitAll(
            combine(appWide, timerDao.all(), goalDao.all(), alarmDao.all(), groupDao.all()) { settings, timers, goals, alarms, groups ->
                settings.withTimers(timers, goals, alarms, groups)
            },
        )
    }

    // [s13b] Every collector would run the copy. It is idempotent, so the guard is about doing the work
    // once, not correctness. [review]
    private val legacyLock = Mutex()
    private var legacyDone = false

    private suspend fun ensureLegacyCopied() = legacyLock.withLock {
        if (!legacyDone) {
            copyLegacy()
            legacyDone = true
        }
    }

    /**
     * [s13b] Moves the per-timer settings out of DataStore, once: **Room first, the old keys after.**
     *
     * In that order so a crash anywhere loses nothing — die before the Room write commits and the keys
     * are untouched for next time; die after it and before the delete, and the next start copies the
     * same values over themselves (every write here is idempotent). A failure is logged and swallowed:
     * the keys stay, the settings read as defaults for this run, and the next start tries again.
     */
    private suspend fun copyLegacy() {
        try {
            val preferences = dataStore.data.first()
            if (LegacyKeys.all.none { it in preferences }) return

            val copy = legacyCopy(preferences, timerDao.ids().toSet())
            database.withTransaction {
                copy.symbolClock.forEach { timerDao.setSymbolClock(it, true) }
                copy.keepAwake.forEach { timerDao.setKeepAwake(it, true) }
                copy.resetMode.forEach { timerDao.setResetMode(it, true) }
                copy.goals.forEach { goalDao.insert(it) }
            }
            dataStore.edit { stored -> LegacyKeys.all.forEach { stored.remove(it) } }
            Log.i(TAG, "moved per-timer settings into the registry: $copy")
        } catch (cause: Exception) {
            if (cause is CancellationException) throw cause
            Log.w(TAG, "per-timer settings copy failed; keeping DataStore's for next time", cause)
        }
    }

    suspend fun setPureBackground(enabled: Boolean) {
        dataStore.edit { it[PureBackground] = enabled }
    }

    suspend fun setNotificationEnabled(enabled: Boolean) {
        dataStore.edit { it[NotificationEnabled] = enabled }
    }

    suspend fun setNotificationPermissionRequested() {
        dataStore.edit { it[NotificationPermissionRequested] = true }
    }

    /**
     * [s8] Offers the screen tracker, or stops offering it (PLAN §16).
     *
     * **The row is made before the switch says it exists**, so nothing reading [Settings] can see the
     * capability on and the tracker missing. It is never deleted: switched off, the tracker is hidden
     * and its row waits, so switching back on finds its settings as they were. Only the settings side
     * lives here — starting or stopping the tracker itself is the engine's, and `AppContainer` does both.
     */
    suspend fun setScreenTracking(enabled: Boolean, nowWallMs: Long) {
        if (enabled) {
            timerDao.insertIfAbsent(
                TimerEntity(
                    id = TimerId.SCREEN.value,
                    kind = TimerKind.SCREEN.name,
                    name = null,
                    position = timerDao.nextPosition(),
                    createdAtWallMs = nowWallMs,
                    resetMode = true,
                ),
            )
        }
        dataStore.edit { it[ScreenTracking] = enabled }
    }

    /**
     * A new timer of [kind] at the end of the registry, so at the end of its kind's group. Unnamed: it
     * shows the kind's label until the user names it.
     */
    suspend fun addTimer(kind: TimerKind, nowWallMs: Long): TimerId {
        val id = TimerId.random()
        timerDao.insertIfAbsent(
            TimerEntity(
                id = id.value,
                kind = kind.name,
                name = null,
                position = timerDao.nextPosition(),
                createdAtWallMs = nowWallMs,
            ),
        )
        return id
    }

    suspend fun setSoundSource(component: String?) {
        dataStore.edit { if (component == null) it.remove(SoundSource) else it[SoundSource] = component }
    }

    /** The row stays, marked, so history can still name it. An alarm's is [AlarmStore.delete], its group being told. */
    suspend fun deleteTimer(id: TimerId, nowWallMs: Long) {
        val sound = timerDao.get(id.value)?.ringtone
        timerDao.markDeleted(id.value, nowWallMs)
        files.releaseUnplayed(sound, timerDao)
    }

    /** One timer on or off; on also takes its kind's page out of [Settings.pagesOff], or it stayed hidden. */
    suspend fun setTimerEnabled(id: TimerId, kind: TimerKind, enabled: Boolean) {
        timerDao.setEnabled(id.value, enabled)
        if (enabled) setPageOn(kind.name, true)
    }

    /**
     * A kind's timers in a new order, in the places they held between them: the other kinds' timers
     * keep theirs, so the overview's groups and the registry's order agree. One transaction, so the
     * order is never seen half rewritten.
     */
    suspend fun reorderTimers(ids: List<TimerId>) {
        database.withTransaction {
            val places = timerDao.positionsOf(ids.map { it.value })
            if (places.size != ids.size) return@withTransaction
            ids.zip(places).forEach { (id, place) -> timerDao.setPosition(id.value, place) }
        }
    }

    suspend fun setPageOrder(kinds: List<String>) {
        dataStore.edit { it[PageOrder] = kinds.joinToString(",") }
    }

    suspend fun setPageOn(kind: String, on: Boolean) {
        dataStore.edit { prefs ->
            val off = prefs[PagesOff] ?: emptySet()
            prefs[PagesOff] = if (on) off - kind else off + kind
        }
    }

    suspend fun setManyTimers(enabled: Boolean) {
        dataStore.edit { it[ManyTimers] = enabled }
    }

    suspend fun setManyTimersDock(enabled: Boolean) {
        dataStore.edit { it[ManyTimersDock] = enabled }
    }

    suspend fun setSeveralAlarms(enabled: Boolean) {
        dataStore.edit { it[SeveralAlarms] = enabled }
    }

    suspend fun setSortAlarms(enabled: Boolean) {
        dataStore.edit { it[SortAlarms] = enabled }
    }

    /** Read and added in one edit, so two visits' saves landing together both count. */
    suspend fun addEggSeen(ms: Long) {
        if (ms > 0) dataStore.edit { it[EggSeenMs] = (it[EggSeenMs] ?: 0L) + ms }
    }

    suspend fun setRingFor(ms: Long) {
        dataStore.edit { it[RingForMs] = ms.coerceAtLeast(0L) }
    }

    suspend fun setAlarmRingFor(ms: Long) {
        dataStore.edit { it[AlarmRingForMs] = ms.coerceAtLeast(0L) }
    }

    /** A snooze of nothing would ring again at once; refused. */
    suspend fun setSnooze(ms: Long) {
        if (ms > 0) dataStore.edit { it[SnoozeMs] = ms }
    }

    suspend fun setRisingVolume(enabled: Boolean) {
        dataStore.edit { it[RisingVolume] = enabled }
    }

    suspend fun setPreviewMuted(muted: Boolean) {
        dataStore.edit { it[PreviewMuted] = muted }
    }

    suspend fun setAnnoyingAlarms(enabled: Boolean) {
        dataStore.edit { it[AnnoyingAlarms] = enabled }
    }

    suspend fun setPhotoColours(colours: PhotoColours) {
        dataStore.edit { it[PhotoColoursKey] = colours.name }
    }

    suspend fun setFinishTrack(enabled: Boolean) {
        dataStore.edit { it[FinishTrack] = enabled }
    }

    suspend fun setScreenLitCounts(enabled: Boolean) { // [s8b]
        dataStore.edit { it[ScreenLitCounts] = enabled }
    }

    suspend fun setScreenPopUp(enabled: Boolean) { // [s8j]
        dataStore.edit { it[ScreenPopUp] = enabled }
    }

    suspend fun setScreenUsageSpan(span: UsageSpan?) {
        dataStore.edit { it[ScreenUsageSpan] = span?.name ?: NoUsageSpan }
    }

    /** Picking days is choosing them: one write, so no state has the days without the range. */
    suspend fun setScreenCustomDays(days: UsageDays) {
        dataStore.edit {
            it[ScreenCustomFirst] = days.firstEpochDay
            it[ScreenCustomLast] = days.lastEpochDay
            it[ScreenUsageSpan] = UsageSpan.CUSTOM.name
        }
    }

    suspend fun setScreenWeekFlipped(enabled: Boolean) {
        dataStore.edit { it[ScreenWeekFlipped] = enabled }
    }

    suspend fun setScreenOffGoal(dailyMs: Long?) {
        dataStore.edit {
            if (dailyMs == null) {
                it.remove(ScreenOffGoal)
                // A goal set again after none is a new one to reach.
                it.remove(ScreenCelebrated)
            } else {
                it[ScreenOffGoal] = dailyMs
            }
        }
    }

    /** Ranges already over are dropped as one is added: only a current range is ever celebrated. */
    suspend fun markScreenCelebrated(range: UsageRange, goalMs: Long, nowWallMs: Long) {
        dataStore.edit { preferences ->
            val kept = celebratedOf(preferences[ScreenCelebrated].orEmpty()).filterKeys { it.toWallMs > nowWallMs }
            val marked = kept + (range to maxOf(goalMs, kept[range] ?: 0L))
            preferences[ScreenCelebrated] = marked.mapTo(mutableSetOf()) { (r, goal) -> "${r.fromWallMs}:${r.toWallMs}:$goal" }
        }
    }

    private fun celebratedOf(entries: Set<String>): Map<UsageRange, Long> = entries.mapNotNull { entry ->
        val parts = entry.split(':').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 3 } ?: return@mapNotNull null
        UsageRange(parts[0], parts[1]) to parts[2]
    }.toMap()

    suspend fun setLastGoalTarget(targetMs: Long) { // [lastgoal]
        dataStore.edit { it[LastGoalTarget] = targetMs }
    }

    // [s13b] ---- Per-timer: one column of one row each, so no read-modify-write is needed ----
    //
    // DataStore held these as sets shared by every stopwatch, which made each toggle a
    // read-modify-write so two timers could not lose each other's change. A row per timer has no
    // such sharing. Keyed by timer now, not counter: a setting belongs to the thing the user sees.

    suspend fun setSymbolClock(id: TimerId, enabled: Boolean) = timerDao.setSymbolClock(id.value, enabled)

    suspend fun setKeepAwake(id: TimerId, enabled: Boolean) = timerDao.setKeepAwake(id.value, enabled)

    suspend fun setPanelCollapsed(id: TimerId, collapsed: Boolean) = timerDao.setPanelCollapsed(id.value, collapsed)

    /** Only a pair reads it (§12.2); set on anything else, it is stored and ignored. */
    suspend fun setResetMode(id: TimerId, enabled: Boolean) = timerDao.setResetMode(id.value, enabled)

    /** [flip2] This timer's own notification toggle (§18.1). The tracker's is stored and ignored. */
    suspend fun setNotification(id: TimerId, enabled: Boolean) = timerDao.setNotification(id.value, enabled)

    /** [colour] This timer's seed colour (ARGB), or null for the app's default scheme (§18.1). */
    suspend fun setColour(id: TimerId, colour: Int?) = timerDao.setColour(id.value, colour)

    /**
     * [name] Names a timer (§18.1 step 3c). Trimmed, and capped at [TimerNameMaxLength] so it fits
     * wherever a name is shown; blank is "not named", stored as null so the kind's label shows instead
     * and can follow the language rather than being frozen into data (see `TimerEntity.name`). A grouped
     * alarm's is its group's.
     */
    suspend fun setName(id: TimerId, name: String?) {
        val stored = name?.trim()?.take(TimerNameMaxLength)?.takeIf { it.isNotEmpty() }
        database.withTransaction {
            if (!alarms.setGroupName(id, stored)) timerDao.setName(id.value, stored)
        }
    }

    /** [picker] Wears a colour made on the ring and remembers it as the timer's custom colour. */
    suspend fun setCustomColour(id: TimerId, colour: Int) = timerDao.setCustomColour(id.value, colour)

    /** A countdown's length. Non-positive is refused, as a goal's is: it would be over before it began. */
    suspend fun setDuration(id: TimerId, durationMs: Long) {
        if (durationMs > 0) timerDao.setDuration(id.value, durationMs)
    }

    suspend fun setRingUntilStopped(id: TimerId, enabled: Boolean) = timerDao.setRingUntilStopped(id.value, enabled)

    suspend fun setAddStep(id: TimerId, stepMs: Long) = timerDao.setAddStep(id.value, stepMs)

    suspend fun setCustomAddStep(id: TimerId, stepMs: Long) {
        if (stepMs > 0) timerDao.setCustomAddStep(id.value, stepMs)
    }

    suspend fun setExtra(id: TimerId, extraMs: Long) = timerDao.setExtra(id.value, extraMs.coerceAtLeast(0L))

    /** As [AlarmStore.setSound]. */
    suspend fun setCountdownRingtone(id: TimerId, ringtone: String?, title: String?, artist: String?) {
        val before = database.withTransaction {
            timerDao.get(id.value)?.ringtone.also { timerDao.setRingtone(id.value, ringtone, title, artist) }
        }
        files.releaseUnplayed(before, timerDao)
    }

    /** Null clears it. Kept inside 1–99: at 0 or 100 every run is on pace or none is. */
    suspend fun setPairTarget(id: TimerId, percent: Int?) =
        timerDao.setTargetPercent(id.value, percent?.coerceIn(1, 99))

    /** A non-positive target is no goal, the rule `Goals.of` enforces on the way out; refused here too. */
    suspend fun addGoal(id: TimerId, targetMs: Long) {
        if (targetMs > 0) goalDao.insert(GoalEntity(id.value, targetMs))
    }

    suspend fun removeGoal(id: TimerId, targetMs: Long) = goalDao.delete(id.value, targetMs)

    /**
     * Moves a goal, **in one transaction rather than as a remove and an add** (PLAN §13e.2).
     *
     * The two-call version is not merely less tidy, it is visibly wrong: the goals are a `StateFlow`,
     * so each write publishes, and between the two publications the goal does not exist. The ring
     * loses its next target for a frame and `GoalScheduler` arms twice — once against a set that is
     * missing the goal being edited. [s13b] One Room transaction is one invalidation, so the flow
     * emits once — the same reasoning `StopwatchEngine.batch` exists for a layer down.
     *
     * A target edited onto one that already exists merges with it, because the row is its own key and
     * the insert ignores a duplicate. That is the only sensible reading of "make this goal the same as
     * that one", and it needs no handling here.
     */
    suspend fun replaceGoal(id: TimerId, fromMs: Long, toMs: Long) {
        database.withTransaction {
            goalDao.delete(id.value, fromMs)
            if (toMs > 0) goalDao.insert(GoalEntity(id.value, toMs))
        }
    }

    private companion object {
        // [s13b] Not plain "Settings": the platform logs under that tag constantly, so a grep for it
        // finds everything but this.
        const val TAG = "TimerSettings"
        val PureBackground = booleanPreferencesKey("pure_background")
        val NotificationEnabled = booleanPreferencesKey("notification_enabled")
        val NotificationPermissionRequested =
            booleanPreferencesKey("notification_permission_requested")
        val ScreenTracking = booleanPreferencesKey("screen_tracking") // [s8]
        val ScreenLitCounts = booleanPreferencesKey("screen_lit_counts") // [s8b]
        val ScreenPopUp = booleanPreferencesKey("screen_pop_up") // [s8j]
        val ScreenUsageSpan = stringPreferencesKey("screen_usage_span")
        const val NoUsageSpan = "NONE"
        val ScreenCustomFirst = longPreferencesKey("screen_custom_first")
        val ScreenCustomLast = longPreferencesKey("screen_custom_last")
        val ScreenWeekFlipped = booleanPreferencesKey("screen_week_flipped")
        val ScreenOffGoal = longPreferencesKey("screen_off_goal")
        val ScreenCelebrated = stringSetPreferencesKey("screen_celebrated") // "from:to:goal" per range
        val LastGoalTarget = longPreferencesKey("last_goal_target") // [lastgoal]
        // A string rather than a set: a set has no order, and the order is the point.
        val PageOrder = stringPreferencesKey("page_order")
        val PagesOff = stringSetPreferencesKey("pages_off")
        val ManyTimers = booleanPreferencesKey("many_timers")
        val ManyTimersDock = booleanPreferencesKey("many_timers_dock")
        val SeveralAlarms = booleanPreferencesKey("several_alarms")
        val SortAlarms = booleanPreferencesKey("sort_alarms")
        val SoundSource = stringPreferencesKey("sound_source")
        val EggSeenMs = longPreferencesKey("egg_seen_ms")
        val RingForMs = longPreferencesKey("ring_for_ms")
        val AlarmRingForMs = longPreferencesKey("alarm_ring_for_ms")
        val SnoozeMs = longPreferencesKey("snooze_ms")
        val RisingVolume = booleanPreferencesKey("rising_volume")
        val PreviewMuted = booleanPreferencesKey("preview_muted")
        val AnnoyingAlarms = booleanPreferencesKey("annoying_alarms")
        val PhotoColoursKey = stringPreferencesKey("photo_colours")
        val FinishTrack = booleanPreferencesKey("finish_track")
    }
}
