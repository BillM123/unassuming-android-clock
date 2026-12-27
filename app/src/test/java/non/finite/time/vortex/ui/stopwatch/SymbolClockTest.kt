package non.finite.time.vortex.ui.stopwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The rules from PLAN §11.1, asserted without a device.
 *
 * The interesting ones are about *when* a glyph changes rather than which glyph it is, which is the
 * whole reason the clock takes an injected [Random]: the cadence is testable in milliseconds instead
 * of by watching a phone for a minute.
 */
class SymbolClockTest {

    private val clock = SymbolClock(Random(1))

    @Test
    fun `renders five glyphs in mm ss shape`() {
        val rendered = clock.render(0L)

        assertEquals(5, rendered.length)
        assertEquals(':', rendered[2])
    }

    @Test
    fun `uses capital letters and never digits`() {
        val rendered = clock.render(12_345L)

        assertTrue(rendered, rendered.none { it.isDigit() })
        assertTrue(rendered, rendered.filter { it != ':' }.all { it in 'A'..'Z' })
    }

    @Test
    fun `holds still while the real digits do`() {
        val first = clock.render(10_000L)
        // Same second, half of it gone. The hundredths moved and nothing else did.
        val second = clock.render(10_500L)

        assertEquals(first, second)
    }

    @Test
    fun `changes the seconds glyph once the second changes`() {
        val first = clock.render(10_000L)
        val second = clock.render(11_000L)

        assertNotEquals(first, second)
        // Only the units-of-seconds position moved: 00:10 -> 00:11.
        assertEquals(first.substring(0, 4), second.substring(0, 4))
        assertNotEquals(first[4], second[4])
    }

    @Test
    fun `leaves the minutes glyphs alone for a whole minute`() {
        val start = clock.render(0L)

        for (second in 1..59) {
            val rendered = clock.render(second * 1_000L)
            assertEquals("at ${second}s", start.substring(0, 2), rendered.substring(0, 2))
        }

        assertNotEquals(start.substring(0, 2), clock.render(60_000L).substring(0, 2))
    }

    @Test
    fun `a re-rolled glyph is never the one it replaces`() {
        // The invisible-change case: a glyph redrawn as itself would look like a clock that had
        // stopped, at exactly the moment it is meant to prove it has not. Every second for five
        // minutes is enough attempts that a 1-in-26 collision would show up.
        var previous = clock.render(0L)

        for (second in 1..300) {
            val rendered = clock.render(second * 1_000L)
            assertNotEquals("at ${second}s", previous[4], rendered[4])
            previous = rendered
        }
    }

    @Test
    fun `wraps at the hour instead of growing`() {
        // The whole reason hours are not rendered: a longer string would announce the hour boundary
        // by changing width, however garbled its contents.
        val justUnder = clock.render(3_599_000L)
        val justOver = clock.render(3_601_000L)

        assertEquals(5, justUnder.length)
        assertEquals(5, justOver.length)
    }

    @Test
    fun `an hour later is indistinguishable from the same second`() {
        // 00:30 and 1:00:30 produce the same source, so nothing about the display can betray which
        // one is running.
        assertEquals(sourceFor(30_000L), sourceFor(30_000L + 3_600_000L))
    }

    @Test
    fun `the arrangement comes from the seed, not from the time`() {
        // Which is what makes "fresh glyphs on every app open and every reveal" work: the caller gets
        // a new arrangement by building a new clock, and nothing about the elapsed value pins the
        // glyphs down. If this ever passed by accident the display would be a substitution cipher.
        val one = SymbolClock(Random(1)).render(90_000L)
        val other = SymbolClock(Random(2)).render(90_000L)

        assertNotEquals(one, other)
    }

    @Test
    fun `negative elapsed does not throw`() {
        // Reachable only through a clock going backwards, which §1.1 says cannot happen — but the
        // display has no business crashing if it ever does.
        assertEquals(5, clock.render(-1L).length)
    }
}
