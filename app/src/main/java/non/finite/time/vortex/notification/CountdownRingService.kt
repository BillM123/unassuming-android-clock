package non.finite.time.vortex.notification

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import non.finite.time.vortex.AppContainer
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.DefaultAddStepMs
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.countdown

/**
 * Countdowns ringing (stage 9): the sound and the shaking, played here and not by the channel, whose
 * sound is fixed once made while each countdown has its own — [AlarmRingService]'s reason.
 *
 * It follows [ringingCountdowns]. Neither reaching zero nor giving up changes the engine, so the alarm
 * receiver starts this at the first and nudges it at the second; everything that ends a ring does
 * change it, and this stops on its own.
 *
 * **One sound at a time**, the countdown that reached zero last's: two at once is noise. Each keeps
 * its own notification, and the one playing is the one holding the foreground.
 */
class CountdownRingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following: Job? = null
    private var player: MediaPlayer? = null
    /** Whose sound is playing, and which: a sound picked while it rings is played from then on. */
    private var playing: Pair<TimerId, String?>? = null
    private var foreground: TimerId? = null
    private val vibrator by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as StopwatchApp).container
        // In the foreground first, whatever follows: a service started this way that has not within
        // five seconds is killed. The one asked for stands in if the ring is already over.
        val asked = intent?.getStringExtra(EXTRA_TIMER)?.let(::TimerId)
        val top = ringing(container).firstOrNull()?.timer ?: asked
        if (top == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        holdForeground(container, top)
        if (following == null) following = scope.launch {
            combine(
                container.engine.states,
                container.settingsState.filterNotNull(),
                container.timers.all,
                container.countdownAlarm.ringNudges,
            ) { _, _, _, _ -> ringing(container) }.collect { follow(container, it) }
        }
        return START_NOT_STICKY
    }

    private fun ringing(container: AppContainer): List<RingingCountdown> {
        val settings = container.settingsState.value ?: return emptyList()
        val countdowns = container.timers.all.value
            .filterIsInstance<TimerRuntime.Countdown>()
            .map { it.id to it.countdown.counter }
        return ringingCountdowns(countdowns, container.engine.states.value, settings, container.timeSource.elapsedRealtimeMs())
    }

    private fun follow(container: AppContainer, ringing: List<RingingCountdown>) {
        val top = ringing.firstOrNull()
        if (top == null) {
            end(container)
            return
        }
        val before = foreground
        if (top.timer != before) {
            holdForeground(container, top.timer)
            // Handing the foreground over does not take the old one's notification with it.
            if (before != null && ringing.none { it.timer == before }) release(container, before)
        }
        val sound = container.settingsState.value?.countdownSounds?.get(top.timer)?.ringtone
        if (playing != top.timer to sound) loud(top.timer, sound)
    }

    private fun loud(timer: TimerId, sound: String?) {
        quiet()
        player = AlarmPlayer.start(this, sound?.let(Uri::parse))
        playing = timer to sound
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0), VibrationAttributes)
    }

    private fun quiet() {
        AlarmPlayer.stop(player)
        player = null
        playing = null
        vibrator.cancel()
    }

    /** Its notification as it rings, on the silent channel, since the sound is this service's. */
    private fun holdForeground(container: AppContainer, timer: TimerId) {
        val plan = container.settingsState.value?.countdown(timer)
        val counter = container.timers[timer]?.counters?.singleOrNull() ?: return
        ServiceCompat.startForeground(
            this,
            NotificationIds.countdownAlarm(timer),
            CountdownNotification.build(
                context = this,
                id = counter,
                durationMs = plan?.targetMs ?: 0L,
                ringing = true,
                addStepMs = plan?.addStepMs ?: DefaultAddStepMs,
                played = true,
            ),
            // specialUse, as the alarm's is: no listed type is a timer going off.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
        foreground = timer
    }

    /**
     * A countdown no longer ringing. Given up, it is still finished, and its quiet notification (posted
     * by the receiver) stays; stopped or extended, it is gone.
     */
    private fun release(container: AppContainer, timer: TimerId) {
        if (!finished(container, timer)) NotificationManagerCompat.from(this).cancel(NotificationIds.countdownAlarm(timer))
    }

    private fun end(container: AppContainer) {
        quiet()
        val last = foreground
        val keep = last != null && finished(container, last)
        ServiceCompat.stopForeground(this, if (keep) ServiceCompat.STOP_FOREGROUND_DETACH else ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = null
        stopSelf()
    }

    private fun finished(container: AppContainer, timer: TimerId): Boolean {
        val counter = container.timers[timer]?.counters?.singleOrNull() ?: return false
        val state = container.engine.states.value[counter] ?: StopwatchState(counter)
        val settings = container.settingsState.value ?: return false
        return settings.countdown(timer).isFinished(state.elapsedMsAt(container.timeSource.elapsedRealtimeMs()))
    }

    override fun onDestroy() {
        quiet()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CountdownRing"
        private const val EXTRA_TIMER = "timer"
        private val VibrationAttributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()

        /**
         * False where Android will not let it start — a foreground service from the background
         * needs the exact alarm this is normally reached by — and the caller rings the old way.
         */
        fun start(context: Context, timer: TimerId): Boolean = try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CountdownRingService::class.java).putExtra(EXTRA_TIMER, timer.value),
            )
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "could not start for ${timer.value}", e)
            false
        }
    }
}
