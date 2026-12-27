package non.finite.time.vortex.notification

import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.DualStopwatch
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.ScreenUse
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.follow
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [s8b] The screen tracker's notification (PLAN §16), driven through a real [DualStopwatch] for the
 * reason [PairNotificationModelTest] gives.
 */
class ScreenNotificationModelTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var tracker: DualStopwatch

    private val inUse = StopwatchId("screen-first")
    private val down = StopwatchId("screen-second")

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        tracker = DualStopwatch(engine, clock, inUse, down)
    }

    private fun model(
        display: DualDisplay = DualDisplay.CURRENT_SEGMENT,
        obscured: Boolean = false,
    ) = screenNotificationModel(
        first = engine.stateOf(inUse),
        second = engine.stateOf(down),
        nowElapsedRt = clock.elapsedRealtimeMs(),
        nowWallMs = clock.wallClockMs(),
        display = display,
        obscured = obscured,
    )

    // [s8j] PLAN §16b.4: the pop-up is for the model that opens a screen-on stretch, and only that one.
    @Test
    fun `the pop-up marks a handover into use, and nothing else`() {
        fun popUpModel() = screenNotificationModel(
            first = engine.stateOf(inUse),
            second = engine.stateOf(down),
            nowElapsedRt = clock.elapsedRealtimeMs(),
            nowWallMs = clock.wallClockMs(),
            display = DualDisplay.CURRENT_SEGMENT,
            popUp = true,
        )

        tracker.follow(ScreenUse.DOWN)
        val down1 = popUpModel()
        assertFalse("tracking just started: nothing ended", (markScreenPopUp(null, down1) as NotificationModel.ScreenRunning).alert)

        clock.advance(60_000)
        tracker.follow(ScreenUse.IN_USE)
        val unlocked = popUpModel()
        assertTrue((markScreenPopUp(down1, unlocked) as NotificationModel.ScreenRunning).alert)

        val hiddenToggled = (unlocked as NotificationModel.ScreenRunning).copy(obscured = true)
        assertFalse("still in use: not an opening", (markScreenPopUp(unlocked, hiddenToggled) as NotificationModel.ScreenRunning).alert)

        clock.advance(10_000)
        tracker.follow(ScreenUse.DOWN)
        assertFalse("going down is not a pop-up", (markScreenPopUp(unlocked, popUpModel()) as NotificationModel.ScreenRunning).alert)
    }

    @Test
    fun `with the setting off, no handover pops up`() {
        tracker.follow(ScreenUse.DOWN)
        val before = model()
        clock.advance(60_000)
        tracker.follow(ScreenUse.IN_USE)
        assertFalse((markScreenPopUp(before, model()) as NotificationModel.ScreenRunning).alert)
    }

    // [s8d] PLAN §16b.2: hidden until stopped, per side.
    @Test
    fun `a hidden tracker keeps the resting side's stretch and carries nothing of the running one`() {
        tracker.follow(ScreenUse.IN_USE)
        clock.advance(60_000)
        tracker.follow(ScreenUse.DOWN)
        clock.advance(10_000)

        val model = model(obscured = true) as NotificationModel.ScreenRunning
        assertEquals(true, model.obscured)
        assertEquals(60_000L, model.restingMs)
        assertEquals(0L, model.originWallMs)
        clock.advance(5_000)
        assertEquals(model, model(obscured = true))
    }

    @Test
    fun `not tracking posts nothing`() {
        assertNull(model())
    }

    @Test
    fun `just started, it says which side and has nothing to say about the other yet`() {
        tracker.follow(ScreenUse.IN_USE)
        clock.advance(4_000)

        val model = model() as NotificationModel.ScreenRunning
        assertEquals(true, model.screenOn)
        assertNull(model.restingMs)
        assertEquals(clock.wallClockMs() - 4_000, model.originWallMs)
    }

    @Test
    fun `after a handover the other side's finished stretch is the text`() {
        tracker.follow(ScreenUse.IN_USE)
        clock.advance(60_000)
        tracker.follow(ScreenUse.DOWN)
        clock.advance(10_000)

        val model = model() as NotificationModel.ScreenRunning
        assertEquals(false, model.screenOn)
        assertEquals(60_000L, model.restingMs)
        assertEquals(clock.wallClockMs() - 10_000, model.originWallMs)
    }

    @Test
    fun `stopping is a reset, and a reset tracker posts nothing`() {
        tracker.follow(ScreenUse.IN_USE)
        clock.advance(5_000)
        tracker.reset()
        assertNull(model())
    }
}
