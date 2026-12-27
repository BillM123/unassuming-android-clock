package non.finite.time.vortex.notification

import android.content.Context
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.SettingsRepository
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.countdown

/**
 * What a countdown does at zero, whichever countdown it is: ring or alert, give up, and fall silent once
 * it is no longer finished. With it the time added to a run, which is what takes one off zero.
 *
 * One for them all, and nothing here waits on a timer's own pieces having been made: the alarm that
 * calls [onInstant] can be what started the process.
 */
class CountdownAlarm(
    private val context: Context,
    private val scope: CoroutineScope,
    private val engine: StopwatchEngine,
    private val repository: StopwatchRepository,
    private val settings: SettingsRepository,
    private val settingsState: StateFlow<Settings?>,
    private val timeSource: TimeSource,
) {
    private val _ringNudges = MutableStateFlow(0)

    /** Giving up changes nothing [CountdownRingService] watches, so the alarm that gives up says so. */
    val ringNudges: StateFlow<Int> = _ringNudges.asStateFlow()

    /**
     * Clears a countdown's alarm whenever it is no longer finished, from anywhere: stopped in the app
     * it would otherwise carry on ringing in the shade, and time added while ringing is a countdown
     * running again. A reset also drops the time added to the run. After the restore, since a cold
     * start's empty engine looks reset and would silence an alarm that is genuinely due.
     *
     * Reaching zero changes neither input, so this cannot clear an alarm the moment it is posted.
     */
    fun watch(timer: TimerId, counter: StopwatchId, own: CoroutineScope) {
        own.launch {
            repository.restored.first { it }
            combine(engine.states, settingsState.filterNotNull()) { all, loaded ->
                val state = all[counter] ?: StopwatchState(counter)
                val plan = loaded.countdown(timer)
                Triple(state.isIdle, plan.isFinished(state.elapsedMsAt(timeSource.elapsedRealtimeMs())), plan.addedMs > 0L)
            }
                .distinctUntilChanged()
                .collect { (idle, finished, extended) ->
                    if (!finished) NotificationManagerCompat.from(context).cancel(NotificationIds.countdownAlarm(timer))
                    if (idle && extended) settings.setExtra(timer, 0L)
                }
        }
    }

    /** A countdown's add-time button, from the page or either notification. Idle, there is no run to add to. */
    fun addTime(countdown: TimerRuntime.Countdown) = repository.whenRestored {
        val loaded = settingsState.value ?: return@whenRestored
        val run = countdown.countdown
        if (run.state.isIdle) return@whenRestored
        val added = loaded.countdown(countdown.id).withTimeAdded(run.elapsedMs).addedMs
        scope.launch { settings.setExtra(countdown.id, added) }
    }

    /**
     * The alarm for one of `CountdownPlan.instants` arrived, and the countdown is at or past the
     * [targetMs] it was armed for. Past the instant its ringing gives up — this alarm, or zero's
     * arriving that late — it is still finished, and says so, but quietly.
     */
    fun onInstant(countdown: TimerRuntime.Countdown, targetMs: Long, elapsedMs: Long) {
        // Settings not read yet: ringing, since an alarm that rings when asked to be quiet is the
        // lesser failure.
        val plan = settingsState.value?.countdown(countdown.id) ?: CountdownPlan(lengthMs = targetMs)
        // Time added while this alarm was on its way: there is more to run, and a later one is armed.
        if (!plan.isFinished(elapsedMs)) return
        alert(plan, countdown.id, countdown.countdown.counter, givenUp = plan.hasGivenUp(elapsedMs))
        _ringNudges.value++
    }

    private fun alert(plan: CountdownPlan, timer: TimerId, id: StopwatchId, givenUp: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val ringing = !givenUp && plan.ringsUntilStopped
        // Its own sound is played by the service, which posts the notification itself. Where it may
        // not start, the notification rings the old way, with the channel's sound.
        if (ringing && CountdownRingService.start(context, timer)) return
        try {
            // Its own id, so two countdowns at zero ring as two alarms, each with its own Stop. Given
            // up, the ringing one is cancelled first: a silent post over it was not enough to stop
            // its sound. The app's own cancel sends no delete intent, so it does not reset the run.
            if (givenUp) manager.cancel(NotificationIds.countdownAlarm(timer))
            manager.notify(
                NotificationIds.countdownAlarm(timer),
                CountdownNotification.build(context, id, plan.targetMs, ringing, plan.addStepMs, silent = givenUp),
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "countdown alert refused", e)
        }
    }

    private companion object {
        const val TAG = "CountdownAlarm"
    }
}
