package non.finite.time.vortex.notification

import android.content.Context
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.usesSymbolClock
import non.finite.time.vortex.data.notifies // [flip2]
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The rule for what the notification should be showing, as a flow.
 *
 * A free function, taking flows rather than the objects that own them, purely so it can be tested:
 * [NotificationController] needs a [Context] and a real repository, and neither exists in a JVM unit
 * test. Everything worth asserting about *when* a notification appears lives here.
 *
 * Emits nothing at all until [restored] is true. That is not a nicety — see the property on
 * [StopwatchRepository.restored] for what goes wrong without it.
 */
internal fun notificationModels(
    restored: Flow<Boolean>,
    states: Flow<Map<StopwatchId, StopwatchState>>,
    /** Swiped away *or* switched off in settings — from here the two are the same thing. */
    suppressed: Flow<Boolean>,
    /** This stopwatch shows symbols rather than digits (stage 7, PLAN §11). */
    obscured: Flow<Boolean>,
    id: StopwatchId,
    timeSource: TimeSource,
): Flow<NotificationModel?> =
    combine(restored, states, suppressed, obscured, ::Inputs)
        .filter { it.restored }
        .map { inputs ->
            inputs.states[id]?.toNotificationModel(
                nowElapsedRt = timeSource.elapsedRealtimeMs(),
                nowWallMs = timeSource.wallClockMs(),
                hidden = inputs.suppressed,
                obscured = inputs.obscured,
            )
        }
        // The service re-posts on every emission, so this is what keeps a lap — which changes the
        // state but nothing the notification draws — from rebuilding the notification.
        .distinctUntilChanged()

/** Named rather than a `Triple` only because four inputs is where positional destructuring stops being readable. */
private data class Inputs(
    val restored: Boolean,
    val states: Map<StopwatchId, StopwatchState>,
    val suppressed: Boolean,
    val obscured: Boolean,
)

/**
 * Decides whether there should be a notification at all, and makes sure the service exists when there
 * should be.
 *
 * Lives at application scope beside the repository's write loops, and for the same reason: it has to
 * keep working with no UI alive. The split with [StopwatchService] is that this decides and the
 * service renders — the service holds no rules of its own, so there is one place to look when the
 * notification appears at the wrong moment.
 */
class NotificationController(
    private val context: Context,
    private val engine: StopwatchEngine,
    private val repository: StopwatchRepository,
    /**
     * The container's shared settings state, not the repository: this class needs the current value
     * *synchronously* in [currentModel], and it is not the only surface that does. See
     * [non.finite.time.vortex.AppContainer.settingsState].
     */
    private val settings: StateFlow<Settings?>,
    private val timeSource: TimeSource,
    /** Which stopwatch this controller speaks for: one controller per stopwatch timer. */
    private val id: StopwatchId = StopwatchId.DEFAULT,
) : OngoingNotification {
    /**
     * The user swiped the notification away.
     *
     * In memory only, deliberately not a setting: dismissing is "not now", not "never". It clears when
     * the stopwatch returns to zero or when the app is next opened, and a process death clears it too
     * — which is the right outcome, since a notification that came back after a restart is the only
     * hint the user gets that the process died at all.
     */
    private val hidden = MutableStateFlow(false)

    /**
     * Swiped away, or turned off in settings.
     *
     * Two different gestures with the same consequence, folded together here rather than threaded
     * separately through the flow: a dismissal is temporary and a setting is not, but neither means
     * anything to the thing drawing the notification.
     */
    private val suppressed: Flow<Boolean> =
        combine(hidden, settings.filterNotNull()) { isHidden, loaded ->
            isHidden || !loaded.notifies(id) // [flip2] the app-wide switch and this timer's own
        }

    private val obscured: Flow<Boolean> =
        settings.filterNotNull().map { it.usesSymbolClock(id) }

    /**
     * What the notification should be showing, or null for "there should not be one".
     *
     * Emits nothing at all until state has been read back from the database. That is not a nicety:
     * an empty engine is indistinguishable from "no stopwatches" for the first moments of a process,
     * and a service that acted on it would stop itself immediately after a sticky restart, taking the
     * notification of a still-running stopwatch with it (PLAN §5.1).
     */
    override val model: Flow<NotificationModel?> = notificationModels(
        restored = repository.restored,
        states = engine.states,
        suppressed = suppressed,
        obscured = obscured,
        id = id,
        timeSource = timeSource,
    )

    /**
     * The same answer, right now, for the one caller that cannot wait for a flow: see the service.
     *
     * Ignores the notification setting, which lives in DataStore and has no synchronous read. The
     * controller does not start the service while the setting is off, so the only way to arrive here
     * with it off is a sticky restart by the system — in which case the notification shows for the
     * moment it takes the flow to emit, and the service then stops itself.
     */
    override fun currentModel(): NotificationModel? {
        if (!repository.restored.value) return null
        return engine.stateOf(id).toNotificationModel(
            nowElapsedRt = timeSource.elapsedRealtimeMs(),
            nowWallMs = timeSource.wallClockMs(),
            hidden = hidden.value,
            // Not read yet means obscured. The two ways of being wrong for that one window are not
            // symmetric: showing `??:??` to someone who never asked for it is a flicker, while
            // showing the real time to someone who did is the single failure stage 7 exists to
            // prevent. Only reachable on a sticky restart, where the system rebuilds the service
            // before Application.onCreate's eager collection has produced anything.
            obscured = settings.value?.usesSymbolClock(id) ?: true,
        )
    }

    override fun start(scope: CoroutineScope) {
        scope.launch {
            model.collect { model ->
                // Only ever starts. Stopping is the service's own business — it is the thing holding
                // the notification, and having it remove itself keeps that in one place.
                if (model != null) startService()
            }
        }

        scope.launch {
            engine.states.collect { states ->
                val state = states[id] ?: return@collect
                // Back at zero, so whatever the user was hiding is over. Leaving the flag set would
                // silently swallow the notification of the *next* run.
                if (!state.isRunning && state.accumulatedMs == 0L) hidden.value = false
            }
        }
    }

    /** The notification was swiped away. */
    override fun onDismissed() {
        hidden.value = true
    }

    /**
     * The user opened the app.
     *
     * Coming back to the app is a clear enough signal that the earlier "not now" has expired, and it
     * is the only way to get the notification back without resetting the stopwatch.
     */
    override fun onAppOpened() {
        hidden.value = false
    }

    private fun startService() = startStopwatchService(context)
}
