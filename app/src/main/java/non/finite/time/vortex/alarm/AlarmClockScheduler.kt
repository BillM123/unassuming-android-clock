package non.finite.time.vortex.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import non.finite.time.vortex.core.model.AlarmRing
import non.finite.time.vortex.core.model.DefaultAlarmNoticeMs
import non.finite.time.vortex.core.model.nextRing
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.AlarmSnapshot
import non.finite.time.vortex.data.ringingAlarms
import non.finite.time.vortex.notification.MissedAlarmNotification
import non.finite.time.vortex.notification.NextAlarmNotification
import kotlinx.coroutines.flow.first
import non.finite.time.vortex.notification.openAppIntent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Arms the alarm clock: **only the soonest ring of all the alarms**, worked out again whenever they
 * change or time moves under them. One armed instant rather than one per alarm, because it is what
 * the status bar's alarm icon and the lock screen's "next alarm" show, and the system keeps one
 * `setAlarmClock` per app in mind for that.
 *
 * Wall time rather than [GoalScheduler]'s monotonic instants: an alarm is a time of day (PLAN
 * §18.4.C). Derived state like the goal alarm — never the record of anything. A reboot clears it and
 * the process starting again arms it afresh; a time or zone change is a nudge from [AlarmClockReceiver].
 *
 * Granting the exact-alarm permission on 31–32 is not watched for, unlike the goals': it is granted
 * in the system's settings, and coming back from them is [onAppOpened].
 */
class AlarmClockScheduler(
    private val context: Context,
    private val settings: StateFlow<Settings?>,
    private val timeSource: TimeSource,
    private val snapshot: AlarmSnapshot,
) {
    private val nudges = MutableStateFlow(0)

    /**
     * The last ring that fired. The next is looked for after it, so a ring delivered a hair early is
     * not armed again for the same minute.
     */
    private val firedAt = MutableStateFlow(Long.MIN_VALUE)

    val next: Flow<AlarmRing?> = combine(
        settings.filterNotNull().map { it.ringingAlarms }.distinctUntilChanged(),
        firedAt,
        nudges,
    ) { alarms, fired, _ ->
        nextRing(alarms, maxOf(timeSource.wallClockMs(), fired), ZoneId.systemDefault())
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            reportMissed()
            // Written down as it is armed, and so moved on as each rings: what is left behind in the
            // past when the app next starts is a ring that never came.
            next.collect { ring ->
                apply(ring)
                snapshot.setArmedRing(ring?.atWallMs, ring?.ids.orEmpty())
                notice(ring)
            }
        }
        // What a phone locked after a reboot would ring from, kept as it changes — a name or colour as
        // well as a time, since the ring shows them.
        scope.launch {
            settings.filterNotNull().map(AlarmSnapshot::contentsOf).distinctUntilChanged().collect(snapshot::write)
        }
    }

    /**
     * A ring armed for a moment now past, still written down: it never came, because the phone was off
     * then — alarms do not survive a power-off. Said once, then crossed out. [MissGraceMs] leaves room
     * for the process to have been started by that very ring, arriving now.
     */
    private suspend fun reportMissed() {
        val (atWallMs, ids) = snapshot.armedRing() ?: return
        if (atWallMs > timeSource.wallClockMs() - MissGraceMs) return
        val names = settings.filterNotNull().first().let { loaded -> ids.map { loaded.names[it] } }
        Log.i(TAG, "missed the ring at $atWallMs: $ids")
        MissedAlarmNotification.post(context, names, atWallMs)
        snapshot.setArmedRing(null, emptyList())
    }

    private var noticed: Pair<AlarmRing?, Long>? = null

    /**
     * The next-alarm notice, only within the ringing alarms' `Alarm.noticeMs` of the ring — the longest,
     * when several ring together. Every nudge passes through here, so it posts only on a change, which
     * is what keeps a swiped-away notice away.
     */
    private fun notice(ring: AlarmRing?) {
        val current = settings.value ?: return
        val windowMs = ring?.let { r -> current.alarms.filter { it.id in r.ids }.maxOfOrNull { it.noticeMs } }
            ?: DefaultAlarmNoticeMs
        val due = ring?.takeIf { it.atWallMs - timeSource.wallClockMs() <= windowMs }
        // The window as well as the ring: a shortened one has to take a notice already up away.
        val key = due to windowMs
        if (noticed != key) {
            NextAlarmNotification.show(context, due, current)
            noticed = key
        }
        NoticeWake.arm(context, ring?.takeIf { due == null }?.let { it.atWallMs - windowMs })
    }

    /** The notice's window opened; see [NoticeWake]. */
    fun onNoticeDue() {
        nudges.value++
    }

    fun onFired(atWallMs: Long) {
        firedAt.value = maxOf(firedAt.value, atWallMs)
    }

    /** The clock or the zone changed, which can move which ring comes next and when. */
    fun onTimeChanged() {
        nudges.value++
    }

    fun onAppOpened() {
        nudges.value++
    }

    private fun apply(ring: AlarmRing?) = AlarmClockArm.arm(context, ring)

    private companion object {
        const val TAG = "AlarmClock"
    }
}

/** How long past its time a ring still written down counts as missed, not as arriving now. */
internal const val MissGraceMs = 2 * 60_000L

/**
 * A wake-up for the moment the next-alarm notice is due. Not a waking one: nobody reads the shade of
 * a sleeping phone, so the screen coming on is soon enough. A window rather than plain `set`, which
 * may defer by most of the time left — for a ring days away, past the ring itself.
 */
private object NoticeWake {
    private val RequestCode = "alarm-notice".hashCode()
    private const val WindowMs = 10 * 60_000L

    fun arm(context: Context, atWallMs: Long?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, AlarmClockReceiver::class.java).setAction(AlarmClockReceiver.ACTION_NOTICE)
        if (atWallMs == null) {
            PendingIntent.getBroadcast(context, RequestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                ?.let(alarmManager::cancel)
            return
        }
        val operation = PendingIntent.getBroadcast(context, RequestCode, intent, PendingIntent.FLAG_IMMUTABLE)
        alarmManager.setWindow(AlarmManager.RTC, atWallMs, WindowMs, operation)
    }
}

/**
 * The one alarm the alarm clock keeps armed, set or taken away. Shared by [AlarmClockScheduler] and
 * [LockedAlarmClock], so the two arm **the same alarm** — one pending intent — and the unlocked one,
 * starting after an unlock, replaces what the locked one armed rather than ringing beside it.
 */
internal object AlarmClockArm {
    private const val TAG = "AlarmClock"
    private val RequestCode = "alarm-clock".hashCode()

    fun arm(context: Context, ring: AlarmRing?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        if (ring == null) {
            PendingIntent.getBroadcast(
                context, RequestCode, ringIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
            )?.let(alarmManager::cancel)
            return
        }
        val operation = PendingIntent.getBroadcast(
            context,
            RequestCode,
            ringIntent(context).putExtra(AlarmClockReceiver.EXTRA_AT_WALL_MS, ring.atWallMs),
            // UPDATE_CURRENT for GoalScheduler's reason: equality ignores extras, and the instant is one.
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // No cancel first: `set…` replaces an alarm with an equal PendingIntent, as GoalScheduler's.
        // GoalScheduler's ladder: unrestricted below 31, revocable on 31–32, granted for good from 33.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                // The show intent is what tapping the next alarm in the shade or lock screen opens.
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(ring.atWallMs, openAppIntent(context)), operation)
                Log.i(TAG, "armed for ${ring.atWallMs} (${ring.ids.size} alarm(s))")
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "alarm clock refused after canScheduleExactAlarms() said yes", e)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ring.atWallMs, operation)
        Log.w(TAG, "armed inexactly for ${ring.atWallMs}: no exact-alarm permission")
    }

    private fun ringIntent(context: Context) =
        Intent(context, AlarmClockReceiver::class.java).setAction(AlarmClockReceiver.ACTION_RING)
}
