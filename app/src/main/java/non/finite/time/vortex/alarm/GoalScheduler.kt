package non.finite.time.vortex.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.goalsFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Arms and cancels the alarm that alerts a goal.
 *
 * **A floor, not a kind (PLAN §13.2).** Everything here is "wake at this monotonic instant for this
 * stopwatch"; nothing knows whether the target is being counted up to or down from. That is why it is
 * its own package rather than part of `notification/` — stage 9's timer needs the same waking and
 * none of the goal's meaning, and burying this under the thing it happens to alert through is what
 * would make it hard to reuse. The kind keeps what the target *means*, which lives above.
 *
 * Application-scoped, started beside [NotificationController]
 * [non.finite.time.vortex.notification.NotificationController] and for the same reason: an alert that
 * only works while a screen is alive is an alert that does not work.
 *
 * The alarm is derived state, re-computed on every transition, never armed once and forgotten
 * (§13.4). And it is never the source of truth about whether a goal was reached — a lost alarm costs
 * the alert, not the fact, because reached is `elapsed >= target` computed on read and no surface
 * needs to be told.
 *
 * **Reboot needs nothing here** (§13.5). Alarms do not survive one, and neither does the run they
 * belong to: a stopwatch that was running comes back fresh on a new `runId`, so its goals are
 * unreached and re-arm on the next start, and one that was paused had nothing armed. No
 * `RECEIVE_BOOT_COMPLETED`, no reschedule receiver.
 */
class GoalScheduler(
    private val context: Context,
    private val engine: StopwatchEngine,
    private val repository: StopwatchRepository,
    /** The container's shared settings state — the same one every other surface reads. */
    private val settings: StateFlow<Settings?>,
    private val timeSource: TimeSource,
    /** Which stopwatch this schedules for. */
    val id: StopwatchId = StopwatchId.DEFAULT,
    /** The targets to wake at: a stopwatch's goals, or a countdown's one target at its duration. */
    private val targets: (Settings) -> Goals = { it.goalsFor(id) },
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    /** See [armedGoals]: the transitions that no state change reports. */
    private val nudges = MutableStateFlow(0)

    /**
     * The last arm had to settle for an inexact alarm, so the alert may be minutes late.
     *
     * Recorded rather than swallowed because §13.6 is explicit that inexact-and-labelled beats
     * inexact-and-silent: a goal that can fire ten minutes after the fact is worse than useless to
     * someone who believes it is exact. Nothing draws this yet — §13.10 leaves the form of the notice
     * open — but the fact is kept so that whichever surface takes it has something to read.
     */
    private val _inexact = MutableStateFlow(false)
    val inexact: StateFlow<Boolean> = _inexact.asStateFlow()

    val armed: Flow<ArmedGoal?> = armedGoals(
        restored = repository.restored,
        states = engine.states,
        goals = settings.filterNotNull().map(targets),
        nudges = nudges,
        id = id,
        timeSource = timeSource,
    )

    fun start(scope: CoroutineScope) {
        scope.launch { armed.collect(::apply) }
        watchExactAlarmPermission()
    }

    /** Its timer is gone: what it armed goes with it, once the collector above is cancelled. */
    fun stop() {
        cancel()
        permissionWatch?.let { context.unregisterReceiver(it) }
        permissionWatch = null
    }

    /**
     * An alarm of ours fired, so what should be armed has moved on. See [armedGoals] for why this
     * cannot come from the engine.
     */
    fun onAlarmFired() {
        nudges.value++
    }

    /**
     * The user opened the app, which is where a broken chain of alarms is repaired.
     *
     * Each goal is armed by the previous one firing (§13.9c), so an alarm that never arrives takes
     * every goal after it with it. The two ways that actually happens — a force-stop, and an OEM
     * autostart block — share a recovery: **only the user launching the app can undo either.** So
     * this is not a hopeful extra sweep, it is the exact moment the app regains the ability to do
     * anything at all, and re-arming then costs one recomputation.
     *
     * Not a substitute for the alert that was missed; nothing can be. It restores the ones ahead.
     */
    fun onAppOpened() {
        nudges.value++
    }

    private fun apply(goal: ArmedGoal?) {
        if (goal == null) {
            cancel()
            return
        }

        val pendingIntent = armIntent(goal)

        // No cancel first, deliberately. `set…` is documented to cancel any alarm already scheduled
        // for an equal IntentSender, and equality ignores extras — so this replaces the previous arm
        // in one binder call rather than two, with no window in between where nothing is armed. A
        // `cancel()` here would look like diligence and be neither cheaper nor safer.
        if (canScheduleExact()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    goal.atElapsedRt,
                    pendingIntent,
                )
                _inexact.value = false
                return
            } catch (e: SecurityException) {
                // The check and the call are not atomic, and on 31–32 the permission is revocable at
                // any moment. Losing the race must cost lateness, not a crash.
                Log.w(TAG, "exact alarm refused after canScheduleExactAlarms() said yes", e)
            }
        }

        // §13.6's fallback. `setAndAllowWhileIdle` still escapes Doze, which the plain `set` does not
        // — it is the *precision* that is given up here, not the ability to fire at all.
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            goal.atElapsedRt,
            pendingIntent,
        )
        _inexact.value = true
    }

    private fun cancel() {
        // FLAG_NO_CREATE: null means nothing was ever armed, which is the ordinary case for every
        // stopwatch without goals. Building a PendingIntent purely to cancel it would work and would
        // register an intent with the system on the way past.
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode(id),
            alarmIntent(id, targetMs = 0L),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )
        if (existing != null) alarmManager.cancel(existing)
        _inexact.value = false
    }

    private fun armIntent(goal: ArmedGoal): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode(goal.id),
        alarmIntent(goal.id, goal.targetMs),
        // UPDATE_CURRENT is load-bearing rather than cautious: equality ignores extras, so without it
        // every re-arm would reuse the first goal's `targetMs` and the alert would name the wrong
        // target. IMMUTABLE because nothing downstream fills anything in, and mandatory from API 31.
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarmIntent(id: StopwatchId, targetMs: Long) =
        Intent(context, GoalAlarmReceiver::class.java)
            // Explicit component, and an action only so that two stopwatches' intents differ in
            // something `filterEquals` actually looks at. Since API 26 a manifest-declared receiver
            // gets no implicit broadcasts, so an action alone would reach nothing.
            .setAction(GoalAlarmReceiver.ACTION_GOAL_REACHED)
            .putExtra(GoalAlarmReceiver.EXTRA_STOPWATCH_ID, id.value)
            .putExtra(GoalAlarmReceiver.EXTRA_TARGET_MS, targetMs)

    /**
     * The permission ladder (§13.6), which is three cases wearing two names:
     *  - **26–30** — exact alarms are unrestricted, and [AlarmManager.canScheduleExactAlarms] does
     *    not exist to be asked.
     *  - **31–32** — `SCHEDULE_EXACT_ALARM`, granted at install and **user-revocable**, so this has to
     *    be asked every single time rather than cached.
     *  - **33+** — `USE_EXACT_ALARM`, granted at install and not revocable, so the same call is a
     *    constant `true`. The app qualifies for it: its core function is timers.
     */
    private fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /**
     * Granting the permission from system settings has to re-arm what is already armed.
     *
     * Nothing about the stopwatch changed, so nothing would otherwise emit — the same shape as
     * [NotificationController.refresh][non.finite.time.vortex.notification.NotificationController.refresh]
     * for the notification permission, and for the same reason: "what should happen" and "is the app
     * allowed to do it" are different questions and only the first one is a flow.
     *
     * Runtime-registered rather than in the manifest because the broadcast is not delivered to
     * manifest receivers. Only 31+ has it, and only 31–32 can ever send it.
     */
    private var permissionWatch: BroadcastReceiver? = null

    private fun watchExactAlarmPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = onAlarmFired()
            }.also { permissionWatch = it },
            IntentFilter(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED),
            // A protected system broadcast: NOT_EXPORTED is the documented choice, and it stops
            // anything else on the phone forging one.
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private companion object {
        const val TAG = "GoalScheduler"

        /**
         * Per stopwatch, so that two of them cannot share one alarm. `String.hashCode` is specified
         * by the language rather than the implementation, which is what makes it stable enough across
         * processes to keep addressing the same pending intent — the same reasoning, and the same
         * shape, as `ActionReceiver.requestCode`.
         */
        fun requestCode(id: StopwatchId): Int = "goal|${id.value}".hashCode()
    }
}
