package non.finite.time.vortex.alarm

import android.content.Context
import android.util.Log
import non.finite.time.vortex.core.model.dueAt
import non.finite.time.vortex.core.model.nextRing
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.AlarmSnapshot
import non.finite.time.vortex.notification.MissedAlarmNotification
import java.time.ZoneId

/**
 * The alarm clock of a phone **still locked after a reboot** (PLAN §18.4.D): the database and the
 * settings are unreadable until the first unlock, so it rings from the [AlarmSnapshot] alone, arming
 * what [AlarmClockScheduler] would and through the same [AlarmClockArm]. It holds every alarm's
 * schedule, not only the next ring, so a phone rebooted on Friday night and left locked till Sunday
 * still rings on Saturday too. The unlock hands over to [AlarmClockScheduler], which re-arms over this.
 *
 * Main thread, as the receivers that drive it are.
 */
class LockedAlarmClock(
    private val context: Context,
    private val snapshot: AlarmSnapshot,
    private val timeSource: TimeSource,
) {
    /** The last ring that fired, so one delivered a hair early is not armed again for its minute. */
    private var firedAt = Long.MIN_VALUE

    /** At the locked start: a ring missed while the phone was off is said first, then the next armed. */
    fun start() {
        reportMissed()
        arm()
    }

    fun arm() {
        val contents = snapshot.readWithSnoozes()
        val ring = contents?.let {
            nextRing(it.entries.map { entry -> entry.alarm }, maxOf(timeSource.wallClockMs(), firedAt), ZoneId.systemDefault())
        }
        AlarmClockArm.arm(context, ring)
        snapshot.setArmedRing(ring?.atWallMs, ring?.ids.orEmpty())
        Log.i(TAG, "locked: armed for ${ring?.atWallMs}")
    }

    /** Its alarm fired: the ring, from the snapshot, then the next one armed. */
    fun ring(atWallMs: Long, ringing: AlarmRinging) {
        val contents = snapshot.readWithSnoozes()
        val due = contents?.let { dueAt(it.entries.map { entry -> entry.alarm }, atWallMs, ZoneId.systemDefault()) }.orEmpty()
        Log.i(TAG, "locked: ring for $atWallMs: $due")
        if (contents != null && due.isNotEmpty()) ringing.start(AlarmRinging.Ring.of(due, atWallMs, contents))
        firedAt = maxOf(firedAt, atWallMs)
        arm()
    }

    /** As [AlarmClockScheduler] says it, from the snapshot's names. */
    private fun reportMissed() {
        val (atWallMs, ids) = snapshot.armedRing() ?: return
        if (atWallMs > timeSource.wallClockMs() - MissGraceMs) return
        val names = snapshot.read()?.entries.orEmpty().associate { it.alarm.id to it.name }
        MissedAlarmNotification.post(context, ids.map { names[it] }, atWallMs)
        snapshot.setArmedRing(null, emptyList())
    }

    private companion object {
        const val TAG = "AlarmClock"
    }
}
