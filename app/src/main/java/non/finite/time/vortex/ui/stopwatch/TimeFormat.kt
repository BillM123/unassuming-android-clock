package non.finite.time.vortex.ui.stopwatch

import java.util.Locale

/**
 * Formats an elapsed duration for display.
 *
 * Hours appear only once there are any, so the common case stays as short as possible. Hundredths
 * are shown rather than milliseconds: three digits changing at 1000 Hz is noise, and nothing below
 * about 30 ms is perceivable anyway.
 */
fun formatElapsed(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val hundredths = (clamped / 10) % 100
    val seconds = (clamped / 1_000) % 60
    val minutes = (clamped / 60_000) % 60
    val hours = clamped / 3_600_000

    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d.%02d", hours, minutes, seconds, hundredths)
    } else {
        String.format(Locale.ROOT, "%02d:%02d.%02d", minutes, seconds, hundredths)
    }
}

/**
 * What [formatElapsed] has after [formatElapsedCoarse]: the hundredths, as ".07". Out of a table,
 * since a running clock asks every frame.
 */
fun formatHundredths(ms: Long): String = Hundredths[((ms.coerceAtLeast(0L) / 10) % 100).toInt()]

private val Hundredths = Array(100) { String.format(Locale.ROOT, ".%02d", it) }

/** How long [formatElapsed]'s answer is, without making it. Also asked every frame. */
fun elapsedLength(ms: Long): Int {
    var hours = ms.coerceAtLeast(0L) / 3_600_000
    if (hours == 0L) return "00:00.00".length
    var digits = 0
    while (hours > 0) {
        digits++
        hours /= 10
    }
    return digits + ":00:00.00".length
}

/** A countdown's add-time step, as its button says it: "+30s", "+1m", "+10m", or "+1:30" for a custom one. */
fun formatAddStep(ms: Long): String {
    val seconds = ms / 1_000L
    return when {
        seconds < 60L -> "+${seconds}s"
        seconds % 60L == 0L -> "+${seconds / 60L}m"
        else -> "+${seconds / 60L}:${(seconds % 60L).toString().padStart(2, '0')}"
    }
}

/** Same, without the fractional part. Used for laps, where hundredths would be clutter. */
fun formatElapsedCoarse(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val seconds = (clamped / 1_000) % 60
    val minutes = (clamped / 60_000) % 60
    val hours = clamped / 3_600_000

    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
