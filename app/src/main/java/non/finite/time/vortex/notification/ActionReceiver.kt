package non.finite.time.vortex.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import non.finite.time.vortex.AppContainer
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.CountdownRun
import non.finite.time.vortex.core.engine.SessionSource
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.engine.TimerRuntime

/**
 * The notification's buttons.
 *
 * A receiver rather than a service or an activity: the work is one synchronous call into the engine,
 * and since API 31 a notification may not *trampoline* — tapping it cannot reach a receiver or service
 * that then launches an activity. Nothing here launches anything, so the ban does not apply; the one
 * intent that does open the app goes straight to `MainActivity` from the notification itself.
 *
 * Every action goes through [non.finite.time.vortex.core.engine.StopwatchEngine] exactly as the
 * on-screen buttons do. In particular a reset from here is a *logged, completed run* (PLAN §1.3) and
 * not a shortcut that skips the session log.
 */
class ActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as StopwatchApp).container
        val id = StopwatchId(intent.getStringExtra(EXTRA_STOPWATCH_ID) ?: StopwatchId.DEFAULT.value)

        // Cheap and synchronous — the engine only rewrites an in-memory state map, and the resulting
        // database writes are already someone else's problem (the repository collects the event on its
        // own scope). Except on a cold start: a button pressed on a notification the dead process left
        // behind wakes an engine that is still empty, so the press waits for the restore, and goAsync
        // keeps the broadcast — and so the process — alive until it has been applied.
        val pending = goAsync()
        container.repository.whenRestored {
            try {
                act(container, intent.action, id)
            } finally {
                pending.finish()
            }
        }
    }

    private fun act(container: AppContainer, action: String?, id: StopwatchId) {
        val engine = container.engine
        when (action) {
            ACTION_TOGGLE -> engine.toggle(id)
            ACTION_RESET -> engine.reset(id)
            // The pair's two, which go through DualStopwatch rather than the engine: a handover is
            // two engine calls in an order that matters, and its reset has to reach both members.
            // A pair-aware reset here is also what keeps §12.3's stray-reset hazard off this surface.
            // The pair is whichever owns the counter the button names.
            ACTION_SWAP -> (container.timers.ownerOf(id) as? TimerRuntime.Dual)?.pair?.swap()
            ACTION_PAIR_RESET -> (container.timers.ownerOf(id) as? TimerRuntime.Dual)?.pair?.reset()
            // [s8b] The tracker's one button. A reset, through the container so it is the same stop
            // the page's button makes (PLAN §16).
            ACTION_STOP_TRACKING -> container.stopScreenTracking()
            // Made from the counter the button names, not looked up: see [CountdownRun].
            ACTION_COUNTDOWN_STOP -> CountdownRun(engine, id).reset()
            ACTION_COUNTDOWN_ADD -> (container.timers.ownerOf(id) as? TimerRuntime.Countdown)?.let(container.countdownAlarm::addTime)
            ACTION_COUNTDOWN_TOGGLE -> CountdownRun(engine, id).toggle()
            // Swipe. Note this changes nothing about the stopwatch — it keeps running, and the
            // measurement is safe with or without a live process (§1.1). Only the display goes.
            // Routed to the timer that owns the counter: with several notifications in the shade,
            // dismissing one must not hide another.
            ACTION_DISMISS -> container.surfaceOf(id)?.notification?.onDismissed()
        }
    }

    companion object {
        // Fully qualified so they cannot collide with another app's. These are only ever sent
        // explicitly (below), so they are not a public surface — the receiver is not exported.
        const val ACTION_TOGGLE = "non.finite.time.vortex.notification.TOGGLE"
        const val ACTION_RESET = "non.finite.time.vortex.notification.RESET"

        /** The dual stopwatch's play/pause. It has no pause, only a handover (PLAN §12.1). */
        const val ACTION_SWAP = "non.finite.time.vortex.notification.SWAP"

        /** Distinct from [ACTION_RESET] because it must reset *both* members (PLAN §12.1). */
        const val ACTION_PAIR_RESET = "non.finite.time.vortex.notification.PAIR_RESET"

        const val ACTION_STOP_TRACKING = "non.finite.time.vortex.notification.STOP_TRACKING" // [s8b]

        /** A finished countdown's Stop, and its swipe: see [CountdownNotification] for why both reset. */
        const val ACTION_COUNTDOWN_STOP = "non.finite.time.vortex.notification.COUNTDOWN_STOP"

        /** A running countdown's pause and resume, resuming as [SessionSource.TIMER] rather than as a stopwatch. */
        const val ACTION_COUNTDOWN_TOGGLE = "non.finite.time.vortex.notification.COUNTDOWN_TOGGLE"

        /** A countdown's add-time button, running, paused or ringing. */
        const val ACTION_COUNTDOWN_ADD = "non.finite.time.vortex.notification.COUNTDOWN_ADD"

        /**
         * Fired by the notification's delete intent, i.e. the user swiped it away.
         *
         * Deliberately *not* reset: a reset writes a completed run to an append-only log with no undo
         * (§1.3), and swipe is the unconfirmed gesture people use to tidy the shade without reading
         * it. It is also the one gesture with the same meaning in every app on the phone, and it does
         * not exist at all below API 33 — binding a destructive action to it would make the app mean
         * different things on different Android versions.
         */
        const val ACTION_DISMISS = "non.finite.time.vortex.notification.DISMISS"

        private const val EXTRA_STOPWATCH_ID = "stopwatch_id"

        /**
         * Distinct per action *and per stopwatch*, and it must be both: [PendingIntent] equality
         * ignores extras, so two intents differing only in their payload are treated as the same
         * pending intent and the second silently reuses the first.
         *
         * The comment that used to sit here expected stage 6 to be what forced the id in. The dual
         * stopwatch (PLAN §12) got here first — it is the app's second and third stopwatch ids — so
         * the hand-numbered table is gone. `String.hashCode` is specified by the language rather than
         * left to the implementation, so these are stable across processes and versions, which is what
         * a request code has to be to keep addressing the same pending intent.
         */
        private fun requestCode(action: String, id: StopwatchId): Int =
            "$action|${id.value}".hashCode()

        fun pendingIntent(context: Context, action: String, id: StopwatchId): PendingIntent {
            val intent = Intent(context, ActionReceiver::class.java)
                // Explicit component. Since API 26 a manifest-declared receiver gets no implicit
                // broadcasts at all, so an action-only intent would silently do nothing.
                .setAction(action)
                .putExtra(EXTRA_STOPWATCH_ID, id.value)

            return PendingIntent.getBroadcast(
                context,
                requestCode(action, id),
                intent,
                // IMMUTABLE because nothing downstream needs to fill anything in; mandatory from API
                // 31 to state one or the other. UPDATE_CURRENT so a rebuilt notification refreshes the
                // extras rather than resurrecting a stale intent.
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
