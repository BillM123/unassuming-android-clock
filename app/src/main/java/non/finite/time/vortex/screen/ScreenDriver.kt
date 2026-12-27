package non.finite.time.vortex.screen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.ScreenUse
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.follow
import non.finite.time.vortex.core.engine.screenUse
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.StopwatchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * [s8b] Points the screen at the screen tracker (PLAN §16, stage 8 step 2).
 *
 * **A driver, not a surface** — the `alarm/` package's standing, not `notification/`'s. It draws
 * nothing; it turns screen broadcasts into `DualStopwatch.follow`, and everything it decides is the
 * pure mapping in `core/engine/ScreenTracking.kt`.
 *
 * The broadcasts it needs **cannot be declared in the manifest** (PLAN §3 stage 8), so the receiver is
 * registered at runtime, on the application context, for as long as the tracker is tracking. What
 * keeps the process alive to receive them is the foreground service, which the tracker's own
 * notification holds up while it runs — so this registers and unregisters on the same condition the
 * notification exists on, and the two cannot drift.
 *
 * Every engine call here happens on the main thread, as every other mutator's does: broadcasts arrive
 * there, and the collector below is pinned to it. `StopwatchEngine.batch` is re-entrant on that
 * assumption (PLAN §14.5).
 */
class ScreenDriver(
    private val context: Context,
    private val engine: StopwatchEngine,
    private val tracker: DualStopwatch,
    private val repository: StopwatchRepository,
    private val settings: StateFlow<Settings?>,
) {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action !in LISTENED) return
            // Checked rather than trusted: an unregister and a broadcast already in flight can cross,
            // and a stray event must not restart a tracker the user has just stopped.
            //
            // [s8l] **The event says something changed; the system says what is true now.** Each
            // broadcast used to carry its own meaning (off is down, unlock is in use), and that
            // trusted the broadcast to still be news on arrival. It is not: on the Redmi,
            // ACTION_SCREEN_OFF lands 1–1.5 s after the screen goes dark (2026-10-12, read against
            // Android's own record), so turning the screen off and straight back on delivers the
            // unlock *before* the stale off — and the tracker sat on "down" for the whole use that
            // followed (22 s and 5 s in two cases that night). Asking the system on every event is the
            // rule `currentUse` already applies when tracking starts; a late event then finds the
            // screen on and unlocked and changes nothing. The cost is a blip shorter than the delay
            // going unrecorded, which is the honest outcome — it was over before it was heard of.
            if (tracking()) tracker.follow(currentUse())
        }
    }

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.Main.immediate) {
            val tracking = engine.states
                .map { states ->
                    states[tracker.first]?.isRunning == true || states[tracker.second]?.isRunning == true
                }
                .distinctUntilChanged()
            val litCounts = settings.filterNotNull().map { it.screenLitCounts }.distinctUntilChanged()

            // Waits for the restore: before it, a tracker that is mid-run reads as idle, and acting on
            // that would unregister and then miss the moment it comes back.
            combine(repository.restored, tracking, litCounts) { restored, isTracking, _ ->
                restored && isTracking
            }.collect { isTracking ->
                if (isTracking) {
                    register()
                    // **Get in step rather than wait for the next event** — on tracking starting, on
                    // the process coming back, and on the lit-screen setting changing, the screen may
                    // already disagree with whichever side holds the baton.
                    tracker.follow(currentUse())
                } else {
                    unregister()
                }
            }
        }
    }

    /** Starts tracking on whichever side the screen is on right now. Main thread. */
    fun startTracking() {
        tracker.follow(currentUse())
    }

    /** What the screen is doing now, asked of the system rather than remembered. */
    fun currentUse(): ScreenUse {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return screenUse(
            interactive = power.isInteractive,
            locked = keyguard.isKeyguardLocked,
            litCounts = litCounts(),
        )
    }

    private fun register() {
        if (registered) return
        val filter = IntentFilter().apply { LISTENED.forEach(::addAction) }
        // Not exported: these come from the system, which reaches a not-exported receiver regardless,
        // and nothing else has any business telling the tracker the screen changed.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
    }

    private fun unregister() {
        if (!registered) return
        context.unregisterReceiver(receiver)
        registered = false
    }

    private fun tracking(): Boolean =
        engine.stateOf(tracker.first).isRunning || engine.stateOf(tracker.second).isRunning

    private fun litCounts(): Boolean = settings.value?.screenLitCounts ?: false

    private companion object {
        /**
         * [s8l] The moments the screen's state can change. Which one arrived no longer matters —
         * each is a cue to ask [currentUse] — so they are one list rather than a mapping.
         */
        val LISTENED = setOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_OFF)
    }
}
