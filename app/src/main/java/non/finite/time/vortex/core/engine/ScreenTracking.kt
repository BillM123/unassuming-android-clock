package non.finite.time.vortex.core.engine

// [s8b] Stage 8, step 2 (PLAN §16): what the screen's state means for the screen tracker. Pure — the
// broadcasts and the system reads that feed it live in `screen/`, which is the only part that knows
// Android exists.

/** Which side of the screen tracker a moment belongs to. */
enum class ScreenUse(
    val source: SessionSource,
    /** [s8i] The same side, for a stretch rebuilt after the fact rather than seen live. */
    val rebuiltSource: SessionSource,
) {
    /** The phone is being used: the tracker's first member. */
    IN_USE(SessionSource.SCREEN_ON, SessionSource.SCREEN_ON_REBUILT),

    /** The phone is down: the tracker's second member. */
    DOWN(SessionSource.SCREEN_OFF, SessionSource.SCREEN_OFF_REBUILT),
}

/**
 * What the screen's state *right now* means, for getting in step rather than waiting for an event.
 *
 * **Unlocked is the default meaning of "in use"** (PLAN §3 stage 8): a lit lock screen is someone
 * glancing at the time, not using the phone. [litCounts] is the setting that says otherwise, for the
 * user who wants exactly those glances counted. Off is off either way.
 */
fun screenUse(interactive: Boolean, locked: Boolean, litCounts: Boolean): ScreenUse =
    if (interactive && (litCounts || !locked)) ScreenUse.IN_USE else ScreenUse.DOWN

/** The broadcasts the tracker listens to, without Android's `Intent` attached. */
enum class ScreenEvent { SCREEN_ON, USER_PRESENT, SCREEN_OFF }

/**
 * What an event means, or null for one that changes nothing.
 *
 * A lit screen means nothing unless [litCounts]: the unlock that may follow is the event that counts.
 * With [litCounts], the unlock arrives while already in use and changes nothing either — the tracker's
 * `start` is idempotent, which is why it was written as "this member" rather than "swap" (§12.8).
 */
fun ScreenEvent.use(litCounts: Boolean): ScreenUse? = when (this) {
    ScreenEvent.SCREEN_ON -> if (litCounts) ScreenUse.IN_USE else null
    ScreenEvent.USER_PRESENT -> ScreenUse.IN_USE
    ScreenEvent.SCREEN_OFF -> ScreenUse.DOWN
}

/**
 * Hands the tracker's baton to whichever side [use] names, logging the stretch with its screen
 * source. Idempotent: following the side that already holds the baton does nothing.
 */
fun DualStopwatch.follow(use: ScreenUse) {
    start(if (use == ScreenUse.IN_USE) first else second, use.source)
}

/** [s8i] A screen event as Android recorded it, at a wall-clock instant. */
data class RecordedScreenEvent(val atWallMs: Long, val event: ScreenEvent)

/** [s8i] A stretch of one side, from one wall-clock instant to another. */
data class ScreenPeriod(val use: ScreenUse, val fromWallMs: Long, val toWallMs: Long)

/**
 * [s8i] What the tracker would have recorded over a gap, had it been alive (PLAN §16b.3).
 *
 * **The live rule, replayed**: each recorded event goes through [ScreenEvent.use] exactly as the
 * driver's broadcasts do, so a rebuilt gap cannot disagree with what the tracker would have seen —
 * including [litCounts]. It starts from [heldAtStart], the side that held the baton when the gap
 * opened, which is known: it is the side whose stretch the gap interrupted. That is what spares this
 * from reconstructing "was the screen lit, was it locked" from nothing.
 *
 * Events outside the gap are ignored, consecutive stretches of one side are one stretch (a repeated
 * event is not a handover, as live), and an empty stretch is dropped.
 */
fun rebuildScreenPeriods(
    heldAtStart: ScreenUse,
    fromWallMs: Long,
    toWallMs: Long,
    events: List<RecordedScreenEvent>,
    litCounts: Boolean,
): List<ScreenPeriod> {
    val periods = mutableListOf<ScreenPeriod>()
    var side = heldAtStart
    var since = fromWallMs
    events
        .filter { it.atWallMs in fromWallMs..toWallMs }
        .sortedBy { it.atWallMs }
        .forEach { recorded ->
            val use = recorded.event.use(litCounts) ?: return@forEach
            if (use == side) return@forEach
            if (recorded.atWallMs > since) periods += ScreenPeriod(side, since, recorded.atWallMs)
            side = use
            since = recorded.atWallMs
        }
    if (toWallMs > since) periods += ScreenPeriod(side, since, toWallMs)
    return periods
}
