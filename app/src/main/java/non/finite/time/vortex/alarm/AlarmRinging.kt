package non.finite.time.vortex.alarm

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.clamped
import non.finite.time.vortex.core.model.drawFrom
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.AlarmSnapshot
import non.finite.time.vortex.notification.AlarmRingService
import non.finite.time.vortex.notification.MissedAlarmNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.ZoneId

/**
 * The alarm ringing now, if one is: the one thing the ring's service, its screen and its notification
 * buttons all read, so stopping it from any of them stops it in all three. In memory only — a ring
 * outlives nothing, and the service holding it up is what keeps the process alive while it lasts.
 */
class AlarmRinging(
    private val context: Context,
    private val timeSource: TimeSource,
    /** Where the count of rings snoozed with nobody there is kept, see [giveUp]. */
    private val snapshot: AlarmSnapshot,
    /**
     * Where a snooze is kept: the database once unlocked, the [AlarmSnapshot] before — this rings on a
     * phone still locked after a reboot, with the database unreadable.
     */
    private val onSnooze: (ids: List<TimerId>, untilWallMs: Long) -> Unit,
) {
    /**
     * [ids] the alarm ringing: one, drawn from those set for this minute. **Carries all its screen, sound and
     * notification need**, rather than their looking it up, so it rings the same from the settings
     * and from a locked phone's [AlarmSnapshot]. [silenced]: a volume key was pressed.
     */
    data class Ring(
        val ids: List<TimerId>,
        val atWallMs: Long,
        val name: String?,
        val colour: Int?,
        val look: String?,
        val background: String?,
        val effect: String?,
        /** A sound's URI, or null for the default alarm sound. */
        val ringtone: String?,
        val vibrate: Boolean,
        /** When it gives up; 0 never. */
        val ringForMs: Long,
        val pureBackground: Boolean,
        /** How long Snooze waits. */
        val snoozeMs: Long,
        /** Starts quiet and rises, rather than at the alarm volume. */
        val risingVolume: Boolean,
        /** At [ringForMs], a track still playing plays to its end before the ring gives up. */
        val finishTrack: Boolean,
        /** The sums asked before it stops; null asks none. */
        val math: AlarmMath? = null,
        /** A photo background's light or dark is the photo's, rather than the phone's. */
        val coloursFromPhoto: Boolean = true,
        val silenced: Boolean = false,
    ) {
        companion object {
            /**
             * The alarms [due] at one minute, as the ring of the one drawn from them ([drawFrom], PLAN
             * §21), whole and as set: nothing of the others merges in. Its [ids] are that one alone, so a
             * snooze brings back the same alarm. One missing from [contents] rings with every default,
             * shaking included — a silent phone being the worse mistake.
             */
            fun of(due: List<TimerId>, atWallMs: Long, contents: AlarmSnapshot.Contents, zone: ZoneId = ZoneId.systemDefault()): Ring {
                val drawn = drawFrom(contents.entries.map { it.alarm }, due, atWallMs, zone)
                val entry = contents.entries.firstOrNull { it.alarm.id == drawn }
                val alarm = entry?.alarm
                return Ring(
                    ids = listOfNotNull(drawn),
                    atWallMs = atWallMs,
                    name = entry?.name,
                    colour = entry?.colour,
                    look = alarm?.ringLook,
                    background = alarm?.background,
                    effect = alarm?.effect,
                    ringtone = alarm?.ringtone,
                    vibrate = alarm?.vibrate ?: true,
                    ringForMs = contents.ringForMs,
                    pureBackground = contents.pureBackground,
                    snoozeMs = contents.snoozeMs,
                    risingVolume = contents.risingVolume,
                    finishTrack = contents.finishTrack,
                    math = alarm?.math?.takeIf { it.on && contents.annoyingAlarms }?.clamped(),
                    coloursFromPhoto = contents.photoColours.onRing(),
                )
            }
        }
    }

    private val _ring = MutableStateFlow<Ring?>(null)
    val ring: StateFlow<Ring?> = _ring.asStateFlow()

    private val _toSums = MutableStateFlow(0f)

    /**
     * How far the screen is pulled towards a ring's sums, 0 down to 1 at them: the sound falls with
     * it, as a preview's does with its pull, so the sums can be thought about.
     */
    val toSums: StateFlow<Float> = _toSums.asStateFlow()

    fun pulledToSums(amount: Float) {
        _toSums.value = amount.coerceIn(0f, 1f)
    }

    /** A new ring replaces one still going: the later alarm is the one to answer. */
    fun start(ring: Ring) {
        if (ring.ids.isEmpty()) return
        _toSums.value = 0f
        _ring.value = ring
        ContextCompat.startForegroundService(context, Intent(context, AlarmRingService::class.java))
    }

    /** The sound and the shaking stop; the ring stays, to be stopped or snoozed. */
    fun silence() = _ring.update { it?.copy(silenced = true) }

    /** Someone answered: the run of snoozes it took with nobody there starts over. */
    fun stop() {
        _ring.value?.let { snapshot.setAutoSnoozes(it.ids, 0) }
        _ring.value = null
    }

    fun snooze() {
        val ring = _ring.value ?: return
        _ring.value = null
        snapshot.setAutoSnoozes(ring.ids, 0)
        onSnooze(ring.ids, timeSource.wallClockMs() + ring.snoozeMs)
    }

    /**
     * It rang out with nobody answering: **snoozed, as if someone had**, and said so — up to
     * [AutoSnoozeLimit] times in a row, so a phone left at home does not ring all day. The notice
     * names when it rings again, or, at the last, only that it was missed.
     */
    fun giveUp() {
        val ring = _ring.value ?: return
        _ring.value = null
        val count = snapshot.autoSnoozes(ring.ids)
        if (count < AutoSnoozeLimit) {
            val again = timeSource.wallClockMs() + ring.snoozeMs
            snapshot.setAutoSnoozes(ring.ids, count + 1)
            onSnooze(ring.ids, again)
            MissedAlarmNotification.post(context, listOf(ring.name), ring.atWallMs, againAtWallMs = again)
        } else {
            snapshot.setAutoSnoozes(ring.ids, 0)
            MissedAlarmNotification.post(context, listOf(ring.name), ring.atWallMs)
        }
    }

    companion object {
        const val AutoSnoozeLimit = 3
    }
}
