package non.finite.time.vortex.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.model.dueAt
import non.finite.time.vortex.data.AlarmSnapshot
import non.finite.time.vortex.data.ringingAlarms
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId

/**
 * Where the alarm clock rings, where its notification's Snooze and Stop land, and where the system
 * says time moved: a boot, a clock or zone change, or an update to the app. For those the process starting is most of the work — [AlarmClockScheduler]
 * arms as soon as it is made — and the nudge covers a process that was already up.
 */
class AlarmClockReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as StopwatchApp
        // Before the first unlock after a reboot, the locked alarm clock does it all, from the snapshot.
        val locked = !app.unlocked
        when (intent.action) {
            ACTION_RING -> {
                val at = intent.getLongExtra(EXTRA_AT_WALL_MS, 0L)
                if (locked) app.lockedClock.ring(at, app.alarmRinging) else ring(context, at)
            }
            ACTION_STOP -> app.alarmRinging.stop()
            ACTION_SNOOZE -> app.alarmRinging.snooze()
            // Before the first unlock the database cannot be written, and nothing posted the notice.
            ACTION_SKIP -> if (!locked) skip(context, intent.getLongExtra(EXTRA_AT_WALL_MS, 0L))
            ACTION_NOTICE -> if (!locked) app.container.alarmClock.onNoticeDue()
            // The process starting locked has armed already (StopwatchApp.onCreate).
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> Unit
            else -> if (locked) app.lockedClock.arm() else app.container.alarmClock.onTimeChanged()
        }
    }

    /**
     * Which alarms ring is worked out from the settings, not carried in the intent: an alarm edited or
     * switched off since it was armed has re-armed anyway, so the settings are the later word.
     */
    private fun ring(context: Context, atWallMs: Long) {
        val container = (context.applicationContext as StopwatchApp).container
        val pending = goAsync()
        container.scope.launch {
            try {
                val settings = withTimeoutOrNull(SettingsTimeoutMs) { container.settingsState.filterNotNull().first() }
                if (settings == null) {
                    Log.w(TAG, "gave up waiting for settings; ring at $atWallMs unannounced")
                    return@launch
                }
                val due = dueAt(settings.ringingAlarms, atWallMs, ZoneId.systemDefault())
                Log.i(TAG, "ring for $atWallMs arrived ${container.timeSource.wallClockMs() - atWallMs}ms late: $due")
                // Within the few seconds an alarm firing lets an app start a foreground service from
                // the background, which goAsync's wait is well inside.
                val ring = AlarmRinging.Ring.of(due, atWallMs, AlarmSnapshot.contentsOf(settings))
                Log.i(TAG, "drawn: ${ring.ids}")
                (context.applicationContext as StopwatchApp).alarmRinging.start(ring)
                container.alarmClock.onFired(atWallMs)
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * The next-alarm notice's Dismiss, of the alarms that were going to ring: one with no page, set for
     * the same minute, keeps its own. Re-arming follows from the settings changing.
     */
    private fun skip(context: Context, atWallMs: Long) {
        val container = (context.applicationContext as StopwatchApp).container
        val pending = goAsync()
        container.scope.launch {
            try {
                val settings = withTimeoutOrNull(SettingsTimeoutMs) { container.settingsState.filterNotNull().first() }
                    ?: return@launch
                Log.i(TAG, "skipping the ring at $atWallMs")
                container.alarms.skipRing(settings.ringingAlarms, atWallMs)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RING = "non.finite.time.vortex.ALARM_CLOCK_RING"
        const val ACTION_SKIP = "non.finite.time.vortex.ALARM_CLOCK_SKIP"
        const val ACTION_NOTICE = "non.finite.time.vortex.ALARM_CLOCK_NOTICE"
        const val ACTION_STOP = "non.finite.time.vortex.ALARM_CLOCK_STOP"
        const val ACTION_SNOOZE = "non.finite.time.vortex.ALARM_CLOCK_SNOOZE"
        const val EXTRA_AT_WALL_MS = "at_wall_ms"

        private const val TAG = "AlarmClock"

        /** Well inside a receiver's ten seconds; past it Room is wedged, not slow. */
        private const val SettingsTimeoutMs = 5_000L
    }
}
