package non.finite.time.vortex.notification

import android.content.Context
import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import non.finite.time.vortex.data.pairNotifies // [flip2]
import non.finite.time.vortex.data.inResetMode
import non.finite.time.vortex.core.model.TimerId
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
 * The same rule as [notificationModels], for a pair (PLAN §12.10).
 *
 * Separate rather than shared because the inputs genuinely differ: this reads *two* states and has no
 * `obscured` (§12.6 has nowhere to store two symbol-clock flags). What is common — the restore gate,
 * `distinctUntilChanged`, suppression — is common by construction rather than by abstraction, since
 * one of the two would otherwise carry parameters that mean nothing to it.
 */
internal fun pairNotificationModels(
    restored: Flow<Boolean>,
    states: Flow<Map<StopwatchId, StopwatchState>>,
    suppressed: Flow<Boolean>,
    /**
     * Which reading the pair is showing (PLAN §12.2).
     *
     * An input to the flow rather than a value read when a model is built, and that is the whole fix:
     * the mode is a setting the user changes while a session is running, and nothing about the pair's
     * *state* changes when they do. Without an emission here the shade kept whatever it last posted —
     * the running totals — while the screen switched to the stretch, which is the notification
     * "showing the timers as if they were not resetting".
     */
    display: Flow<DualDisplay>,
    first: StopwatchId,
    second: StopwatchId,
    timeSource: TimeSource,
    /**
     * Who holds the baton, read at the moment a model is built rather than collected.
     *
     * It is not a flow because it is not independently observable: it only ever moves alongside an
     * engine mutation, and `states` above is already emitting for that. A flow here would be a second
     * source for one event and an opportunity for the two to disagree.
     */
    heldBy: () -> StopwatchId? = { null },
): Flow<NotificationModel?> =
    combine(restored, states, suppressed, display, ::PairInputs)
        .filter { it.restored }
        .map { inputs ->
            pairNotificationModel(
                first = inputs.states[first] ?: StopwatchState(first),
                second = inputs.states[second] ?: StopwatchState(second),
                nowElapsedRt = timeSource.elapsedRealtimeMs(),
                nowWallMs = timeSource.wallClockMs(),
                hidden = inputs.suppressed,
                display = inputs.display,
                heldBy = heldBy(),
            )
        }
        // A handover produces a new model — a new origin and a new resting value — so unlike a single
        // running stopwatch this re-posts once per swap. Still nothing per second: the digits between
        // swaps are the system's to draw. A mode change produces one too, which is the point.
        .distinctUntilChanged()

/**
 * Named rather than a `Triple`, for the reason [notificationModels]'s `Inputs` gives.
 *
 * Named apart from it because a private top-level declaration is still one declaration in the
 * package: two files here cannot both call this `Inputs`.
 */
private data class PairInputs(
    val restored: Boolean,
    val states: Map<StopwatchId, StopwatchState>,
    val suppressed: Boolean,
    val display: DualDisplay,
)

/**
 * [NotificationController]'s counterpart for the dual stopwatch.
 *
 * Deliberately a second object rather than a second configuration of the first. The two agree on
 * everything structural and differ on what they read — one state against two, one id against a pair —
 * and folding that into one class would mean a controller whose every field is conditional on which
 * kind it is serving. §9b eventually wants one of these per timer *kind*, which is what this is.
 */
class PairNotificationController(
    /** The application context, not an activity's: this outlives every screen, as its peer does. */
    private val context: Context,
    private val engine: StopwatchEngine,
    private val pair: DualStopwatch,
    private val repository: StopwatchRepository,
    private val settings: StateFlow<Settings?>,
    private val timeSource: TimeSource,
    /** The pair timer this speaks for, whose row holds its mode and its bell. */
    private val timer: TimerId = TimerId.PAIR,
) : OngoingNotification {
    /** Swiped away. In memory only, for the reason [NotificationController.onDismissed] gives. */
    private val hidden = MutableStateFlow(false)

    private val suppressed: Flow<Boolean> =
        combine(hidden, settings.filterNotNull()) { isHidden, loaded ->
            isHidden || !loaded.pairNotifies(timer) // [flip2] the app-wide switch and the pair's own
        }

    private val display: Flow<DualDisplay> =
        settings.filterNotNull().map { it.display() }.distinctUntilChanged()

    override val model: Flow<NotificationModel?> = pairNotificationModels(
        restored = repository.restored,
        states = engine.states,
        suppressed = suppressed,
        display = display,
        first = pair.first,
        second = pair.second,
        timeSource = timeSource,
        heldBy = { pair.heldBy },
    )

    /** The same answer synchronously, for the service's five-second deadline. */
    override fun currentModel(): NotificationModel? {
        if (!repository.restored.value) return null
        return pairNotificationModel(
            first = engine.stateOf(pair.first),
            second = engine.stateOf(pair.second),
            nowElapsedRt = timeSource.elapsedRealtimeMs(),
            nowWallMs = timeSource.wallClockMs(),
            hidden = hidden.value,
            // Settings may not have been read back yet on this path — the service has five seconds
            // and does not get to wait. The stored default is what an unread setting means, and the
            // flow above corrects the post a moment later if it was wrong.
            display = settings.value?.display() ?: Settings().display(),
            heldBy = pair.heldBy,
        )
    }

    override fun start(scope: CoroutineScope) {
        scope.launch {
            // Only ever starts. Stopping is the service's business — it holds both notifications and
            // is the only thing that can see when *neither* kind has anything left to show.
            model.collect { model -> if (model != null) startStopwatchService(context) }
        }

        scope.launch {
            engine.states.collect { states ->
                val a = states[pair.first] ?: return@collect
                val b = states[pair.second] ?: return@collect
                // The whole pair is back at zero, so whatever was being hidden is over. Both members
                // have to be checked: a reset zeroes them together (§12.1), and testing only one
                // would clear the flag mid-session every time that member happened to be resting at
                // zero — which in reset mode is most of the time.
                val idle = !a.isRunning && !b.isRunning
                if (idle && a.accumulatedMs == 0L && b.accumulatedMs == 0L) hidden.value = false
            }
        }
    }

    override fun onDismissed() {
        hidden.value = true
    }

    override fun onAppOpened() {
        hidden.value = false
    }

    /**
     * The one place the stored boolean becomes the mode, so the two paths above cannot disagree.
     *
     * The screen translates it separately, which is not duplication worth removing: this side of the
     * app must not depend on `ui/`, and the mapping is the definition of the setting rather than
     * logic that could drift into two behaviours.
     */
    private fun Settings.display(): DualDisplay =
        if (inResetMode(timer)) DualDisplay.CURRENT_SEGMENT else DualDisplay.ACCUMULATED
}
