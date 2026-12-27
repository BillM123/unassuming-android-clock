package non.finite.time.vortex.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.core.engine.SessionSource
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.goalsFor
import non.finite.time.vortex.data.db.SessionDao
import non.finite.time.vortex.data.db.SessionEntity
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/**
 * Fills the session log with plausible history so statistics have something to display before the
 * app has been used for weeks.
 *
 * Debug builds only — this file lives in `src/debug/`, so it is not compiled into a release APK, and
 * the receiver is declared in `src/debug/AndroidManifest.xml`.
 *
 * ```bash
 * # six weeks of history (the default)
 * adb shell am broadcast -a non.finite.time.vortex.SEED \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 *
 * # a specific span
 * adb shell am broadcast -a non.finite.time.vortex.SEED --ei days 90 \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 *
 * # wipe history, leaving live stopwatch state alone
 * adb shell am broadcast -a non.finite.time.vortex.CLEAR \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 * ```
 *
 * The explicit `-n` component is required: since Android 8 a manifest-declared receiver does not get
 * implicit broadcasts, so an action-only `am broadcast` silently does nothing.
 *
 * ### Goals
 *
 * Stage 5's alarms and alerts are built before the UI that sets a goal (PLAN §13.9 step 6), so
 * without this there is no way to put one on the device and watch it fire. Two forms, because two
 * different things want testing:
 *
 * ```bash
 * # targets at fixed elapsed times — 30s, 1m, 1m30
 * adb shell am broadcast -a non.finite.time.vortex.GOAL --eia at 30,60,90 \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 *
 * # a target 20 seconds ahead of wherever this stopwatch has got to
 * adb shell am broadcast -a non.finite.time.vortex.GOAL --ei in 20 \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 *
 * # another stopwatch, and clearing
 * adb shell am broadcast -a non.finite.time.vortex.GOAL --es id pair-first --ei in 20 \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 * adb shell am broadcast -a non.finite.time.vortex.GOAL_CLEAR \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 * ```
 *
 * `at` is what a goal *is* — a target elapsed time, not a moment — and it is the form that reaches
 * the interesting edge: a target below where the run has already got to is reached immediately, with
 * no alert possible, and is still logged as reached (§13.9b). `in` is the convenient one, since
 * watching an alert arrive otherwise means knowing the current elapsed time and doing the sum.
 *
 * **This writes goals the way the UI eventually will** — through `SettingsRepository` — so unlike the
 * seeding above it is not a back door, and it stays honest about §13.4: nothing here marks anything
 * reached, because there is no such mark.
 *
 * What is armed is visible without any logging of ours:
 *
 * ```bash
 * adb shell dumpsys alarm | grep -A3 non.finite.time.vortex
 * ```
 *
 * ### Alarms
 *
 * Built before their page, as goals were. `days` is optional — without it the alarm rings once:
 *
 * ```bash
 * adb shell am broadcast -a non.finite.time.vortex.ALARM --es at 07:30 --es days MON,TUE,FRI \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver
 * adb shell am broadcast -a non.finite.time.vortex.ALARM --ei in 2 \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver              # on the minute, 2 or more ahead
 * adb shell am broadcast -a non.finite.time.vortex.ALARM_CLEAR \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver              # every alarm
 * adb shell am broadcast -a non.finite.time.vortex.ALARM_CLEAR --es id <timer id> \
 *     -n non.finite.time.vortex/.debug.SampleDataReceiver              # one, as logged when made
 * ```
 */
class SampleDataReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as StopwatchApp).container

        // onReceive must return promptly and the work is on a database. goAsync() keeps the process
        // alive until finish() is called, which a plain coroutine launch would not.
        val pending = goAsync()
        container.scope.launch {
            try {
                when (intent.action) {
                    ACTION_SEED -> {
                        val days = intent.getIntExtra(EXTRA_DAYS, DEFAULT_DAYS)
                        val rows = seed(container.repository.sessions, days)
                        Log.i(TAG, "seeded $rows segments across $days days")
                    }

                    ACTION_CLEAR -> {
                        val rows = container.repository.sessions.deleteAll()
                        // "Wipe history" has to mean all of it. A goal reach left behind would
                        // outlive the segment that produced it and point at a run with no rows.
                        val reaches = container.repository.goalReaches.deleteAll()
                        Log.i(TAG, "cleared $rows segments, $reaches goal reaches")
                    }

                    ACTION_GOAL -> {
                        val id = stopwatchId(intent)
                        // Seconds on the command line, milliseconds everywhere else. A goal in
                        // milliseconds is unreadable to type and unreadable to check afterwards.
                        val at = (intent.getIntArrayExtra(EXTRA_AT) ?: IntArray(0))
                            .map { it * 1000L }
                        val ahead = intent.getIntExtra(EXTRA_IN, 0)
                            .takeIf { it > 0 }
                            ?.let { container.engine.elapsedMs(id) + it * 1000L }

                        val targets = at + listOfNotNull(ahead)
                        if (targets.isEmpty()) {
                            Log.w(TAG, "GOAL wants --eia at <seconds,…> or --ei in <seconds>")
                        } else {
                            targets.forEach { container.settings.addGoal(goalTimer(id), it) } // [s13b]
                            Log.i(TAG, "goals on ${id.value}: ${targets.joinToString()} ms")
                        }
                    }

                    ACTION_GOAL_CLEAR -> {
                        val id = stopwatchId(intent)
                        // One at a time, because that is the only removal the repository offers —
                        // and it should stay that way: a clear-all exists for no gesture a user can
                        // make, and adding one to production code for a debug convenience is how
                        // production code grows affordances nothing asked for.
                        val existing = container.settingsState.value?.goalsFor(id)?.targetsMs
                            ?: emptyList()
                        existing.forEach { container.settings.removeGoal(goalTimer(id), it) } // [s13b]
                        Log.i(TAG, "cleared ${existing.size} goals on ${id.value}")
                    }

                    ACTION_ALARM -> {
                        val now = container.timeSource.wallClockMs()
                        val time = intent.getStringExtra(EXTRA_AT)?.let(LocalTime::parse)
                            ?: intent.getIntExtra(EXTRA_IN, 0).takeIf { it > 0 }?.let { minutes ->
                                // The first whole minute at least that far ahead: alarms ring on the minute.
                                Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime()
                                    .plusMinutes(minutes.toLong()).plusSeconds(59).truncatedTo(ChronoUnit.MINUTES)
                            }
                        val days = intent.getStringExtra(EXTRA_DAYS)
                            ?.split(',')
                            ?.map { day -> DayOfWeek.entries.first { it.name.startsWith(day.trim().uppercase()) } }
                            ?.toSet()
                            ?: emptySet()
                        if (time == null) {
                            Log.w(TAG, "ALARM wants --es at HH:mm or --ei in <minutes>")
                        } else {
                            val id = container.alarms.add(time.hour, time.minute, days)
                            Log.i(TAG, "alarm ${id?.value} at $time on ${days.ifEmpty { "once" }}")
                        }
                    }

                    ACTION_ALARM_CLEAR -> {
                        // One, by --es id, or every alarm without it.
                        val only = intent.getStringExtra(EXTRA_ID)
                        val alarms = container.settingsState.value?.alarms.orEmpty().filter { only == null || it.id.value == only }
                        alarms.forEach { container.deleteTimer(it.id) }
                        Log.i(TAG, "deleted ${alarms.size} alarms")
                    }

                    else -> Log.w(TAG, "unknown action ${intent.action}")
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** Defaults to the one stopwatch the UI shows; the pair's ids are `pair-first`/`pair-second`. */
    private fun stopwatchId(intent: Intent): StopwatchId =
        StopwatchId(intent.getStringExtra(EXTRA_ID) ?: StopwatchId.DEFAULT.value)

    /**
     * [s13b] The timer a goal is written to. Goals belong to stopwatch timers, whose single counter
     * shares the timer's id — so this is the same string, retyped. Aimed at a pair member it names a
     * timer that does not exist, and the goal is stored against nothing and never read: pairs carry
     * no goals (PLAN §13.10).
     */
    private fun goalTimer(id: StopwatchId): TimerId = TimerId(id.value)

    private companion object {
        const val TAG = "SampleData"
        const val ACTION_SEED = "non.finite.time.vortex.SEED"
        const val ACTION_CLEAR = "non.finite.time.vortex.CLEAR"
        const val ACTION_GOAL = "non.finite.time.vortex.GOAL"
        const val ACTION_GOAL_CLEAR = "non.finite.time.vortex.GOAL_CLEAR"
        const val ACTION_ALARM = "non.finite.time.vortex.ALARM"
        const val ACTION_ALARM_CLEAR = "non.finite.time.vortex.ALARM_CLEAR"
        const val EXTRA_DAYS = "days"
        const val EXTRA_ID = "id"
        const val EXTRA_AT = "at"
        const val EXTRA_IN = "in"
        const val DEFAULT_DAYS = 42

        const val DAY_MS = 24L * 60 * 60 * 1000
        const val MINUTE_MS = 60L * 1000
        const val HOUR_MS = 60 * MINUTE_MS

        /**
         * Synthetic runs start far above any real counter, which begins at 0 and increments once per
         * reset. Keeps seeded history from colliding with runs the user actually records.
         */
        const val SYNTHETIC_RUN_ID_BASE = 1_000_000L

        /** Fixed so repeated seeds produce the same history and a stats screen can be compared. */
        const val RNG_SEED = 20260831L
    }

    /**
     * Writes completed segments directly, bypassing the engine.
     *
     * Legitimate here and nowhere else: these runs never happened, so there is no monotonic
     * measurement to derive them from. [SessionEntity.durationMs] is filled in as if it had been
     * measured, which is what makes the rows indistinguishable from real ones to every query.
     */
    private suspend fun seed(dao: SessionDao, days: Int): Int {
        val rng = Random(RNG_SEED)
        val now = System.currentTimeMillis()
        var runId = SYNTHETIC_RUN_ID_BASE
        var inserted = 0

        for (daysAgo in days downTo 1) {
            val dayStart = now - daysAgo * DAY_MS

            repeat(rng.nextInt(0, 4)) {
                // Somewhere in the waking part of the day, so grouping by hour looks like a person.
                var cursor = dayStart + rng.nextLong(8, 22) * HOUR_MS

                repeat(rng.nextInt(1, 4)) {
                    val duration = rng.nextLong(5, 75) * MINUTE_MS
                    dao.insert(
                        SessionEntity(
                            stopwatchId = StopwatchId.DEFAULT.value,
                            runId = runId,
                            categoryId = null,
                            source = SessionSource.MANUAL.name,
                            startedAtWallMs = cursor,
                            endedAtWallMs = cursor + duration,
                            durationMs = duration,
                            // Sample history is a single stopwatch, so it belongs to no pair.
                            pairSessionId = null,
                        ),
                    )
                    inserted++
                    // The gap is the pause between segments of one run.
                    cursor += duration + rng.nextLong(1, 16) * MINUTE_MS
                }
                runId++
            }
        }
        return inserted
    }
}
