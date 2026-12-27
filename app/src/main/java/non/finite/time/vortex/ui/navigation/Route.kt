package non.finite.time.vortex.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import non.finite.time.vortex.core.model.TimerId

/**
 * A dock jump that crosses other kinds' timers: while it runs the pager holds the pages in [order],
 * where between [from] and [to] there is only one page per kind, so the slide is as long as the
 * marker's move along the dock and a run of stopwatches is never drawn just to be crossed. Every index
 * is into the full page list.
 *
 * [keep] Every page is still in [order], the skipped ones just past [to]: a page missing from the
 * pager's list is thrown away and built again afterwards (PLAN §19).
 *
 * The pager finds its page again by key when its list changes, so nothing jumps — but only once it
 * has measured; until then its page number still counts in the old list, which [measured] (and, on
 * the way back, the pager's `landing`) covers.
 */
internal class Route(val order: List<Int>, val from: Int, val to: Int) {
    var measured by mutableStateOf(false)
    /** Over once the slide is; a swipe that interrupted it may still be settling after. */
    var sliding by mutableStateOf(true)
}

/**
 * Where [kind]'s dock icon goes from the page at [here]: to its timer last shown, else its first; from
 * a page of its own kind, to the first — a tab bar's tap-again-for-the-start.
 */
internal fun dockTarget(kind: TimerPage, here: Int, pages: List<PagerPage>, lastShown: (TimerPage) -> TimerId?): Int =
    if (pages[here].kind == kind) pages.indexOfFirst { it.kind == kind } else kindStop(kind, pages, lastShown)

/** The one page that stands for [kind] when it is entered or crossed from another. */
private fun kindStop(kind: TimerPage, pages: List<PagerPage>, lastShown: (TimerPage) -> TimerId?): Int {
    val last = lastShown(kind)
    return pages.indexOfFirst { it.timer == last }.takeIf { it >= 0 }
        ?: pages.indexOfFirst { it.kind == kind }
}

/**
 * The [Route.order] for a jump between two pages, or null if the slide would skip nothing. The page it
 * starts from keeps its number either way.
 */
internal fun routeOrder(from: Int, to: Int, pages: List<PagerPage>, lastShown: (TimerPage) -> TimerId?): List<Int>? {
    if (pages[from].kind == pages[to].kind) return null
    val low = minOf(from, to)
    val high = maxOf(from, to)
    val kinds = pages.map { it.kind }.distinct()
    val crossed = kinds.subList(kinds.indexOf(pages[low].kind) + 1, kinds.indexOf(pages[high].kind))
    val stops = listOf(low) + crossed.map { kindStop(it, pages, lastShown) } + high
    val skipped = (low..high) - stops.toSet()
    if (skipped.isEmpty()) return null
    val middle = if (from < to) stops + skipped else skipped + stops
    return (0 until low) + middle + (high + 1 until pages.size)
}
