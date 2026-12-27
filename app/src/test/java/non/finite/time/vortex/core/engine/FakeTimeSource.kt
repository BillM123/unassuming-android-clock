package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.time.TimeSource

/**
 * A clock the tests drive by hand. This is the entire reason [TimeSource] exists as an interface:
 * without it, testing "run for three minutes, pause, resume" means actually waiting three minutes.
 */
class FakeTimeSource(
    var elapsedRealtime: Long = 0L,
    var wallClock: Long = 1_700_000_000_000L,
) : TimeSource {
    override fun elapsedRealtimeMs(): Long = elapsedRealtime

    override fun wallClockMs(): Long = wallClock

    /** Advances both clocks together, as real time normally does. */
    fun advance(ms: Long) {
        elapsedRealtime += ms
        wallClock += ms
    }

    /** Moves the wall clock only, as a user editing the date or an NTP correction would. */
    fun skewWallClock(ms: Long) {
        wallClock += ms
    }

    /** Simulates a reboot: the monotonic clock restarts, the wall clock does not. */
    fun reboot(downtimeMs: Long = 60_000L) {
        wallClock += downtimeMs
        elapsedRealtime = 0L
    }
}
