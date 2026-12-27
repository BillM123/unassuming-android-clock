package non.finite.time.vortex.notification

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.countdown
import non.finite.time.vortex.data.notifies
import non.finite.time.vortex.data.usesSymbolClock

/**
 * When the countdown's ongoing notification should exist, and what it says. [NotificationController]'s
 * shape — a swipe hides it until the next run or the app is opened, and the app-wide switch and the
 * timer's own bell both turn it off — with one addition: [onAlarmFired].
 */
class CountdownNotificationController(
    private val context: Context,
    private val engine: StopwatchEngine,
    private val repository: StopwatchRepository,
    private val settings: StateFlow<Settings?>,
    private val timeSource: TimeSource,
    private val timer: TimerId = TimerId.COUNTDOWN,
) : OngoingNotification {
    val id: StopwatchId = TimerKind.COUNTDOWN.stopwatchIds(timer).single()

    private val hidden = MutableStateFlow(false)

    /** Reaching zero changes nothing in the engine, so the alarm says so. See [countdownNotificationModel]. */
    private val nudges = MutableStateFlow(0)

    override val model: Flow<NotificationModel?> =
        combine(repository.restored, engine.states, settings.filterNotNull(), hidden, nudges) {
                restored, states, loaded, isHidden, _ ->
            if (!restored) null else model(states[id] ?: StopwatchState(id), loaded, isHidden)
        }.distinctUntilChanged()

    /** The same answer, synchronously, for the service's five-second deadline. */
    override fun currentModel(): NotificationModel? {
        if (!repository.restored.value) return null
        return model(engine.stateOf(id), settings.value ?: return null, hidden.value)
    }

    private fun model(state: StopwatchState, loaded: Settings, isHidden: Boolean) = countdownNotificationModel(
        state = state,
        plan = loaded.countdown(timer),
        nowElapsedRt = timeSource.elapsedRealtimeMs(),
        nowWallMs = timeSource.wallClockMs(),
        hidden = isHidden || !loaded.notifies(id),
        obscured = loaded.usesSymbolClock(id),
    )

    override fun start(scope: CoroutineScope) {
        scope.launch {
            model.collect { if (it != null) startStopwatchService(context) }
        }
        scope.launch {
            // Back at zero, so the next run is not swallowed by a swipe from this one.
            engine.states
                .map { it[id]?.isIdle ?: true }
                .distinctUntilChanged()
                .collect { idle -> if (idle) hidden.value = false }
        }
    }

    override fun onDismissed() {
        hidden.value = true
    }

    override fun onAlarmFired() {
        nudges.value++
    }

    override fun onAppOpened() {
        hidden.value = false
    }
}
