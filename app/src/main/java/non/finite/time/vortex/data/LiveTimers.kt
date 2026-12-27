package non.finite.time.vortex.data

import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind

/**
 * Which of [timers], in the registry's order, are live: have a page, may show in the shade, may ring,
 * and may be what the tile drives. The one statement of that rule, so those cannot disagree.
 *
 * Live is switched on ([isOn]) and, with many timers off, the first such of its kind — except that
 * several alarms, when wanted, are all live.
 */
fun Settings.liveTimers(timers: List<Pair<TimerId, TimerKind>>): Set<TimerId> =
    timers.filter { (id, kind) -> isOn(id, kind) }
        .groupBy({ (_, kind) -> kind }, { (id, _) -> id })
        .flatMapTo(mutableSetOf()) { (kind, ids) ->
            val every = manyTimers || (kind == TimerKind.ALARM && severalAlarms)
            if (every) ids else ids.take(1)
        }

@JvmName("liveRuntimes")
fun Settings.liveTimers(timers: List<TimerRuntime>): Set<TimerId> = liveTimers(timers.map { it.id to it.kind })

/**
 * Whether a timer is switched on: its kind's page and its own switch both. An alarm's own switch is not
 * this one but whether it rings, and the tracker's is screen tracking's.
 */
fun Settings.isOn(id: TimerId, kind: TimerKind): Boolean =
    if (kind == TimerKind.SCREEN) screenTracking else kind.name !in pagesOff && id !in timersOff

/** Whether a kind has a page: while any of its timers is on, and for alarms with none, to make the first. */
fun Settings.isPageOn(kind: TimerKind, timers: List<TimerRuntime>): Boolean = when (kind) {
    TimerKind.SCREEN -> screenTracking
    TimerKind.CLOCK, TimerKind.ALARM -> kind.name !in pagesOff
    else -> timers.any { it.kind == kind && isOn(it.id, kind) }
}
