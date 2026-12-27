package non.finite.time.vortex.tile

import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.ui.stopwatch.OBSCURED_TIME
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse

/**
 * Everything the Quick Settings tile displays.
 *
 * Deliberately free of Android types — `Tile.STATE_ACTIVE` is an int constant and stays on the far
 * side of the boundary — so the rules below can be asserted without a device. Same arrangement as
 * [non.finite.time.vortex.notification.NotificationModel], for the same reason.
 */
data class TileModel(
    /** Drives the tile's lit/unlit appearance: lit while running, as a toggle should be. */
    val active: Boolean,
    /**
     * The elapsed time, or null when there is none to show.
     *
     * A stopwatch at zero shows no time rather than "00:00" — an unused tile should read as unused,
     * and at a glance a zero is a value like any other.
     *
     * Deliberately says nothing about *where* this goes. The tile has two text slots and which of
     * them a given launcher actually draws is not something this can know; see the renderer.
     */
    val time: String?,
)

/**
 * What the tile should show as of [nowElapsedRt].
 *
 * Seconds resolution, not hundredths: a tile is glanced at, the text is small, and two digits
 * changing a hundred times a second is noise on a surface the user did not open to watch a clock.
 *
 * Unlike the notification, a *paused* stopwatch keeps showing its value here. There is no cost to it
 * — the tile is already drawn — and a tile that forgot the time the moment you paused would be worse
 * than useless for the thing tiles are for, which is a glance without opening anything.
 *
 * [obscured] is stage 7 (PLAN §11): this stopwatch shows symbols rather than its time. The tile gets
 * the *static* `??:??` rather than the app's moving glyphs — the Quick Settings panel is somewhere the
 * user landed on the way to something else, and motion there is an attention magnet with no payoff.
 * Only while running, because pause reveals the time everywhere.
 */
fun StopwatchState.toTileModel(nowElapsedRt: Long, obscured: Boolean = false): TileModel {
    val elapsed = elapsedMsAt(nowElapsedRt)
    return TileModel(
        active = isRunning,
        time = when {
            elapsed <= 0L -> null
            obscured && isRunning -> OBSCURED_TIME
            else -> formatElapsedCoarse(elapsed)
        },
    )
}
