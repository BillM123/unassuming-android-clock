package non.finite.time.vortex.core.model

import java.util.UUID

// [s13] Stage 13, step 1 (PLAN §3 stage 13): what a timer *is*, apart from the engine's counters.

/**
 * Identifies one timer — one thing the user sees, names and puts in the overview list.
 *
 * **Not a [StopwatchId], and deliberately a different type.** A stopwatch id names one of the engine's
 * counters; a timer id names an object that owns one or more of them. The single stopwatch got away
 * with one id for both because its object and its counter coincide, and the pair could not: it is one
 * object over two counters, so it had two counter ids and no id of its own — which is why its settings
 * had to be lone booleans. Two types make passing one where the other belongs a compile error rather
 * than a wrong row, for the same reason `TimeSource` keeps the two clocks apart (PLAN §1.1).
 */
@JvmInline
value class TimerId(val value: String) {
    companion object {
        /**
         * The two timers that exist before the registry does. Their ids are chosen so that
         * [TimerKind.stopwatchIds] gives back exactly the counter ids already written into the
         * session log — `default`, `pair-first`, `pair-second` — so stage 13 rewrites no history.
         */
        val DEFAULT = TimerId("default")
        val PAIR = TimerId("pair")

        /**
         * [s8] The screen tracker (PLAN §16). Fixed rather than random because there is at most one,
         * and the screen driver finds it by this id rather than by searching for its kind.
         */
        val SCREEN = TimerId("screen")

        /** [clock] The clock page (PLAN §18.4.C). An object rather than a timer: it owns no counters. */
        val CLOCK = TimerId("clock")

        /** Stage 9's countdown. Fixed, like the clock, while there is one of each kind. */
        val COUNTDOWN = TimerId("countdown")

        /**
         * A fresh id for a timer the user creates. Random rather than derived from a name, because the
         * id is never shown and must never change: it reaches the session log through the counter ids,
         * and a name is something the user should be free to edit.
         */
        fun random(): TimerId = TimerId(UUID.randomUUID().toString())
    }
}

/**
 * [s8] What the user sees a timer *as* — the overview groups by this, in this order (PLAN §16, §9c.3).
 *
 * Coarser than [TimerKind] on purpose. Code that only cares that a timer is dual asks the family, and
 * then a pair and the screen tracker are the same thing; code where they behave differently asks the
 * exact kind, and an exhaustive `when` makes every new kind a compile error there until it decides.
 */
enum class TimerFamily { SINGLE, DUAL, CLOCK, COUNTDOWN, ALARM } // [clock]

/**
 * What kind of timer this is, which decides how many of the engine's stopwatches it owns.
 *
 * **The names are persisted** (step 2 stores the kind by name), so renaming a constant is a migration,
 * not a refactor. Timer and pomodoro are added when they exist; a new constant costs nothing.
 */
enum class TimerKind(val family: TimerFamily) { // [s8] family
    /** One counter, sharing its timer's id. */
    STOPWATCH(TimerFamily.SINGLE) {
        override fun stopwatchIds(id: TimerId) = listOf(StopwatchId(id.value))
    },

    /** Two counters, first then second — the order `DualStopwatch` takes them in. */
    PAIR(TimerFamily.DUAL) {
        override fun stopwatchIds(id: TimerId) = dualIds(id)
    },

    /**
     * [s8] The screen tracker (PLAN §16): a dual stopwatch the phone drives — first is "in use",
     * second "phone down". At most one, created by its settings switch. Its own kind rather than a
     * pair with a flag, so every place it must differ from a pair is one the compiler points at.
     */
    SCREEN(TimerFamily.DUAL) {
        override fun stopwatchIds(id: TimerId) = dualIds(id)
    },

    /**
     * [clock] The time of day. In the registry because the registry is of the objects the user sees,
     * not only of what measures — so its colour and name ride the same columns a timer's do — and it
     * measures nothing, so it owns no counters and every per-counter setting passes it by.
     */
    CLOCK(TimerFamily.CLOCK) {
        override fun stopwatchIds(id: TimerId) = emptyList<StopwatchId>()
    },

    /**
     * Stage 9. One counter counting *up*, sharing its timer's id: what is left is the duration less
     * that, worked out on read, so the engine never learns it is counting down. Its own family
     * rather than [TimerFamily.SINGLE], because to the user a countdown is not a kind of stopwatch.
     */
    COUNTDOWN(TimerFamily.COUNTDOWN) {
        override fun stopwatchIds(id: TimerId) = listOf(StopwatchId(id.value))
    },

    /**
     * A time of day to ring at (PLAN §18.4.C), its time and days in a table of their own. Measures
     * nothing, like the clock, so it owns no counters.
     */
    ALARM(TimerFamily.ALARM) {
        override fun stopwatchIds(id: TimerId) = emptyList<StopwatchId>()
    };

    /**
     * The engine's stopwatches a timer of this kind owns, **derived from its id rather than stored**.
     *
     * Nothing records which counters belong to which timer, so nothing can disagree about it — the
     * same reasoning that keeps elapsed time derived rather than accumulated (PLAN §1.1). The price is
     * that a timer's id can never change, which costs nothing: it is never shown. Deliberately no
     * reverse (counter id back to timer id) by parsing: the separator is a plain `-`, which UUIDs are
     * full of, so the answer to "whose counter is this" belongs to the registry, not to string surgery.
     */
    abstract fun stopwatchIds(id: TimerId): List<StopwatchId>
}

/** [s8] The dual family's two counters, written once for every kind in it. */
private fun dualIds(id: TimerId) = listOf(
    StopwatchId("${id.value}-first"),
    StopwatchId("${id.value}-second"),
)
