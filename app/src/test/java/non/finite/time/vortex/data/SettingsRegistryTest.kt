package non.finite.time.vortex.data

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.TimerId // [colour]
import non.finite.time.vortex.data.db.AlarmEntity
import non.finite.time.vortex.data.db.GoalEntity
import non.finite.time.vortex.data.db.TimerEntity
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [s13b] Stage 13 step 2b: per-timer settings read from the registry, and the one-time copy out of
 * DataStore. Both are pure, which is why they can be tested here and the Room half cannot.
 */
class SettingsRegistryTest {

    private fun timer(
        id: String,
        kind: String,
        symbolClock: Boolean = false,
        keepAwake: Boolean = false,
        resetMode: Boolean = false,
        notification: Boolean = true, // [flip2]
        colour: Int? = null, // [colour]
        customColour: Int? = null, // [picker]
        enabled: Boolean = true,
    ) = TimerEntity(
        id, kind, name = null, position = 0, createdAtWallMs = 0, symbolClock, keepAwake, resetMode,
        notification = notification,
        colour = colour,
        customColour = customColour,
        enabled = enabled,
    )

    private val builtIns = setOf("default", "pair")

    // ---- Reading: rows -> Settings ----

    @Test
    fun `a stopwatch timer's flags reach its counter`() {
        val settings = Settings().withTimers(
            listOf(timer("default", "STOPWATCH", symbolClock = true, keepAwake = true)),
            emptyList(),
        )
        assertTrue(settings.usesSymbolClock(StopwatchId.DEFAULT))
        assertTrue(settings.keepsAwake(StopwatchId.DEFAULT))
    }

    @Test
    fun `alarms come in the registry's order, and only those it still lists`() {
        fun row(id: String, days: Int) = AlarmEntity(id, 7, 30, days, enabled = true, setAtWallMs = 5, ringtone = null, snoozedUntilWallMs = null)
        val settings = Settings().withTimers(
            listOf(timer("b", "ALARM"), timer("default", "STOPWATCH"), timer("a", "ALARM")),
            emptyList(),
            // "gone" was deleted: its settings stay, but the registry no longer lists it.
            listOf(row("a", 0), row("gone", 0), row("b", 0b1000001)),
        )
        assertEquals(listOf(TimerId("b"), TimerId("a")), settings.alarms.map { it.id })
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY), settings.alarms.first().days)
        assertEquals(emptySet<DayOfWeek>(), settings.alarms.last().days)
    }

    @Test
    fun `only alarms with a page ring`() {
        val alarms = listOf("a", "b").map { Alarm(TimerId(it), 7, 0, setAtWallMs = 0) }
        val ids = { settings: Settings -> settings.ringingAlarms.map { it.id.value } }
        assertEquals(listOf("a"), ids(Settings(alarms = alarms)))
        assertEquals(listOf("a", "b"), ids(Settings(alarms = alarms, severalAlarms = true)))
        assertEquals(listOf("a", "b"), ids(Settings(alarms = alarms, manyTimers = true)))
        assertEquals(emptyList<String>(), ids(Settings(alarms = alarms, manyTimers = true, pagesOff = setOf("ALARM"))))
    }

    @Test
    fun `days survive the trip through their mask`() {
        val days = setOf(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        assertEquals(days, daysOf(daysMask(days)))
        assertEquals(0, daysMask(emptySet()))
    }

    // [flip2] PLAN §18.1: a timer's own toggle can only take it out of the shade, and the app-wide
    // switch can take everything out regardless of what the timers say.
    @Test
    fun `a timer's notification toggle narrows the app-wide switch and never widens it`() {
        val rows = listOf(
            timer("default", "STOPWATCH", notification = false),
            timer("pair", "PAIR", notification = true),
        )
        val on = Settings(notificationEnabled = true).withTimers(rows, emptyList())
        assertFalse(on.notifies(StopwatchId.DEFAULT))
        assertTrue(on.pairNotifies(TimerId.PAIR))

        val off = Settings(notificationEnabled = false).withTimers(rows, emptyList())
        assertFalse(off.pairNotifies(TimerId.PAIR))
    }

    // Stage 13 step 4c: a timer switched off is paused and out of the pages, so a Resume in the shade
    // would bring back a timer with nowhere to be seen — its notification goes with it.
    @Test
    fun `a timer switched off is listed as off and kept out of the shade`() {
        val settings = Settings(notificationEnabled = true).withTimers(
            listOf(timer("default", "STOPWATCH", enabled = false), timer("pair", "PAIR", enabled = false), timer("other", "STOPWATCH")),
            emptyList(),
        )
        assertEquals(setOf(TimerId.DEFAULT, TimerId.PAIR), settings.timersOff)
        assertFalse(settings.notifies(StopwatchId.DEFAULT))
        assertFalse(settings.pairNotifies(TimerId.PAIR))
        assertTrue(settings.notifies(StopwatchId("other")))
    }

    // PLAN §9c.5: many timers off is the app as it was, a page per kind; a kind's others have no page.
    @Test
    fun `with many timers off, only each kind's first timer that is on reaches the shade`() {
        val rows = listOf(
            timer("default", "STOPWATCH", enabled = false),
            timer("second", "STOPWATCH"),
            timer("third", "STOPWATCH"),
        )
        val off = Settings(notificationEnabled = true, manyTimers = false).withTimers(rows, emptyList())
        assertTrue(off.notifies(StopwatchId("second")))
        assertFalse(off.notifies(StopwatchId("third")))

        val on = Settings(notificationEnabled = true, manyTimers = true).withTimers(rows, emptyList())
        assertTrue(on.notifies(StopwatchId("third")))
    }

    // A countdown's ringing gives up a fixed time after zero — zero as it stands, time added included —
    // and only one set to ring until stopped has any ringing to give up.
    @Test
    fun `a countdown's ringing gives up after the set time past zero, and never when it rings once`() {
        val timer = TimerId("c")
        val settings = Settings(
            durations = mapOf(timer to 60_000L),
            extras = mapOf(timer to 10_000L),
            ringForMs = 300_000L,
        )
        assertEquals(370_000L, settings.countdown(timer).giveUpMs)
        assertEquals(null, settings.copy(singleAlertIds = setOf(timer)).countdown(timer).giveUpMs)
        assertEquals(null, settings.copy(ringForMs = 0L).countdown(timer).giveUpMs)
    }

    // [flip2] Every timer that existed before the toggle did show, so nothing stored means "show".
    @Test
    fun `with no toggle turned off, every timer may show`() {
        val settings = Settings().withTimers(
            listOf(timer("default", "STOPWATCH"), timer("pair", "PAIR")),
            emptyList(),
        )
        assertTrue(settings.notifies(StopwatchId.DEFAULT))
        assertTrue(settings.pairNotifies(TimerId.PAIR))
    }

    // [colour] PLAN §18.1: a colour is the page's, so it is keyed by timer — one for the pair and one for
    // the tracker, not one per member — and a timer without one is simply absent.
    @Test
    fun `a timer's colour is keyed by the timer, and no colour is no entry`() {
        val red = 0xFFF44336.toInt()
        val settings = Settings().withTimers(
            listOf(
                timer("default", "STOPWATCH"),
                timer("pair", "PAIR", colour = red),
                timer("screen", "SCREEN", colour = 0),
            ),
            emptyList(),
        )
        assertEquals(mapOf(TimerId.PAIR to red, TimerId.SCREEN to 0), settings.colours)
    }

    // [picker] PLAN §18.1 step 3b: the custom colour is remembered apart from the colour worn, so a
    // preset chosen after it does not lose it.
    @Test
    fun `a custom colour survives a preset being worn over it`() {
        val red = 0xFFF44336.toInt()
        val made = 0xFF3A7BC8.toInt()
        val settings = Settings().withTimers(
            listOf(timer("default", "STOPWATCH", colour = red, customColour = made)),
            emptyList(),
        )
        assertEquals(red, settings.colours[TimerId.DEFAULT])
        assertEquals(made, settings.customColours[TimerId.DEFAULT])
    }

    // [name] PLAN §18.1 step 3c: a named timer is in the map, an unnamed one is absent, so whatever shows
    // a name falls back to the kind's label for anything not in it.
    @Test
    fun `a timer's name is keyed by the timer, and no name is no entry`() {
        val settings = Settings().withTimers(
            listOf(
                timer("default", "STOPWATCH").copy(name = "Work"),
                timer("pair", "PAIR"),
            ),
            emptyList(),
        )
        assertEquals(mapOf(TimerId.DEFAULT to "Work"), settings.names)
    }

    // [s8d] The tracker's notification asks its first member and its page the same; both must answer.
    @Test
    fun `the screen tracker's hidden flag reaches both its members`() {
        val settings = Settings().withTimers(listOf(timer("screen", "SCREEN", symbolClock = true)), emptyList())
        assertTrue(settings.usesSymbolClock(StopwatchId("screen-first")))
        assertTrue(settings.usesSymbolClock(StopwatchId("screen-second")))
    }

    @Test
    fun `the pair's row becomes the pair's booleans, not a flag on either member`() {
        val settings = Settings().withTimers(
            listOf(timer("pair", "PAIR", keepAwake = true, resetMode = true)),
            emptyList(),
        )
        assertTrue(settings.pairKeepsAwake(TimerId.PAIR))
        assertTrue(settings.inResetMode(TimerId.PAIR))
        assertFalse(settings.keepsAwake(StopwatchId.PAIR_FIRST))
        assertFalse(settings.keepsAwake(StopwatchId.PAIR_SECOND))
    }

    @Test
    fun `goals land on a stopwatch timer's counter, and a pair's are not invented onto its members`() {
        val settings = Settings().withTimers(
            listOf(timer("default", "STOPWATCH"), timer("pair", "PAIR")),
            listOf(GoalEntity("default", 600_000), GoalEntity("default", 300_000), GoalEntity("pair", 60_000)),
        )
        assertEquals(Goals.of(300_000, 600_000), settings.goalsFor(StopwatchId.DEFAULT))
        assertEquals(mapOf(StopwatchId.DEFAULT to Goals.of(300_000, 600_000)), settings.goals)
    }

    @Test
    fun `a goal on a timer that does not exist is ignored`() {
        val settings = Settings().withTimers(
            listOf(timer("default", "STOPWATCH")),
            listOf(GoalEntity("pair-first", 60_000)),
        )
        assertTrue(settings.goals.isEmpty())
    }

    @Test
    fun `a kind this build does not know is skipped, not fatal`() {
        val settings = Settings().withTimers(
            listOf(timer("future", "POMODORO", symbolClock = true), timer("default", "STOPWATCH", symbolClock = true)),
            listOf(GoalEntity("future", 60_000)),
        )
        assertEquals(setOf(StopwatchId.DEFAULT), settings.symbolClockIds)
        assertTrue(settings.goals.isEmpty())
    }

    // [s8] [s8c] The tracker no longer reads its row's reset mode (PLAN §16b.1); what is left to
    // guard is that its row cannot stand in for the pair's.
    @Test
    fun `the pair's reset mode is its own row's, never the screen tracker's`() {
        val settings = Settings().withTimers(
            listOf(timer("screen", "SCREEN", resetMode = true), timer("pair", "PAIR", resetMode = false)),
            emptyList(),
        )
        assertFalse(settings.inResetMode(TimerId.PAIR))
    }

    @Test
    fun `app-wide settings pass through untouched`() {
        val settings = Settings(pureBackground = true, notificationEnabled = false)
            .withTimers(listOf(timer("default", "STOPWATCH")), emptyList())
        assertTrue(settings.pureBackground)
        assertFalse(settings.notificationEnabled)
    }

    // ---- The copy: old DataStore keys -> registry writes ----

    @Test
    fun `nothing stored, nothing copied`() {
        assertEquals(LegacyCopy(emptySet(), emptySet(), emptySet(), emptyList()), legacyCopy(emptyPreferences(), builtIns))
    }

    @Test
    fun `everything the old keys held arrives on the right timer`() {
        val copy = legacyCopy(
            preferencesOf(
                LegacyKeys.SymbolClockIds to setOf("default"),
                LegacyKeys.KeepAwakeIds to setOf("default"),
                LegacyKeys.PairKeepAwake to true,
                LegacyKeys.PairResetMode to true,
                LegacyKeys.GoalTargets to setOf("default/300000", "default/600000"),
            ),
            builtIns,
        )
        assertEquals(setOf("default"), copy.symbolClock)
        assertEquals(setOf("default", "pair"), copy.keepAwake)
        assertEquals(setOf("pair"), copy.resetMode)
        assertEquals(
            setOf(GoalEntity("default", 300_000), GoalEntity("default", 600_000)),
            copy.goals.toSet(),
        )
    }

    @Test
    fun `false pair booleans copy as nothing rather than as an explicit off`() {
        val copy = legacyCopy(
            preferencesOf(LegacyKeys.PairKeepAwake to false, LegacyKeys.PairResetMode to false),
            builtIns,
        )
        assertTrue(copy.keepAwake.isEmpty())
        assertTrue(copy.resetMode.isEmpty())
    }

    /** Only the debug receiver could have put a pair member's id in these; there is no timer for it. */
    @Test
    fun `ids naming no timer are dropped`() {
        val copy = legacyCopy(
            preferencesOf(
                LegacyKeys.SymbolClockIds to setOf("pair-first"),
                LegacyKeys.GoalTargets to setOf("pair-first/60000", "default/60000"),
            ),
            builtIns,
        )
        assertTrue(copy.symbolClock.isEmpty())
        assertEquals(listOf(GoalEntity("default", 60_000)), copy.goals)
    }

    @Test
    fun `every retired key is one the copy reads`() {
        assertEquals(5, LegacyKeys.all.size)
        assertEquals(LegacyKeys.all.toSet().size, LegacyKeys.all.size)
    }

    @Test
    fun `two pairs keep their own mode, keep-awake and bell`() {
        val other = TimerId("other-pair")
        val settings = Settings().withTimers(
            listOf(
                timer("pair", "PAIR", keepAwake = true, resetMode = false, notification = true),
                timer(other.value, "PAIR", keepAwake = false, resetMode = true, notification = false),
            ),
            emptyList(),
        )
        assertTrue(settings.pairKeepsAwake(TimerId.PAIR))
        assertFalse(settings.pairKeepsAwake(other))
        assertFalse(settings.inResetMode(TimerId.PAIR))
        assertTrue(settings.inResetMode(other))
        assertTrue(settings.pairNotifies(TimerId.PAIR))
        assertFalse(settings.pairNotifies(other))
    }
}
