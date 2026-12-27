package non.finite.time.vortex

import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.UserManager
import android.util.Log
import androidx.core.content.ContextCompat
import non.finite.time.vortex.alarm.AlarmClockScheduler
import non.finite.time.vortex.alarm.AlarmRinging
import non.finite.time.vortex.alarm.GoalScheduler
import non.finite.time.vortex.alarm.LockedAlarmClock
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.ScreenUse
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.engine.Timers
import non.finite.time.vortex.core.engine.rebuildScreenPeriods
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.time.SystemTimeSource
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.AlarmSnapshot
import non.finite.time.vortex.data.AlarmSounds
import non.finite.time.vortex.data.AlarmStore
import non.finite.time.vortex.data.StoredTimerFiles
import non.finite.time.vortex.data.TimerFiles
import non.finite.time.vortex.data.RebuiltSegment
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.SettingsRepository
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.countdown
import non.finite.time.vortex.data.goalsFor
import non.finite.time.vortex.data.liveTimers
import non.finite.time.vortex.data.db.StopwatchDatabase
import non.finite.time.vortex.data.settingsDataStore
import non.finite.time.vortex.notification.CountdownAlarm
import non.finite.time.vortex.notification.OngoingNotification
import non.finite.time.vortex.notification.CountdownNotificationController
import non.finite.time.vortex.notification.NotificationChannels
import non.finite.time.vortex.notification.NotificationController
import non.finite.time.vortex.notification.PairNotificationController
import non.finite.time.vortex.notification.ScreenNotificationController
import non.finite.time.vortex.notification.refresh
import non.finite.time.vortex.screen.ScreenDriver
import non.finite.time.vortex.screen.ScreenHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hand-rolled dependency container. A DI framework would be more machinery than this app has earned;
 * revisit if the graph outgrows one file.
 *
 * The engine lives here, at application scope, rather than in a ViewModel. It has to outlive any
 * screen — stage 3 keeps it running behind a notification and stage 8 needs it alive with no UI at
 * all — and putting it here now avoids moving it later.
 */
class AppContainer(application: Application) {
    val timeSource: TimeSource = SystemTimeSource

    private val database = StopwatchDatabase.create(
        context = application,
        allowDestructiveMigration = BuildConfig.DEBUG,
    )

    val engine = StopwatchEngine(timeSource)

    /** Every timer, built from the registry (stage 13 step 3); the built-ins from the start. */
    val timers = Timers(engine, timeSource)

    /**
     * [s8] The screen tracker (PLAN §16): the pair's machinery over its own two counters, first "in
     * use" and second "phone down". Exists whether or not tracking is offered — an idle pair of
     * counters costs nothing, and the engine restores them like any other. At most one, at its fixed id.
     */
    val screen: DualStopwatch get() = timers.dual(TimerId.SCREEN)

    private val timerFiles: TimerFiles = StoredTimerFiles(application)

    val alarms = AlarmStore(database, timerFiles, timeSource)

    // [s13b] The database too: per-timer settings live in its registry now.
    val settings = SettingsRepository(application.settingsDataStore, database, alarms, timerFiles)

    /**
     * A page switched on or off in Settings. Off **pauses** what it was running, never resets
     * (PLAN §9c.5): nothing is lost, and switching it back on lets it resume. The tracker's switch is
     * [setScreenTracking], where stopping is a reset by the tracker's own rules (§16).
     */
    fun setPageOn(kind: TimerKind, on: Boolean) {
        if (kind == TimerKind.SCREEN) return setScreenTracking(on)
        val ofKind = timers.all.value.filter { it.kind == kind }
        // Every timer of the kind: a page is per kind (PLAN §18.4).
        if (!on) repository.whenRestored { ofKind.forEach(::pause) }
        scope.launch {
            // The page's switch is the page's alone: its timers keep their own, so switching it off and
            // on again brings back the ones that were on. (It used to switch every timer of the kind,
            // which turned back on the ones switched off one by one.) An alarm's own is whether it rings.
            settings.setPageOn(kind.name, on)
            // A kind with timers of its own is on while any of them is: with all of them off, the page
            // would stay off, so switching it on switches them all on.
            val off = settingsState.value?.timersOff.orEmpty()
            if (on && kind != TimerKind.CLOCK && kind != TimerKind.ALARM && ofKind.all { it.id in off }) {
                ofKind.forEach { settings.setTimerEnabled(it.id, kind, true) }
            }
        }
    }

    /**
     * One timer on or off, from its overview row. Off pauses it rather than resetting, as a page
     * switched off does. The clock and the tracker are one per phone, so theirs is their page's switch.
     */
    fun setTimerEnabled(id: TimerId, on: Boolean) {
        val timer = timers[id] ?: return
        if (timer.kind == TimerKind.CLOCK || timer.kind == TimerKind.SCREEN) return setPageOn(timer.kind, on)
        // An alarm switched off keeps its row and its page: off is "will not ring", not "put away".
        if (timer.kind == TimerKind.ALARM) {
            scope.launch { alarms.setOn(id, on) }
            return
        }
        if (!on) repository.whenRestored { pause(timer) }
        scope.launch { settings.setTimerEnabled(id, timer.kind, on) }
    }

    private fun pause(timer: TimerRuntime) = when (timer) {
        is TimerRuntime.Stopwatch -> if (engine.stateOf(timer.counter).isRunning) engine.pause(timer.counter) else Unit
        is TimerRuntime.Countdown -> if (timer.countdown.state.isRunning) timer.countdown.pause() else Unit
        is TimerRuntime.Dual -> timer.pair.pause()
        is TimerRuntime.Clock, is TimerRuntime.Alarm -> Unit
    }

    /**
     * A change to the alarms, in the app's scope: leaving the screen that asked does not cut one short.
     * The container has a method of its own only for what is more than one store's business, as
     * [setTimerEnabled] and [deleteTimer] are.
     */
    fun changeAlarms(change: suspend AlarmStore.() -> Unit) {
        scope.launch { alarms.change() }
    }

    /**
     * Sounds picked by an older version, brought up to date at start: copies a locked phone cannot read
     * moved where it can, and names read for those picked before names were kept.
     */
    fun updateOldSounds() {
        scope.launch {
            AlarmSounds.moveToDeviceStorage(appContext, settings.settings.first().alarms, alarms)
            val moved = settings.settings.first()
            moved.alarms.filter { it.ringtone != null && it.ringtoneTitle == null }.forEach { alarm ->
                val named = AlarmSounds.describe(appContext, alarm.ringtone)
                alarms.setSound(alarm.id, alarm.ringtone, named.title, named.artist)
            }
            moved.countdownSounds.filterValues { it.title == null }.forEach { (id, sound) ->
                val named = AlarmSounds.describe(appContext, sound.ringtone)
                settings.setCountdownRingtone(id, sound.ringtone, named.title, named.artist)
            }
        }
    }

    fun setPageOrder(kinds: List<TimerKind>) {
        scope.launch { settings.setPageOrder(kinds.map { it.name }) }
    }

    /**
     * Many timers (PLAN §9c.5). Off is the app as it was before them: a page per kind, its first timer
     * that is on — so the others are paused, as a page switched off pauses its timers, and nothing is
     * left running with no page to show it.
     */
    fun setManyTimers(enabled: Boolean) {
        if (!enabled) repository.whenRestored {
            val now = settingsState.value ?: Settings()
            val all = timers.all.value
            val losing = now.copy(manyTimers = true).liveTimers(all) - now.copy(manyTimers = false).liveTimers(all)
            all.filter { it.id in losing }.forEach(::pause)
        }
        scope.launch { settings.setManyTimers(enabled) }
    }

    /** One kind's timers in a new order, from a drag in the overview. */
    fun reorderTimers(ids: List<TimerId>) {
        scope.launch { settings.reorderTimers(ids) }
    }

    /**
     * [s8] The settings switch for screen tracking: offering it also **starts** it, and withdrawing it
     * stops it — with a reset, because for the tracker stopping *is* a reset (§16). [s8b] Starts on
     * whichever side the screen is actually on, asked of the system.
     */
    fun setScreenTracking(enabled: Boolean) {
        scope.launch {
            settings.setScreenTracking(enabled, timeSource.wallClockMs())
            withContext(Dispatchers.Main) {
                if (enabled) startScreenTracking() else stopScreenTracking()
            }
        }
    }

    /** [s8b] The tracker's own on button, wherever it is pressed. Main thread. */
    fun startScreenTracking() = repository.whenRestored { screenDriver.startTracking() }

    /** [s8b] The tracker's off: a reset, from its page or its notification alike (§16). Main thread. */
    fun stopScreenTracking() = repository.whenRestored { screen.reset() }

    /**
     * [s8b] Was the tracker tracking when it was interrupted? Only meaningful once the restore has
     * run, which is what closes the interrupted stretch as unmeasured — so it waits. [s8f] Interrupted
     * means a reboot *or a process death*: the restore treats the tracker's members as event-driven,
     * so either one leaves it stopped with its last stretch unmeasured, and a stop by the user never
     * does. A tracker already running has not been interrupted, whatever the log's last row says.
     */
    suspend fun screenWasInterrupted(): Boolean {
        repository.restored.first { it }
        val enabled = settingsState.filterNotNull().first().screenTracking
        val running = engine.stateOf(screen.first).isRunning || engine.stateOf(screen.second).isRunning
        return enabled && !running &&
            repository.sessions.lastEndedInterrupted( // [s8i] a rebuilt gap is an interruption too
                screen.first.value,
                screen.second.value,
                ScreenUse.entries.map { it.rebuiltSource.name },
            ) == true
    }

    /**
     * [s8b] A fresh run after an interruption. Reset first: the restore leaves the side that was
     * resting with its time, and a new run must not inherit half of the old one. Main thread.
     */
    fun restartScreenTracking() {
        screen.resetInStep() // [s8g] not reset(): the interrupted side's run has already ended
        startScreenTracking()
    }

    /**
     * [s8f] On every process start — after a kill, and at boot, which starts the process too (the
     * boot receiver only wakes it). One path for both, so a boot receiver MIUI blocks costs nothing
     * worse than tracking resuming the next time the app is opened.
     *
     * **Once per process**: a second call hands back the first call's job rather than checking again,
     * because a second restart would end the fresh run the first one began. The boot receiver relies
     * on that to wait for this without repeating it.
     */
    @Synchronized
    fun resumeScreenTrackingIfInterrupted(): Job {
        resumeJob?.let { return it }
        return scope.launch {
            if (screenWasInterrupted()) {
                withContext(Dispatchers.Main) {
                    // Asked again on the main thread: the user may have started it in between.
                    if (!engine.stateOf(screen.first).isRunning && !engine.stateOf(screen.second).isRunning) {
                        restartScreenTracking()
                    }
                }
            }
        }.also { resumeJob = it }
    }

    private var resumeJob: Job? = null // [s8f]

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The stored settings, kept current for the whole life of the process.
     *
     * Exists because two callers need an answer *synchronously* and DataStore has no synchronous
     * read: the tile renders the moment the system binds it, and the service must post a
     * notification within five seconds of starting or be killed. Both used to keep their own cache,
     * which meant each surface had its own idea of when the settings were known — and two surfaces
     * disagreeing about a per-timer setting shows up as the shade and the Quick Settings panel
     * saying different things.
     *
     * Eager, so it is populated before any tile or service exists rather than on first subscription.
     * Null means genuinely not read yet, which after `Application.onCreate` is a cold-start window of
     * a frame or two; the surfaces decide for themselves what to do with it.
     */
    val settingsState: StateFlow<Settings?> =
        settings.settings.stateIn(scope, SharingStarted.Eagerly, null)

    /** Every alarm's waking, as one: only the soonest ring is armed. */
    val alarmClock = AlarmClockScheduler(application, settingsState, timeSource, (application as StopwatchApp).snapshot)

    // Declared after `settingsState` rather than beside the engine, because it reads goals from it
    // when a segment ends (PLAN §13.9 step 2) — the same one source every other surface reads.
    val repository = StopwatchRepository(
        engine = engine,
        stopwatchDao = database.stopwatchDao(),
        sessionDao = database.sessionDao(),
        lapDao = database.lapDao(),
        goalReachDao = database.goalReachDao(),
        timeSource = timeSource,
        // Immediate, so a press after the restore is applied inside the click rather than a frame
        // later — the tile redraws straight after its toggle and relies on that.
        engineContext = Dispatchers.Main.immediate,
        // Null only in the frame or two before the first DataStore read lands, which no segment can
        // end inside; a goal would then go unlogged rather than be logged wrongly.
        goalsFor = { id -> settingsState.value?.goalsFor(id) ?: Goals.EMPTY },
        eventDriven = setOf(screen.first, screen.second), // [s8f]
        // [s8h] The previous process's death, which is the most recent exit on record: this process
        // is alive. API 30+; below it the interrupted stretch stays wholly unknown.
        lastDeathWallMs = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                application.getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(application.packageName, 0, 1)
                    .firstOrNull()?.timestamp
            } else {
                null
            }
        },
        rebuildGap = { id, from, to -> rebuildScreenGap(id, from, to) }, // [s8i]
        onRestored = { report -> Log.i("StopwatchRestore", report) },
    )

    /** [s8i] Android's own record of the screen, behind the optional Usage access (PLAN §16b.3). */
    val screenHistory = ScreenHistory(application)

    /**
     * [s8i] The tracker's gap from [fromWallMs] to [toWallMs], rebuilt from [screenHistory], or null
     * to leave it unknown.
     *
     * **Only gaps that began within [MAX_REBUILT_GAP_MS]**. Android keeps its events for days, not
     * forever, and how many is the platform's and the OEM's business; a query reaching past the start
     * of the record returns the part that remains *without saying the rest is missing*, which would
     * credit the missing hours to whichever side held the baton — the exact fault this exists to fix.
     * A day was confirmed on the Redmi (2026-10-11); anything older stays unknown.
     */
    private suspend fun rebuildScreenGap(id: StopwatchId, fromWallMs: Long, toWallMs: Long): List<RebuiltSegment>? {
        val held = when (id) {
            screen.first -> ScreenUse.IN_USE
            screen.second -> ScreenUse.DOWN
            else -> return null
        }
        if (toWallMs - fromWallMs > MAX_REBUILT_GAP_MS) return null
        val events = screenHistory.events(fromWallMs, toWallMs) ?: return null
        val litCounts = settingsState.filterNotNull().first().screenLitCounts
        return rebuildScreenPeriods(held, fromWallMs, toWallMs, events, litCounts).map { period ->
            RebuiltSegment(
                stopwatchId = if (period.use == ScreenUse.IN_USE) screen.first else screen.second,
                source = period.use.rebuiltSource,
                fromWallMs = period.fromWallMs,
                toWallMs = period.toWallMs,
            )
        }
    }

    // The application context, not an activity's: everything built from it outlives every screen.
    private val appContext: Context = application

    val countdownAlarm = CountdownAlarm(appContext, scope, engine, repository, settings, settingsState, timeSource)

    private val _surfaces = MutableStateFlow<Map<TimerId, TimerSurfaces>>(emptyMap())

    /**
     * Each timer's notification and alarms (stage 13 step 3c), made as [timers] lists it. Here rather
     * than in a ViewModel: a goal reached or a countdown at zero with no screen alive is the case they
     * exist for.
     */
    val surfaces: StateFlow<Map<TimerId, TimerSurfaces>> = _surfaces.asStateFlow()

    /** The pieces of the timer this counter belongs to. */
    fun surfaceOf(counter: StopwatchId): TimerSurfaces? = timers.ownerOf(counter)?.let { _surfaces.value[it.id] }

    /** The scheduler whose alarm this was, so the right one moves on to its next target. */
    fun alarmsFor(counter: StopwatchId): GoalScheduler? = surfaceOf(counter)?.alarms

    /**
     * Makes the pieces of every timer [timers] lists and stops those of any it no longer does. The
     * built-ins' are made at once, from `Application.onCreate`, because the service, sticky-restarted
     * by the system, asks for them synchronously.
     */
    fun startSurfaces() {
        reconcileSurfaces(timers.all.value)
        scope.launch(Dispatchers.Main) { timers.all.collect { reconcileSurfaces(it) } }
    }

    @Synchronized
    private fun reconcileSurfaces(timersNow: List<TimerRuntime>) {
        val all = timersNow.associateBy { it.id }
        val current = _surfaces.value
        current.filterKeys { it !in all }.values.forEach { it.stop() }
        val made = all.filterKeys { it !in current }.mapValues { (_, runtime) -> makeSurfaces(runtime) }
        if (made.isNotEmpty() || current.keys.any { it !in all }) {
            _surfaces.value = current.filterKeys { it in all } + made
        }
    }

    private fun makeSurfaces(runtime: TimerRuntime): TimerSurfaces {
        val own = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        val notification: OngoingNotification?
        val alarms: GoalScheduler?
        when (runtime) {
            is TimerRuntime.Countdown -> {
                val counter = runtime.countdown.counter
                notification = CountdownNotificationController(appContext, engine, repository, settingsState, timeSource, runtime.id)
                // The same waking as goals (PLAN §13.2), at zero and at the instant its ringing gives up:
                // a target too, so it is reached even with the process long gone.
                alarms = GoalScheduler(
                    appContext, engine, repository, settingsState, timeSource,
                    id = counter,
                    targets = { it.countdown(runtime.id).instants },
                )
                countdownAlarm.watch(runtime.id, counter, own)
            }
            is TimerRuntime.Stopwatch -> {
                notification = NotificationController(appContext, engine, repository, settingsState, timeSource, runtime.counter)
                alarms = GoalScheduler(appContext, engine, repository, settingsState, timeSource, runtime.counter)
            }
            is TimerRuntime.Dual -> {
                alarms = null // a pair's goals are not supported (§13.10)
                notification = if (runtime.kind == TimerKind.SCREEN) {
                    ScreenNotificationController(appContext, engine, runtime.pair, repository, settingsState, timeSource)
                } else {
                    PairNotificationController(appContext, engine, runtime.pair, repository, settingsState, timeSource, runtime.id)
                }
            }
            // An alarm's waking is the app's one AlarmClockScheduler: only the soonest of them is armed.
            is TimerRuntime.Clock, is TimerRuntime.Alarm -> {
                notification = null
                alarms = null
            }
        }
        notification?.start(own)
        alarms?.start(own)
        return TimerSurfaces(runtime, notification, alarms, own)
    }

    /** The user is back: the hidden notifications return, and a broken chain of alarms is repaired. */
    fun onAppOpened() {
        _surfaces.value.values.forEach {
            it.notification?.onAppOpened()
            // The permission may have been granted from system settings while the app was away.
            it.notification?.refresh(appContext)
            it.alarms?.onAppOpened()
        }
        alarmClock.onAppOpened()
    }

    /** The notification permission was just granted, so posts that went nowhere are worth repeating. */
    fun refreshNotifications() = _surfaces.value.values.forEach { it.notification?.refresh(appContext) }

    /**
     * Gives the pair back the baton it was holding when the process died (PLAN §13c.2).
     *
     * Waits for the restore rather than racing it, because the pair session it queries by is itself
     * something the restore puts back. If nothing is found — no session, or a reset since — the pair
     * keeps its default of starting `first`, which is the same arbitrary choice a fresh pair makes.
     *
     * The window before this lands is a database read at process start, and the cost of losing the
     * race is one resume handing the baton to the wrong member. Worth knowing about; not worth
     * blocking `onCreate` for.
     */
    fun restorePairBaton() {
        scope.launch {
            repository.restored.first { it }
            timers.all.value
                .filter { it.kind == TimerKind.PAIR }
                .map { (it as TimerRuntime.Dual).pair }
                .forEach { pair ->
                    val session = engine.stateOf(pair.first).pairSessionId
                        ?: engine.stateOf(pair.second).pairSessionId
                        ?: return@forEach
                    val holder = repository.sessions.lastPairHolder(session) ?: return@forEach
                    withContext(Dispatchers.Main) { pair.restoreHolder(StopwatchId(holder)) }
                }
        }
    }

    /**
     * Keeps [timers] in line with the registry's rows: a timer made adds its runtime, one removed drops
     * it. Rows of a kind this build does not know are skipped, as `withTimers` skips their settings.
     * On the main thread, where [Timers] and the engine live.
     */
    fun followRegistry() {
        scope.launch {
            val dao = database.timerDao()
            combine(dao.all(), dao.deletedIds()) { rows, deleted -> rows to deleted }.collect { (rows, deleted) ->
                val known = rows.mapNotNull { row ->
                    TimerKind.entries.firstOrNull { it.name == row.kind }?.let { TimerId(row.id) to it }
                }
                withContext(Dispatchers.Main) { timers.reconcile(known, deleted.map(::TimerId).toSet()) }
            }
        }
    }

    /**
     * Deletes a timer (PLAN stage 13 step 4c). A run in progress ends as a reset would end it — logged
     * as a completed run — since deleting says "this is over" as surely as a reset does. The row stays,
     * marked, so history can still name it.
     */
    fun deleteTimer(id: TimerId) = repository.whenRestored {
        when (val timer = timers[id]) {
            is TimerRuntime.Stopwatch -> engine.reset(timer.counter)
            is TimerRuntime.Countdown -> timer.countdown.reset()
            is TimerRuntime.Dual -> timer.pair.reset()
            is TimerRuntime.Clock, is TimerRuntime.Alarm, null -> Unit
        }
        // By the settings, not the runtime: an alarm just made can be in one and not yet the other.
        val isAlarm = settingsState.value?.alarms.orEmpty().any { it.id == id }
        scope.launch { if (isAlarm) alarms.delete(id) else settings.deleteTimer(id, timeSource.wallClockMs()) }
    }

    /** [s8b] Points the screen's broadcasts at the tracker (`screen/`, PLAN §16). */
    val screenDriver = ScreenDriver(
        context = application,
        engine = engine,
        tracker = screen,
        repository = repository,
        settings = settingsState,
    )

    private companion object {
        /** [s8i] See [rebuildScreenGap]: how far back Android's screen record is trusted to reach. */
        const val MAX_REBUILT_GAP_MS = 24 * 60 * 60 * 1000L
    }
}

class StopwatchApp : Application() {
    private var started: AppContainer? = null

    /**
     * Everything but the alarm clock, made at the first ask once the phone is unlocked. **Not before**:
     * a process started by the alarm clock on a phone still locked after a reboot (PLAN §18.4.D) has
     * no database or settings to read, and making this then opens both. Only the pieces below it may be
     * reached while locked; a locked ask for this is a bug, and says so.
     */
    val container: AppContainer
        get() = started ?: synchronized(this) {
            started ?: run {
                check(unlocked) { "the app's storage is locked until the first unlock after a reboot" }
                startUnlocked()
            }
        }

    /** Whether the user's storage is open: false only between a reboot and its first unlock. */
    val unlocked: Boolean get() = getSystemService(UserManager::class.java).isUserUnlocked

    // ---- What rings before the first unlock: nothing in here reads the user's storage ----

    val timeSource: TimeSource = SystemTimeSource
    val snapshot by lazy { AlarmSnapshot(this) }
    val lockedClock by lazy { LockedAlarmClock(this, snapshot, timeSource) }

    /** The alarm ringing now, the same one locked and unlocked: a ring may outlast the unlock. */
    val alarmRinging by lazy {
        AlarmRinging(this, timeSource, snapshot) { ids, until ->
            val unlockedNow = started
            if (unlockedNow != null) {
                unlockedNow.scope.launch { ids.forEach { unlockedNow.alarms.snooze(it, until) } }
            } else {
                // Kept for the unlock to hand to the database, and rung meanwhile from here.
                snapshot.addPendingSnooze(ids, until)
                lockedClock.arm()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Cheap and idempotent, so it is unconditional rather than gated on the notification setting:
        // the channel has to exist *before* anything posts to it, and the user can turn the setting
        // on at any moment. An unused channel is invisible until something is posted to it. Before the
        // unlock too: the ring and the missed notice post to theirs.
        NotificationChannels.createAll(this)
        if (unlocked) {
            container
        } else {
            lockedClock.start()
            // The unlock hands over in this same process: the whole app starts, and arms over this.
            ContextCompat.registerReceiver(
                this,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        unregisterReceiver(this)
                        container
                    }
                },
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    private fun startUnlocked(): AppContainer {
        val container = AppContainer(this)
        started = container
        container.repository.startPersisting(container.scope)
        container.followRegistry()
        container.restorePairBaton()
        // After the channels exist, and after startPersisting: every timer's notification and alarm
        // waits for the restore that call performs before it decides anything. For the alarms the
        // reason is sharper: an unrestored engine reports a running stopwatch as sitting at zero, so a
        // goal it passed long ago would look unreached and be armed for an instant in the past.
        container.startSurfaces()
        // Snoozes made while locked, into the database before anything arms from it.
        container.scope.launch { snapshot.takePendingSnoozes().forEach { (id, until) -> container.alarms.snooze(id, until) } }
        // Needs no restore: an alarm is a time of day, not a stopwatch's elapsed time.
        container.alarmClock.start(container.scope)
        container.updateOldSounds()
        // [s8b] Waits for the restore itself; it is what the tracker's notification keeps alive.
        container.screenDriver.start(container.scope)
        container.resumeScreenTrackingIfInterrupted() // [s8f] waits for the restore itself
        return container
    }
}
