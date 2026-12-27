package non.finite.time.vortex.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.graphics.vector.ImageVector
import non.finite.time.vortex.R
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.engine.Timers
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.isPageOn
import non.finite.time.vortex.data.liveTimers
import non.finite.time.vortex.ui.alarm.NoAlarm
import non.finite.time.vortex.ui.overview.alarmSortKey

/**
 * [s8] Which timer page is showing. [dock] Declared in the order the pages sit side by side (PLAN
 * §18.2), which is the order the dock will show them in.
 */
// Named as the kinds are, which is what lets the stored order and switches name pages by kind.
// [clock] Clock first by default, as in a stock clock app. EGG is never listed: it is what is left
// when every page is off.
internal enum class TimerPage { CLOCK, ALARM, STOPWATCH, COUNTDOWN, PAIR, SCREEN, EGG }

/** Every listable page, in the stored order, then any the order does not mention in their own. */
internal fun orderedPages(stored: List<String>): List<TimerPage> {
    val listable = TimerPage.entries - TimerPage.EGG
    val named = stored.mapNotNull { name -> listable.firstOrNull { it.name == name } }
    return named + (listable - named.toSet())
}

internal fun TimerPage.isOn(settings: Settings, registry: List<TimerRuntime>): Boolean =
    this == TimerPage.EGG || settings.isPageOn(TimerKind.valueOf(name), registry)

/** One page of the pager: a timer, and which kind's page draws it. */
internal data class PagerPage(val kind: TimerPage, val timer: TimerId)

/**
 * A page per timer: the kinds in [kinds]' order, each kind's timers in the registry's (stage 13 step
 * 4b). A kind the registry somehow has none of still gets its built-in's page.
 */
internal fun pagerPages(kinds: List<TimerPage>, registry: List<TimerRuntime>, settings: Settings): List<PagerPage> {
    val live = settings.liveTimers(registry)
    // Many timers off and several alarms on: the alarms' one page is the list of them.
    val alarmList = !settings.manyTimers && settings.severalAlarms
    fun byTime(alarms: List<TimerRuntime>) =
        alarms.sortedBy { alarm -> alarmSortKey(settings.alarms.firstOrNull { it.id == alarm.id }) }
    return kinds.flatMap { kind ->
        // No row, so the default scheme and no name.
        if (kind == TimerPage.EGG) return@flatMap listOf(PagerPage(kind, TimerId("egg")))
        if (kind == TimerPage.ALARM && alarmList) return@flatMap listOf(PagerPage(kind, AlarmList))
        val ofKind = registry.filter { it.kind.name == kind.name }
        // Alarms have no built-in: with none, the page that makes the first.
        if (ofKind.isEmpty() && kind == TimerPage.ALARM) return@flatMap listOf(PagerPage(kind, NoAlarm))
        if (ofKind.isEmpty()) return@flatMap listOf(PagerPage(kind, Timers.BuiltIns.first { it.second.name == kind.name }.first))
        val shown = ofKind.filter { it.id in live }
            // Stable: alarms for the same minute keep the user's order.
            .let { if (kind == TimerPage.ALARM && settings.sortAlarms) byTime(it) else it }
        shown.map { PagerPage(kind, it.id) }
    }
}

/** The alarms' small list (PLAN §18.4.D). No row, so the default scheme and no name, as the egg's. */
internal val AlarmList = TimerId("alarm-list")

/** The page to show when [last] was the last one shown: itself while it is there, else its kind's first. */
internal fun pageToShow(last: PagerPage, pages: List<PagerPage>): PagerPage =
    pages.firstOrNull { it.timer == last.timer }
        ?: pages.firstOrNull { it.kind == last.kind }
        ?: pages.first()

/** The page of the timer [id], one switched off included; null for a timer there is not. */
internal fun pageOf(id: TimerId, pages: List<PagerPage>, registry: List<TimerRuntime>): PagerPage? =
    pages.firstOrNull { it.timer == id }
        ?: registry.firstOrNull { it.id == id }?.let { PagerPage(TimerPage.valueOf(it.kind.name), id) }

/** [dock] What the dock shows for each page. Placeholder icons, open to change. */
internal val TimerPage.icon: ImageVector
    get() = when (this) {
        TimerPage.CLOCK -> Icons.Filled.Schedule
        TimerPage.ALARM -> Icons.Filled.Alarm
        TimerPage.STOPWATCH -> Icons.Filled.Timer
        TimerPage.COUNTDOWN -> Icons.Filled.HourglassEmpty
        TimerPage.PAIR -> Icons.Filled.Timelapse
        TimerPage.SCREEN -> Icons.Filled.Smartphone
        TimerPage.EGG -> Icons.Filled.Face
    }

/** What a page is called, wherever its kind is named: the dock, Settings, an unnamed timer. */
@get:StringRes
internal val TimerPage.labelRes: Int
    get() = when (this) {
        TimerPage.CLOCK -> R.string.page_clock
        TimerPage.ALARM -> R.string.page_alarm
        TimerPage.STOPWATCH -> R.string.page_stopwatch
        TimerPage.COUNTDOWN -> R.string.page_countdown
        TimerPage.PAIR -> R.string.page_pair
        TimerPage.SCREEN -> R.string.page_screen
        TimerPage.EGG -> R.string.page_egg
    }
