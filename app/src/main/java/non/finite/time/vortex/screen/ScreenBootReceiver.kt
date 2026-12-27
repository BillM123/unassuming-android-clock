package non.finite.time.vortex.screen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import non.finite.time.vortex.StopwatchApp
import kotlinx.coroutines.launch

/**
 * [s8b] Restarts screen tracking after a reboot, **if it was tracking when the phone went down**.
 *
 * [s8f] The deciding moved to `AppContainer.resumeScreenTrackingIfInterrupted`, which every process
 * start runs — a process killed while tracking needs exactly what a reboot does. Receiving this
 * broadcast is what starts the process at boot, so the work is already under way by the time
 * [onReceive] is called; it only holds the broadcast open until that work is done, since Android's
 * leave to start a foreground service from the background at boot belongs to handling it.
 *
 * A reboot is the one thing the timestamp design cannot carry across (CLAUDE.md), so the restore
 * brings a running tracker back stopped, its open stretch closed as unmeasured. This starts a fresh
 * run in its place — a new run is the honest record, since the stretch across the reboot was never
 * measured. Whether it *was* tracking is read off the log rather than stored: a reboot leaves the last
 * stretch unmeasured, a stop by the user leaves it measured (`SessionDao.lastEndedInterrupted`).
 *
 * MIUI blocks boot receivers unless the app is allowed to autostart (PLAN §5.1). Then this never runs,
 * and tracking stays stopped until the user starts it — the cautious failure.
 */
class ScreenBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val container = (context.applicationContext as StopwatchApp).container
        val pending = goAsync()

        container.scope.launch {
            try {
                container.resumeScreenTrackingIfInterrupted().join() // [s8f] the same job, not a second
            } finally {
                pending.finish()
            }
        }
    }
}
