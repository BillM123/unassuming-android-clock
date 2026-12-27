package non.finite.time.vortex.ui.alarm

import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import non.finite.time.vortex.StopwatchApp

/**
 * An alarm going off (PLAN §18.4.D step j): over the lock screen, turning the screen on, the time now
 * in the middle, Snooze under it, and stopped by pulling the whole screen up like a blind. Opened by
 * the ring's full-screen intent, and closed by the ring ending, from here or from anywhere else — the
 * notification's buttons, or giving up.
 *
 * A volume key silences it and leaves it up, to be stopped or snoozed. Back does nothing: a half-awake
 * thumb ending an alarm by leaving its screen is the thing this screen is for preventing.
 */
class AlarmRingActivity : ComponentActivity() {

    // The app's ring, never the container's: this shows on a phone still locked after a reboot too.
    private val ringing get() = (application as StopwatchApp).alarmRinging

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // No white scrim under three-button navigation in light mode, as in MainActivity.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as StopwatchApp
        setContent {
            // The ring alone, never the settings: it carries what this needs, so it shows the same on a
            // phone still locked after a reboot, with nothing else readable.
            val ring by ringing.ring.collectAsStateWithLifecycle()
            LaunchedEffect(ring) { if (ring == null) finish() }
            BackHandler {}
            val shown = ring ?: return@setContent
            RingScene(
                shown = shown,
                timeSource = app.timeSource,
                window = window,
                ownsBrightness = true,
                onStop = ringing::stop,
                onSnooze = ringing::snooze,
                math = shown.math,
                onPulledToSums = ringing::pulledToSums,
            )
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            ringing.silence()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
