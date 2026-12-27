package non.finite.time.vortex.ui.stopwatch

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {

    @Test
    fun `zero`() {
        assertEquals("00:00.00", formatElapsed(0))
    }

    @Test
    fun `hundredths truncate rather than round`() {
        assertEquals("00:00.99", formatElapsed(999))
        assertEquals("00:01.00", formatElapsed(1_000))
    }

    @Test
    fun `minutes and seconds`() {
        assertEquals("01:05.25", formatElapsed(65_250))
    }

    @Test
    fun `hours only appear once there are any`() {
        assertEquals("59:59.99", formatElapsed(3_599_999))
        assertEquals("1:00:00.00", formatElapsed(3_600_000))
    }

    @Test
    fun `negative input is clamped rather than formatted as nonsense`() {
        assertEquals("00:00.00", formatElapsed(-5))
    }

    @Test
    fun `coarse format drops the fraction`() {
        assertEquals("01:05", formatElapsedCoarse(65_250))
        assertEquals("2:03:04", formatElapsedCoarse(7_384_000))
    }

    // The running clock asks for the hundredths and the length every frame, from shortcuts. Each has
    // to agree with the full format it stands in for.
    private val sampled = listOf(-5L, 0, 9, 10, 990, 999, 59_990, 3_599_999, 3_600_000, 7_384_070, 36_000_000, 360_000_000_000)

    @Test
    fun `the hundredths are what the full format has after the coarse one`() {
        sampled.forEach { ms -> assertEquals("$ms", formatElapsed(ms), formatElapsedCoarse(ms) + formatHundredths(ms)) }
    }

    @Test
    fun `the length is the full format's, without making it`() {
        sampled.forEach { ms -> assertEquals("$ms", formatElapsed(ms).length, elapsedLength(ms)) }
    }

    @Test
    fun `an add-time step reads as seconds, whole minutes, or minutes and seconds`() {
        assertEquals("+30s", formatAddStep(30_000))
        assertEquals("+5m", formatAddStep(300_000))
        assertEquals("+1:30", formatAddStep(90_000))
        assertEquals("+90m", formatAddStep(5_400_000))
    }
}
