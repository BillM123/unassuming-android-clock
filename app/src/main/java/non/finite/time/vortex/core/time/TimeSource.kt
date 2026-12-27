package non.finite.time.vortex.core.time

import android.os.SystemClock

/**
 * The app's only source of time.
 *
 * Two clocks, with strictly separate jobs:
 *
 *  - [elapsedRealtimeMs] is monotonic, keeps counting through deep sleep, and is unaffected by the
 *    user changing the clock, by NTP corrections or by DST. It is the ONLY thing that may be used to
 *    measure a duration.
 *  - [wallClockMs] is calendar time. It may jump forwards or backwards at any moment. It is used
 *    only to *label* something ("this session happened on Tuesday morning"), never to measure.
 *
 * Everything is routed through this interface rather than calling the platform directly so that the
 * engine can be tested in milliseconds instead of in real seconds.
 */
interface TimeSource {
    fun elapsedRealtimeMs(): Long

    fun wallClockMs(): Long

    /**
     * Approximate wall-clock instant at which the device booted.
     *
     * Used to tell "the process was killed and restarted" (boot instant unchanged, so a stored
     * [elapsedRealtimeMs] is still meaningful) apart from "the device rebooted" (boot instant moved,
     * so any stored [elapsedRealtimeMs] is from a different epoch and is garbage).
     *
     * It drifts slightly whenever the wall clock is adjusted, hence the tolerance at the comparison
     * site rather than an equality check.
     */
    fun bootInstantMs(): Long = wallClockMs() - elapsedRealtimeMs()
}

object SystemTimeSource : TimeSource {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun wallClockMs(): Long = System.currentTimeMillis()
}
