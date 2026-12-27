package non.finite.time.vortex.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import non.finite.time.vortex.R
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.liveTimers
import non.finite.time.vortex.data.usesSymbolClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The Quick Settings tile: a stopwatch you can start from the pull-down shade, or from the lockscreen.
 *
 * **Open, and parameterised by [stopwatchId], on purpose.** A tile is bound by manifest component and
 * there is no API for spawning several from one declaration, so stage 6's per-category stopwatches
 * mean one `<service>` entry and one trivial subclass each. Hardcoding [StopwatchId.DEFAULT] here
 * would be the same mistake as making the engine a singleton (PLAN §1.2), for the same money.
 *
 * Holds no timekeeping state. Like the notification service, it reads the engine and renders.
 */
open class StopwatchTileService : TileService() {

    /**
     * The first live stopwatch, read afresh each time, so deleting or switching off the one it drove
     * moves it to the next rather than leaving it driving a stopwatch the app no longer shows. The same
     * one the stopwatch page shows with many timers off; null when there is none.
     */
    protected open val stopwatchId: StopwatchId?
        get() {
            val container = (application as StopwatchApp).container
            val all = container.timers.all.value
            val live = (container.settingsState.value ?: Settings()).liveTimers(all)
            return all.firstOrNull { it.kind == TimerKind.STOPWATCH && it.id in live }
                .let { it as? TimerRuntime.Stopwatch }
                ?.counter
        }

    private var scope: CoroutineScope? = null

    /**
     * Called when the shade opens (and on a few other occasions the system decides).
     *
     * This is the only window in which the tile exists as far as the system is concerned — outside it
     * the service is unbound and `getQsTile()` returns nothing useful. Which is exactly why the
     * once-a-second refresh below is not a tick loop in the sense §1.1 forbids: it cannot run while
     * nobody is looking at it, because there is nothing to run in.
     */
    override fun onStartListening() {
        super.onStartListening()
        render()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }

        scope.launch {
            // Opening the shade can cold-start the process purely to bind this tile, and reading
            // state back out of Room is asynchronous — so the render above may well have just drawn
            // an engine that has not been filled in yet. Waiting here means the first *correct* frame
            // lands as soon as there is one, instead of up to a second later.
            (application as StopwatchApp).container.repository.restored.first { it }
            // And for the registry and the settings, which say which stopwatch it is (stopwatchId).
            (application as StopwatchApp).container.timers.read.first { it }
            (application as StopwatchApp).container.settingsState.filterNotNull().first()

            while (isActive) {
                render()
                delay(nextRedrawDelayMs())
            }
        }
    }

    /**
     * The shade closed. Cancelling here is the entire safety property of the loop above — miss it and
     * the app has precisely the background counter the architecture exists to avoid.
     */
    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // Through the engine, like every other surface, so a tile press is logged identically to a
        // press on the screen (§1.3). No unlockAndRun: starting a stopwatch discloses nothing, and
        // being able to do it without unlocking is the point of having a tile.
        //
        // Through the restore gate: opening the shade can cold-start the process, and a toggle on the
        // still-empty engine would start a fresh stopwatch for the restore to overwrite. And after the
        // registry's and the settings' first read, before which a stopwatch deleted or switched off
        // would still be the one toggled.
        val container = (application as StopwatchApp).container
        container.scope.launch(Dispatchers.Main) {
            container.timers.read.first { it }
            container.settingsState.filterNotNull().first()
            container.repository.whenRestored {
                stopwatchId?.let(engine()::toggle)
                render()
            }
        }
    }

    private fun render() {
        // Null between unbind and rebind, and the system is entitled to call into a service whose tile
        // it has already taken away.
        val tile = qsTile ?: return
        val container = (application as StopwatchApp).container
        val stopwatchId = stopwatchId
        if (stopwatchId == null) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = getString(R.string.tile_label)
            tile.updateTile()
            return
        }
        // Read fresh on every draw rather than cached here, so the tile picks up the setting being
        // toggled in the app underneath the open shade, and so the tile and the notification are
        // reading the same value rather than each keeping its own idea of it. Not read yet means
        // obscured — see AppContainer.settingsState and the same call in NotificationController.
        val obscured = container.settingsState.value?.usesSymbolClock(stopwatchId) ?: true

        val model = container.engine.stateOf(stopwatchId)
            .toTileModel(container.timeSource.elapsedRealtimeMs(), obscured = obscured)

        tile.state = if (model.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

        // The time goes in the *label*, not the subtitle.
        //
        // Subtitles are API 29+ (four releases above minSdk), and more to the point a skinned Quick
        // Settings panel is free to ignore them — MIUI, on the dev phone, appears to do exactly that:
        // the first version of this put the time in the subtitle and no time was ever visible. The
        // label is the one slot every launcher draws, so the number lives there and the fixed word
        // "Stopwatch" gives way to it. Nothing is lost: whether it is running is already said by the
        // tile being lit, which is what a toggle tile's state is *for*.
        tile.label = model.time ?: getString(R.string.tile_label)
        // Nothing is drawn until this is called; mutating the Tile alone changes nothing on screen.
        tile.updateTile()
    }

    /**
     * How long until the second on the tile actually changes.
     *
     * A flat second is simpler and slightly wrong. The loop's phase is set by whenever the shade
     * happened to open, so the tile's second flips up to a second later than the real one — while the
     * notification, drawn by the system chronometer, flips exactly on the boundary, and the two are
     * then visibly out of step. Sleeping to the *next boundary* phase-locks them.
     *
     * Recomputed from the true elapsed time on every iteration rather than accumulated, so a late
     * wake shortens the next sleep instead of drifting. [BOUNDARY_MARGIN_MS] because `delay` is not
     * exact and waking a millisecond early would redraw the same second, sleep 1 ms, and redraw again.
     *
     * A paused stopwatch has nothing to count towards, and its remainder is frozen at whatever it
     * stopped on — phase-locking to that would poll at some arbitrary faster rate for no change on
     * screen. It gets the flat second.
     */
    private fun nextRedrawDelayMs(): Long {
        val container = (application as StopwatchApp).container
        val state = container.engine.stateOf(stopwatchId ?: return 1_000L)
        if (!state.isRunning) return 1_000L

        val elapsed = state.elapsedMsAt(container.timeSource.elapsedRealtimeMs())
        return 1_000L - (elapsed % 1_000L) + BOUNDARY_MARGIN_MS
    }

    private fun engine() = (application as StopwatchApp).container.engine

    private companion object {
        /** Enough to land after the boundary rather than a hair before it, too little to see. */
        const val BOUNDARY_MARGIN_MS = 15L
    }
}
