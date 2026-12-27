package non.finite.time.vortex.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.usesSymbolClock
import non.finite.time.vortex.notification.NotificationIds
import non.finite.time.vortex.notification.GoalNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A goal's alarm went off.
 *
 * **Does not trust the alarm.** The extras say which goal was armed and when, and that is all they
 * are: §13.4 makes the state the source of truth and the alarm only the announcement, so this
 * re-derives `elapsed >= target` from the engine before saying anything. An alarm the system held on
 * to across a reset, or one whose extras a reused `PendingIntent` left stale, therefore costs
 * nothing.
 *
 * The other half of its job is to tell the scheduler it fired, which is not a formality — see
 * [armedGoals] for why reaching a goal is the one transition the engine cannot report, and why
 * without this line the *second* goal of a run would never be armed.
 */
class GoalAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as StopwatchApp).container
        val id = StopwatchId(intent.getStringExtra(EXTRA_STOPWATCH_ID) ?: return)
        val targetMs = intent.getLongExtra(EXTRA_TARGET_MS, 0L)

        // Unlike ActionReceiver's buttons, this cannot be answered synchronously. An alarm wakes a
        // process that may have been killed since it was armed, and a cold engine reports every
        // stopwatch as sitting at zero until the database has been read back — which would look
        // exactly like a goal that has not been reached, and would silently swallow the alert. The
        // wait is the whole reason for goAsync here.
        val pending = goAsync()
        container.scope.launch {
            try {
                val restored = withTimeoutOrNull(RestoreTimeoutMs) {
                    container.repository.restored.first { it }
                } != null

                if (!restored) {
                    // Well inside the receiver's budget, so this means Room is wedged rather than
                    // slow. Saying nothing is the safe failure: the goal stays reached and every
                    // surface still draws it correctly the moment anyone looks.
                    Log.w(TAG, "gave up waiting for restore; goal ${targetMs}ms on ${id.value} unannounced")
                    return@launch
                }

                val elapsed = container.engine.elapsedMs(id)
                // How late the alarm arrived, which dumpsys does not say: the one number a delayed
                // ring needs, to tell a late alarm from a slow alert.
                Log.i(TAG, "alarm for ${id.value} arrived ${elapsed - targetMs}ms after its target")
                val owner = container.timers.ownerOf(id)
                if (targetMs > 0L && elapsed >= targetMs && owner != null) {
                    if (owner is TimerRuntime.Countdown) {
                        container.countdownAlarm.onInstant(owner, targetMs, elapsed)
                    } else {
                        alert(context, container.settingsState.value, owner.id, id, targetMs)
                    }
                } else {
                    // Reset, edited away, or an alarm delivered a hair early. All three are ordinary,
                    // and all three are handled by the re-arm below rather than by anything here: a
                    // goal that is still ahead simply gets armed again at a recomputed instant.
                    Log.i(TAG, "stale goal alarm ignored: ${targetMs}ms on ${id.value}, at ${elapsed}ms")
                }

                container.alarmsFor(id)?.onAlarmFired()
                // A countdown's gives way to its alarm at zero; nothing else would tell it.
                container.surfaceOf(id)?.notification?.onAlarmFired()
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * Posts the alert.
     *
     * **The seam between the floor and the kind (PLAN §13.2).** Everything in `alarm/` decides *when*
     * a goal is due and knows nothing about what a target means; `notification/` decides what is
     * drawn. A countdown reaching zero arrives through the same scheduler and leaves for
     * [CountdownAlarm][non.finite.time.vortex.notification.CountdownAlarm] instead of here.
     *
     * Deliberately independent of the `notificationEnabled` setting, which governs the *ongoing*
     * readout. Turning off a permanent number in the shade is not a request to stop being told about
     * the thing you explicitly asked to be told about, and the alert has its own channel for anyone
     * who wants exactly that.
     */
    private fun alert(context: Context, settings: Settings?, timer: TimerId, id: StopwatchId, targetMs: Long) {
        val manager = NotificationManagerCompat.from(context)
        // On 33+ this is precisely the POST_NOTIFICATIONS check; below it, the user blocking the app
        // in system settings. Either way there is nothing to do and nothing to report — stage 3
        // already settled that the app stays correct with no notification (§9.2).
        if (!manager.areNotificationsEnabled()) return

        try { // [review]
            manager.notify(
                NotificationIds.goalAlert(timer),
                GoalNotification.build(
                    context = context,
                    targetMs = targetMs,
                    // Not read yet means obscured, the same asymmetry NotificationController.currentModel
                    // records: a spurious `??:??` is a disappointment, a leaked time is the one failure
                    // stage 7 exists to prevent. Unreachable in practice — the restore above has landed,
                    // and settings are read eagerly before it.
                    obscured = settings?.usesSymbolClock(id) ?: true,
                ),
            )
        } catch (e: SecurityException) { // [review] as StopwatchService.post: OEMs can disagree with the check
            Log.w(TAG, "goal alert refused", e)
        }
    }

    companion object {
        /** Fully qualified so it cannot collide with another app's. Only ever sent explicitly. */
        const val ACTION_GOAL_REACHED = "non.finite.time.vortex.alarm.GOAL_REACHED"

        const val EXTRA_STOPWATCH_ID = "stopwatch_id"
        const val EXTRA_TARGET_MS = "target_ms"

        private const val TAG = "GoalAlarm"

        /**
         * Generous against a cold start, and still far inside the ten seconds a broadcast receiver
         * gets before the system considers it hung.
         */
        private const val RestoreTimeoutMs = 5_000L
    }
}
