package non.finite.time.vortex.notification

import android.content.Context
import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.usesSymbolClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * [s8b] When the screen tracker's notification should exist, and what it says (PLAN §16).
 *
 * The pair's controller's shape, with two things taken out on purpose. There is no hidden flag and
 * no notification-setting suppression: this notification is what holds the foreground service up
 * while tracking, and the service is what keeps the screen events arriving — so anything that could
 * hide it would quietly stop the tracking it reports on. A swipe on API 33+ removes it until the
 * next post; turning the channel down in Android's settings is the supported way to quieten it.
 */
class ScreenNotificationController(
    private val context: Context,
    private val engine: StopwatchEngine,
    private val tracker: DualStopwatch,
    private val repository: StopwatchRepository,
    private val settings: StateFlow<Settings?>, // [s8d]
    private val timeSource: TimeSource,
) : OngoingNotification {
    // [s8d] Both members carry the timer's flag (`withTimers` spreads it over a timer's counters), so
    // either one answers. Not read yet means hidden — NotificationController's asymmetry: a frame of
    // symbols on a visible clock is a glitch, a frame of digits on a hidden one is the leak.
    private val obscured: Flow<Boolean> =
        settings.map { it?.usesSymbolClock(tracker.first) ?: true }.distinctUntilChanged()

    // [s8j] Off until read: a pop-up the user did not ask for is worse than one missed on a cold start.
    private val popUp: Flow<Boolean> =
        settings.map { it?.screenPopUp ?: false }.distinctUntilChanged()

    override val model: Flow<NotificationModel?> =
        combine(repository.restored, engine.states, obscured, popUp) { restored, states, obscured, popUp ->
            if (!restored) return@combine null
            screenNotificationModel(
                first = states[tracker.first] ?: StopwatchState(tracker.first),
                second = states[tracker.second] ?: StopwatchState(tracker.second),
                nowElapsedRt = timeSource.elapsedRealtimeMs(),
                nowWallMs = timeSource.wallClockMs(),
                display = DISPLAY,
                obscured = obscured,
                popUp = popUp, // [s8j]
            )
        }
            // A *running* tracker produces the same model until the next handover, which is what lets
            // the chronometer count without anything here running again.
            .distinctUntilChanged()
            .markingPopUps() // [s8j]

    /**
     * [s8j] Marks each model against the one before it ([markScreenPopUp]). Per collector, which is
     * right: each one has seen its own sequence, and only the service's sequence posts anything.
     */
    private fun Flow<NotificationModel?>.markingPopUps(): Flow<NotificationModel?> = flow {
        var previous: NotificationModel? = null
        collect { current ->
            emit(markScreenPopUp(previous, current))
            previous = current
        }
    }

    /** The same answer, synchronously, for the service's five-second deadline. */
    override fun currentModel(): NotificationModel? {
        if (!repository.restored.value) return null
        return screenNotificationModel(
            first = engine.stateOf(tracker.first),
            second = engine.stateOf(tracker.second),
            nowElapsedRt = timeSource.elapsedRealtimeMs(),
            nowWallMs = timeSource.wallClockMs(),
            display = DISPLAY,
            obscured = settings.value?.usesSymbolClock(tracker.first) ?: true, // [s8d]
            // [s8j] On the right channel, but never an alert: with nothing before it, nothing opens.
            popUp = settings.value?.screenPopUp ?: false,
        )
    }

    override fun start(scope: CoroutineScope) {
        scope.launch {
            model.filter { it != null }.collect { startStopwatchService(context) }
        }
    }

    private companion object {
        /**
         * [s8c] Fixed by the kind, as on the page (PLAN §16b.1), so the shade and the page agree
         * because they are the same kind rather than because two reads of one setting matched.
         */
        val DISPLAY = DualDisplay.CURRENT_SEGMENT
    }
}
