package non.finite.time.vortex.data

import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTimersTest {

    private val timers = listOf(
        "s1" to TimerKind.STOPWATCH, "s2" to TimerKind.STOPWATCH, "a1" to TimerKind.ALARM,
        "a2" to TimerKind.ALARM, "screen" to TimerKind.SCREEN, "clock" to TimerKind.CLOCK,
    ).map { (id, kind) -> TimerId(id) to kind }

    private fun live(settings: Settings) = settings.liveTimers(timers).map { it.value }.toSet()

    @Test
    fun `with many timers every one switched on is live`() {
        assertEquals(setOf("s1", "s2", "a1", "a2", "clock"), live(Settings(manyTimers = true)))
        assertEquals(
            setOf("s2", "a1", "a2", "clock"),
            live(Settings(manyTimers = true, timersOff = setOf(TimerId("s1")))),
        )
    }

    @Test
    fun `without, the first of each kind that is on is`() {
        assertEquals(setOf("s1", "a1", "clock"), live(Settings()))
        assertEquals(setOf("s2", "a1", "clock"), live(Settings(timersOff = setOf(TimerId("s1")))))
    }

    @Test
    fun `several alarms are all live, and only alarms`() {
        assertEquals(setOf("s1", "a1", "a2", "clock"), live(Settings(severalAlarms = true)))
    }

    @Test
    fun `nothing on a page switched off is live, and the tracker's switch is its own`() {
        assertEquals(
            setOf("a1", "screen", "clock"),
            live(Settings(pagesOff = setOf("STOPWATCH", "SCREEN"), screenTracking = true)),
        )
    }
}
