package non.finite.time.vortex.notification

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.alarm.AlarmRinging
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * An alarm ringing (PLAN §18.4.D step j): the sound, the shaking, and the notification whose
 * full-screen intent is the ring screen. Its own service, not the stopwatch's, because a channel's
 * sound is fixed once made and each alarm has its own: the sound is played here, on the alarm stream,
 * and the channel is silent.
 *
 * It follows [AlarmRinging.ring]: started by a ring, stopped when there is none, by whichever of the
 * screen, the notification and giving up ended it.
 */
class AlarmRingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var giveUp: Job? = null
    private var rising: Job? = null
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
        // The app's, never the container's: this rings on a phone still locked after a reboot too.
        val ringing = (application as StopwatchApp).alarmRinging
        val ring = ringing.ring.value
        // In the foreground first, whatever follows: a service started this way that has not within
        // five seconds is killed.
        startForegroundCompat(ring)
        if (ring == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.coroutineContext[Job]?.children?.forEach { it.cancel() }
        scope.launch {
            ringing.ring.map { it?.atWallMs to it?.silenced }.distinctUntilChanged().collect {
                val now = ringing.ring.value
                when {
                    now == null -> stopSelf()
                    now.silenced -> quiet()
                    else -> loud(now)
                }
            }
        }
        scope.launch {
            ringing.toSums.collect { amount ->
                pulled = 1f - (1f - AtSumsLevel) * amount
                applyVolume()
            }
        }
        return START_NOT_STICKY
    }

    /** Where rising has got to, 1 once risen or not rising. */
    private var risen = 1f

    /** Lowered while the screen is pulled towards the sums. */
    private var pulled = 1f

    private fun applyVolume() {
        val volume = risen * pulled
        player?.let { runCatching { it.setVolume(volume, volume) } }
    }

    private fun loud(ring: AlarmRinging.Ring) {
        val ringing = (application as StopwatchApp).alarmRinging
        startForegroundCompat(ring)
        quiet()
        // Rising, it starts quiet before it starts at all: turned down a moment after, it blipped loud.
        risen = if (ring.risingVolume) RiseFloor else 1f
        player = AlarmPlayer.start(this, ring.ringtone?.let(Uri::parse), risen * pulled)
        if (ring.risingVolume) rise(player)
        if (ring.vibrate) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0), VibrationAttributes)
        }
        // Given up after "ring for", as Stop would end it: a phone left ringing in an empty room is the
        // case this is for.
        giveUp?.cancel()
        if (ring.ringForMs > 0) giveUp = scope.launch {
            delay(ring.ringForMs)
            if (ringing.ring.value?.atWallMs != ring.atWallMs) return@launch
            // At least the set time, then the track to its end: it stops looping and is let finish.
            // Bounded by what is left of it, so a player let go meanwhile (a volume key) cannot hold
            // the ring up for ever.
            val playing = player?.takeIf { ring.finishTrack && it.isPlaying }
            if (playing != null) {
                val ended = CompletableDeferred<Unit>()
                playing.setOnCompletionListener { ended.complete(Unit) }
                playing.isLooping = false
                withTimeoutOrNull((playing.duration - playing.currentPosition).coerceAtLeast(0) + TrackEndSlackMs) { ended.await() }
                if (ringing.ring.value?.atWallMs != ring.atWallMs) return@launch
            }
            // Rang to no one: snoozed and said so, as a stock clock does, for whoever comes back.
            ringing.giveUp()
        }
    }

    /**
     * From near silence to the alarm volume over [RiseMs]. Squared rather than straight: loudness is
     * heard by ratio, so a straight ramp sounded loud almost at once and then hardly changed. A player
     * scales its stream's volume, so the top is the alarm volume the phone is set to, never past it.
     */
    private fun rise(player: MediaPlayer?) {
        player ?: return
        rising = scope.launch {
            val from = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - from) / RiseMs.toFloat()).coerceIn(0f, 1f)
                risen = RiseFloor + (1f - RiseFloor) * t * t
                applyVolume()
                if (t >= 1f) break
                delay(RiseStepMs)
            }
        }
    }

    private fun quiet() {
        rising?.cancel()
        rising = null
        AlarmPlayer.stop(player)
        player = null
        vibrator.cancel()
    }

    private fun startForegroundCompat(ring: AlarmRinging.Ring?) {
        ServiceCompat.startForeground(
            this,
            AlarmRingNotification.ID,
            AlarmRingNotification.build(this, ring),
            // specialUse, as the stopwatch's service is: no listed type is an alarm going off.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }

    override fun onDestroy() {
        quiet()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val RiseMs = 30_000L
        const val TrackEndSlackMs = 2_000L
        const val RiseStepMs = 200L
        /** Where it starts: low enough to wake gently, not so low as to be nothing at all. */
        const val RiseFloor = 0.05f
        /** The sound with the screen up at the sums: there, but quiet enough to think over. */
        const val AtSumsLevel = 0.2f
        val VibrationAttributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()
    }
}
