package non.finite.time.vortex.notification

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.content.ContextCompat
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Asks for the service, from whichever controller decided there should be a notification.
 *
 * Shared rather than duplicated per kind: the API-31 restriction below applies identically to every
 * caller, and the reasoning about why it should be unreachable is the kind that rots if there are two
 * copies of it.
 */
internal fun startStopwatchService(context: Context) {
    val intent = Intent(context, StopwatchService::class.java)
    try {
        ContextCompat.startForegroundService(context, intent)
    } catch (e: IllegalStateException) {
        // From API 31 a foreground service may not be started while the app is in the background,
        // with a list of exemptions: a button in the app or on a notification is one, and so is boot.
        // A press on the tile with the app closed may not be, and has not been checked on a phone.
        //
        // Caught rather than allowed to crash because the cost of being wrong is a dead notification,
        // not a dead stopwatch: §1.1 means the measurement is unaffected either way. Caught as
        // IllegalStateException, which ForegroundServiceStartNotAllowedException extends, because
        // naming the API 31 class directly risks resolution failures on older devices.
        Log.w("StopwatchService", "Foreground service start refused; notification will be missing", e)
    }
}

/**
 * Keeps the stopwatch notification on screen, and keeps the process alive enough to do so.
 *
 * It owns no timekeeping state whatsoever — it observes the engine and renders. That is what lets
 * stage 8 promote it to always-on by changing *when* it runs rather than what it is, and it is why a
 * process kill costs the notification but never the measurement (PLAN §5.1).
 *
 * The foreground service, not [android.app.Notification.FLAG_ONGOING_EVENT], is what makes the
 * notification persist: `setOngoing` is a display hint and does nothing to stop the process being
 * reclaimed.
 */
class StopwatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // FIRST, and synchronously. A service started with startForegroundService that has not called
        // startForeground within five seconds is killed with ForegroundServiceDidNotStartInTimeException
        // — a crash, not a warning. Nothing may be awaited before this line.
        // Null models here mean the database has not been read back yet — a controller does not start
        // the service when there is genuinely nothing to show, so the placeholder is the sticky-restart
        // path rather than a common one. Any timer can be the reason the service was asked for, so the
        // slot goes to whichever has something to say, by [holderOf]'s rule.
        val slots = currentSlots()
        val holding = holderOf(slots)
        if (holding != null) {
            render(slots, holding)
        } else {
            val id = foregroundId ?: PlaceholderId
            startForegroundCompat(id, StopwatchNotification.placeholder(this))
            foregroundId = id
        }

        // onStartCommand runs again every time the controller asks for the service while it is
        // already up. One observer is enough; a second would post the same notification twice.
        if (observer == null) observer = scope.launch { observe() }

        // Come back after a process kill. There is no state to hand back in an intent — it all comes
        // from the database — so a null intent on redelivery is fine.
        return START_STICKY
    }

    /**
     * Re-renders whenever the controller says something has changed, and never otherwise. Nothing
     * here ticks.
     *
     * The controller's flow has already collapsed everything the notification does not draw — laps,
     * above all — and a *running* stopwatch produces the same model forever, which is precisely why
     * the digits can count up without this ever running again.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observe() {
        // Every timer's notification, as timers come and go (stage 13 step 3c).
        container().surfaces.flatMapLatest { surfaces ->
            val parts = surfaces.values.mapNotNull { s -> s.notification?.let { n -> n.model.map { Slot(s.runtime, it) } } }
            if (parts.isEmpty()) flowOf(emptyList()) else combine(parts) { it.toList() }
        }.collect { slots ->
            val holding = holderOf(slots)
            if (holding == null) {
                // Over, or hidden by the user. Either way there should be no notification, and a
                // foreground service exists only to hold one up. STOP_FOREGROUND_REMOVE because a
                // lingering dead notification is worse than none.
                val manager = NotificationManagerCompat.from(this)
                slots.forEach { manager.cancel(it.ownId) }
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                foregroundId = null
                holder = null
                stopSelf()
                return@collect
            }
            render(slots, holding)
        }
    }

    /** The id the foreground notification is posted under: its holder's own, or the placeholder's. */
    private var foregroundId: Int? = null

    /** The timer holding the slot. **Sticky**: it keeps it until it has nothing to show. */
    private var holder: TimerId? = null

    /**
     * Who holds the slot: the current holder while it has something to show, so a timer started later
     * appears beside it rather than displacing it. Then by kind — stopwatch, countdown, pair, tracker,
     * so the tracker, which runs all day, rarely sits there — and within a kind the one started last.
     */
    private fun holderOf(slots: List<Slot>): Slot? {
        val showing = slots.filter { it.model != null }
        return showing.firstOrNull { it.timer.id == holder } ?: showing.minWithOrNull(
            compareBy<Slot> { KindOrder.indexOf(it.timer.kind) }
                .thenByDescending { slot ->
                    slot.timer.counters.maxOf { container().engine.stateOf(it).startedAtElapsedRt ?: Long.MIN_VALUE }
                }
                .thenBy { it.timer.id.value },
        )
    }

    /**
     * Posts the slot's holder as the foreground notification **under its own id**, and every other
     * timer with something to say under its own.
     *
     * So a handover leaves the new holder's notification where it already is, and only the timer that
     * stopped leaves the shade, animated. The slot used to keep one id whatever it showed, which made a
     * handover two things at once: the top notification rewritten in place with the other timer, and
     * that timer's own notification animating away. `startForeground` under a new id does not take the
     * old notification with it, so the old one is cancelled here when its timer has gone quiet.
     */
    private fun render(slots: List<Slot>, holding: Slot) {
        val manager = NotificationManagerCompat.from(this)
        val previous = foregroundId
        // Through startForeground rather than notify, so the first post and every update are one path
        // and need no POST_NOTIFICATIONS check here. Denied, the service still runs, unseen.
        startForegroundCompat(holding.ownId, build(holding))
        foregroundId = holding.ownId
        holder = holding.timer.id
        if (previous != null && previous != holding.ownId && slots.none { it.ownId == previous && it.model != null }) {
            manager.cancel(previous)
        }
        slots.forEach { slot ->
            when {
                slot === holding -> Unit
                slot.model == null -> manager.cancel(slot.ownId)
                else -> post(slot.ownId, build(slot))
            }
        }
    }

    private fun currentSlots(): List<Slot> = container().surfaces.value.values.mapNotNull { s ->
        s.notification?.let { Slot(s.runtime, it.currentModel()) }
    }

    /** One timer's notification: whose it is, what it says, and the id it posts under. */
    private class Slot(val timer: TimerRuntime, val model: NotificationModel?) {
        val ownId = NotificationIds.ongoing(timer.id)
        /** The counter its buttons name: a pair's first member, which the pair's actions resolve. */
        val stopwatchId: StopwatchId = timer.counters.first()
    }

    /**
     * [s8j] The last model the pop-up fired for. **By identity**: `combine` hands the same instance
     * back each time another kind's change re-runs the collector, and each of those re-posts must stay
     * silent; a new stretch is a new instance from the controller's flow.
     */
    private var poppedUpFor: NotificationModel? = null

    /** [s8j] Builds a slot's notification, letting a marked tracker model alert on its first post only. */
    private fun build(slot: Slot): android.app.Notification {
        val model = slot.model!!
        val alert = model is NotificationModel.ScreenRunning && model.alert && model !== poppedUpFor
        if (alert) poppedUpFor = model
        return StopwatchNotification.build(this, model, slot.stopwatchId, alert)
    }

    /** Posts a notification that is not the slot's. */
    private fun post(id: Int, notification: android.app.Notification) {
        val manager = NotificationManagerCompat.from(this)
        // Checked rather than caught: below API 33 this is always true, and above it a denied
        // permission means the post is dropped by the platform anyway. Asking first keeps the
        // no-permission case quiet instead of routing it through an exception.
        if (manager.areNotificationsEnabled()) {
            try {
                manager.notify(id, notification)
            } catch (e: SecurityException) {
                // areNotificationsEnabled can disagree with the permission state on some OEM builds.
                android.util.Log.w("StopwatchService", "Second notification refused", e)
            }
        }
    }

    private fun container() = (application as StopwatchApp).container

    private fun startForegroundCompat(id: Int, notification: android.app.Notification) {
        ServiceCompat.startForeground(
            this,
            id,
            notification,
            // From API 34 the type passed here must match one declared in the manifest, and the app
            // must hold its permission. Nothing in the official list describes timekeeping, so
            // specialUse is the honest choice (PLAN §5.2). Below 34 the argument is ignored.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }

    override fun onDestroy() {
        scope.cancel()
        observer = null
        super.onDestroy()
    }

    private companion object {
        /** Before anything is known: the built-in stopwatch's id, which its own post then takes over. */
        val PlaceholderId = StopwatchNotification.ID

        val KindOrder = listOf(TimerKind.STOPWATCH, TimerKind.COUNTDOWN, TimerKind.PAIR, TimerKind.SCREEN)
    }
}
