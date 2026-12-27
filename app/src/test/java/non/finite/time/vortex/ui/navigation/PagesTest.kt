package non.finite.time.vortex.ui.navigation

import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.Timers
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.ringingAlarms
import org.junit.Assert.assertEquals
import org.junit.Test

class PagesTest {

    private val late = TimerId("late")
    private val early = TimerId("early")
    private val registry = Timers(StopwatchEngine(FakeTimeSource()), FakeTimeSource())
        .apply { reconcile(listOf(late to TimerKind.ALARM, early to TimerKind.ALARM)) }.all.value
    private val alarms = listOf(Alarm(late, 9, 0, setAtWallMs = 0), Alarm(early, 7, 0, setAtWallMs = 0))

    private fun alarmPages(settings: Settings) =
        pagerPages(listOf(TimerPage.ALARM), registry, settings).map { it.timer }

    @Test
    fun `the one alarm with a page is the one that rings, sorted or not`() {
        for (sort in listOf(false, true)) {
            val settings = Settings(alarms = alarms, sortAlarms = sort)
            assertEquals(listOf(late), alarmPages(settings))
            assertEquals(alarmPages(settings), settings.ringingAlarms.map { it.id })
        }
    }

    @Test
    fun `with many timers, sorting orders the alarms' pages by time`() {
        assertEquals(listOf(late, early), alarmPages(Settings(alarms = alarms, manyTimers = true)))
        assertEquals(listOf(early, late), alarmPages(Settings(alarms = alarms, manyTimers = true, sortAlarms = true)))
    }

    private val clock = PagerPage(TimerPage.CLOCK, TimerId("clock"))
    private fun alarm(id: String) = PagerPage(TimerPage.ALARM, TimerId(id))

    @Test
    fun `the page last shown is shown while it is there`() {
        assertEquals(alarm("b"), pageToShow(alarm("b"), listOf(clock, alarm("a"), alarm("b"))))
    }

    @Test
    fun `a page that went away gives way to its kind's first`() {
        assertEquals(alarm("a"), pageToShow(alarm("gone"), listOf(clock, alarm("a"), alarm("b"))))
    }

    @Test
    fun `with none of its kind left, the first page of all`() {
        assertEquals(clock, pageToShow(PagerPage(TimerPage.PAIR, TimerId("gone")), listOf(clock, alarm("a"))))
    }

    @Test
    fun `a timer switched off still has a page to come back to`() {
        assertEquals(alarm("late"), pageOf(late, pages = listOf(clock), registry))
        assertEquals(null, pageOf(TimerId("unknown"), pages = listOf(clock), registry))
    }
}
