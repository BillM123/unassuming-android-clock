package non.finite.time.vortex.tile

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TileModelTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private val id = StopwatchId.DEFAULT

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
    }

    private fun model(obscured: Boolean = false): TileModel =
        engine.stateOf(id).toTileModel(clock.elapsedRealtimeMs(), obscured = obscured)

    @Test
    fun `an untouched stopwatch is inactive and says nothing`() {
        assertFalse(model().active)
        assertNull(model().time)
    }

    @Test
    fun `running lights the tile and shows the time`() {
        engine.start(id)
        clock.advance(65_000)

        assertTrue(model().active)
        assertEquals("01:05", model().time)
    }

    @Test
    fun `pausing unlights the tile but keeps the value`() {
        engine.start(id)
        clock.advance(65_000)
        engine.pause(id)
        clock.advance(600_000)

        // The tile is a glance surface. Blanking it on pause would lose the one number the user
        // opened the shade to see.
        assertFalse(model().active)
        assertEquals("01:05", model().time)
    }

    @Test
    fun `resetting clears the tile back to nothing`() {
        engine.start(id)
        clock.advance(65_000)
        engine.reset(id)

        assertFalse(model().active)
        assertNull(model().time)
    }

    @Test
    fun `hours appear only once there are any`() {
        engine.start(id)
        clock.advance(3_725_000) // 1h 02m 05s

        assertEquals("1:02:05", model().time)
    }

    @Test
    fun `the time is seconds, not hundredths`() {
        engine.start(id)
        clock.advance(12_340)

        // Two digits changing 100 times a second on a tile is noise, not information.
        assertEquals("00:12", model().time)
    }

    @Test
    fun `an obscured stopwatch shows a static placeholder, not moving glyphs`() {
        engine.start(id)
        clock.advance(12_340)

        // The app's clock re-rolls its symbols every second; the tile does not. Movement belongs
        // only where the user chose to look, and nobody opens the shade to watch a stopwatch
        // (PLAN §11.2).
        assertEquals("??:??", model(obscured = true).time)

        clock.advance(60_000)
        assertEquals("??:??", model(obscured = true).time)
    }

    @Test
    fun `an obscured stopwatch still lights the tile`() {
        engine.start(id)
        clock.advance(1_000)

        // Whether it is running is not the secret — the elapsed time is. A tile that went dark would
        // hide the wrong thing, and the tile's own state is what a toggle is for.
        assertTrue(model(obscured = true).active)
    }

    @Test
    fun `pause reveals the time on the tile too`() {
        engine.start(id)
        clock.advance(12_340)
        engine.pause(id)

        assertEquals("00:12", model(obscured = true).time)
    }

    @Test
    fun `an obscured stopwatch at zero still says nothing`() {
        // "??:??" on an untouched tile would advertise a stopwatch that is not running. Zero is not a
        // secret, it is an absence.
        assertNull(model(obscured = true).time)
    }
}
