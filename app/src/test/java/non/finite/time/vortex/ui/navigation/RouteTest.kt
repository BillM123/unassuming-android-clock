package non.finite.time.vortex.ui.navigation

import non.finite.time.vortex.core.model.TimerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {

    // 0 clock, 1-3 stopwatches, 4-5 countdowns, 6 pair
    private val pages = listOf(
        TimerPage.CLOCK to "clock",
        TimerPage.STOPWATCH to "s1", TimerPage.STOPWATCH to "s2", TimerPage.STOPWATCH to "s3",
        TimerPage.COUNTDOWN to "c1", TimerPage.COUNTDOWN to "c2",
        TimerPage.PAIR to "pair",
    ).map { (kind, id) -> PagerPage(kind, TimerId(id)) }

    private fun last(vararg shown: Pair<TimerPage, String>): (TimerPage) -> TimerId? =
        { kind -> shown.toMap()[kind]?.let(::TimerId) }

    @Test
    fun `an icon goes to its kind's timer last shown`() {
        assertEquals(2, dockTarget(TimerPage.STOPWATCH, here = 0, pages, last(TimerPage.STOPWATCH to "s2")))
    }

    @Test
    fun `an icon goes to its kind's first when none was shown, or the one shown is gone`() {
        assertEquals(1, dockTarget(TimerPage.STOPWATCH, here = 0, pages, last()))
        assertEquals(1, dockTarget(TimerPage.STOPWATCH, here = 0, pages, last(TimerPage.STOPWATCH to "deleted")))
    }

    @Test
    fun `the icon of the kind already showing goes to its first`() {
        assertEquals(1, dockTarget(TimerPage.STOPWATCH, here = 3, pages, last(TimerPage.STOPWATCH to "s3")))
    }

    @Test
    fun `no route within a kind, nor where every page between is a stop`() {
        assertNull(routeOrder(from = 1, to = 3, pages, last()))
        assertNull(routeOrder(from = 0, to = 1, pages, last()))
        assertNull(routeOrder(from = 3, to = 4, pages, last()))
    }

    @Test
    fun `a kind crossed gives one page, its last shown, the rest past the target`() {
        val order = routeOrder(from = 0, to = 6, pages, last(TimerPage.STOPWATCH to "s2"))
        assertEquals(listOf(0, 2, 4, 6, 1, 3, 5), order)
    }

    @Test
    fun `going back, the skipped pages are before the target`() {
        val order = routeOrder(from = 6, to = 0, pages, last(TimerPage.STOPWATCH to "s2"))
        assertEquals(listOf(1, 3, 5, 0, 2, 4, 6), order)
    }

    @Test
    fun `the page jumped from keeps its number and every page stays`() {
        for (from in pages.indices) for (to in pages.indices) {
            val order = routeOrder(from, to, pages, last(TimerPage.COUNTDOWN to "c2")) ?: continue
            assertEquals(from, order.indexOf(from))
            assertEquals(pages.indices.toList(), order.sorted())
        }
    }
}
