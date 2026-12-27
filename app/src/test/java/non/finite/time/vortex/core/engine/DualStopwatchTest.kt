package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.StopwatchId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The pair's rules, asserted without a device (PLAN §12).
 *
 * The invariant worth the most here is that exactly one member runs — it is what makes this a kind
 * rather than two stopwatches with a gesture — and the one most likely to be broken by a later edit
 * is that a handover leaves the run ids alone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DualStopwatchTest {

    private lateinit var clock: FakeTimeSource
    private lateinit var engine: StopwatchEngine
    private lateinit var pair: DualStopwatch

    private val onScreen = StopwatchId("screen-on")
    private val offScreen = StopwatchId("screen-off")

    @Before
    fun setUp() {
        clock = FakeTimeSource()
        engine = StopwatchEngine(clock)
        pair = DualStopwatch(engine, clock, onScreen, offScreen)
    }

    /** §12.1's invariant, checked after every operation that could break it. */
    private fun assertExactlyOneRunning() {
        val running = listOf(onScreen, offScreen).filter { engine.stateOf(it).isRunning }
        assertEquals("expected exactly one member running, got $running", 1, running.size)
    }

    @Test
    fun `a pair needs two different stopwatches`() {
        val failure = runCatching { DualStopwatch(engine, clock, onScreen, onScreen) }.exceptionOrNull()
        assertTrue("expected a require() failure, got $failure", failure is IllegalArgumentException)
    }

    @Test
    fun `nothing runs until the first start`() {
        assertNull(pair.active)
        assertTrue(pair.isIdle)
    }

    @Test
    fun `the first swap starts the default member`() {
        pair.swap()

        assertEquals(onScreen, pair.active)
        assertExactlyOneRunning()
    }

    @Test
    fun `swapping passes the baton back and forth`() {
        pair.swap()
        assertEquals(onScreen, pair.active)

        pair.swap()
        assertEquals(offScreen, pair.active)
        assertExactlyOneRunning()

        pair.swap()
        assertEquals(onScreen, pair.active)
        assertExactlyOneRunning()
    }

    @Test
    fun `start hands the baton to a named member whatever was running`() {
        pair.start(offScreen)
        assertEquals(offScreen, pair.active)

        // Stage 8's case: the driver knows which member should be running, and saying so twice is the
        // same as saying it once. A repeated SCREEN_ON must not toggle the pair.
        pair.start(onScreen)
        pair.start(onScreen)
        assertEquals(onScreen, pair.active)
        assertExactlyOneRunning()
    }

    @Test
    fun `re-starting the member that already holds the baton does not restart it`() {
        pair.start(onScreen)
        clock.advance(4_000)
        pair.start(onScreen)
        clock.advance(1_000)

        assertEquals(5_000L, engine.elapsedMs(onScreen))
    }

    @Test
    fun `each member accrues only its own stretches`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)
        pair.swap()
        clock.advance(1_000)

        assertEquals(4_000L, engine.elapsedMs(onScreen))
        assertEquals(2_000L, engine.elapsedMs(offScreen))
    }

    @Test
    fun `a paused member does not accrue while the other runs`() {
        pair.start(onScreen)
        clock.advance(1_000)
        pair.swap()
        clock.advance(60_000)

        assertEquals(1_000L, engine.elapsedMs(onScreen))
    }

    @Test
    fun `a handover does not end a run`() {
        // The correction §12.1 records: reusing reset() for the handover would bump these on every
        // screen unlock, leaving nothing able to identify a session. Only the reset button is the
        // user declaring the thing over.
        pair.start(onScreen)
        clock.advance(1_000)
        repeat(6) {
            pair.swap()
            clock.advance(1_000)
        }

        assertEquals(0L, engine.stateOf(onScreen).runId)
        assertEquals(0L, engine.stateOf(offScreen).runId)
    }

    @Test
    fun `reset zeroes both members and ends both runs`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)

        pair.reset()

        assertEquals(0L, engine.elapsedMs(onScreen))
        assertEquals(0L, engine.elapsedMs(offScreen))
        assertEquals(1L, engine.stateOf(onScreen).runId)
        assertEquals(1L, engine.stateOf(offScreen).runId)
        assertTrue("reset is the way out of the alternation", pair.isIdle)
    }

    // [s8g] What a reboot or the tracker's process death leaves: the running member restored fresh on
    // the next run, the resting one still in the old run with its time.
    @Test
    fun `a reset in step after an interruption ends only the run still open, so both meet`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)
        val interrupted = engine.stateOf(offScreen)
        engine.restore(
            listOf(
                engine.stateOf(onScreen),
                StopwatchRestore.restore(
                    PersistedStopwatch(
                        id = offScreen,
                        accumulatedMs = interrupted.accumulatedMs,
                        startedAtElapsedRt = interrupted.startedAtElapsedRt,
                        bootInstantMs = clock.bootInstantMs(),
                        runId = interrupted.runId,
                    ),
                    clock.bootInstantMs(),
                    survivesProcessDeath = false,
                ),
            ),
        )

        pair.resetInStep()

        assertEquals(1L, engine.stateOf(onScreen).runId)
        assertEquals(1L, engine.stateOf(offScreen).runId)
        assertEquals(0L, engine.elapsedMs(onScreen))
        assertTrue(pair.isIdle)
    }

    @Test
    fun `a reset in step with nothing out of step is a reset`() {
        pair.start(onScreen)
        clock.advance(3_000)

        pair.resetInStep()

        assertEquals(1L, engine.stateOf(onScreen).runId)
        assertEquals(1L, engine.stateOf(offScreen).runId)
    }

    @Test
    fun `the pair starts again after a reset`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.reset()

        pair.swap()

        assertEquals(onScreen, pair.active)
        assertExactlyOneRunning()
    }

    @Test
    fun `the source is carried through to the log`() {
        val seen = mutableListOf<SessionEvent>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { engine.events.toList(seen) }

            // Stage 8 will label its segments this way; the pair must not flatten them to MANUAL.
            pair.start(onScreen, SessionSource.SCREEN_ON)
            clock.advance(1_000)
            pair.swap(SessionSource.SCREEN_OFF)

            job.cancel()
        }

        val sources = seen.filterIsInstance<SessionEvent.Started>().map { it.stopwatchId to it.source }
        assertEquals(
            listOf(onScreen to SessionSource.SCREEN_ON, offScreen to SessionSource.SCREEN_OFF),
            sources,
        )
    }

    // ---- The pair session tag (§12.3). The one fact that is not derivable. ----

    private fun tags() = engine.stateOf(onScreen).pairSessionId to engine.stateOf(offScreen).pairSessionId

    @Test
    fun `starting a session tags both members with it`() {
        pair.start(onScreen)

        val (on, off) = tags()
        assertEquals("both halves belong to the same session", on, off)
        assertTrue("expected a session tag, got null", on != null)
    }

    @Test
    fun `handovers keep the session tag`() {
        pair.start(onScreen)
        val session = engine.stateOf(onScreen).pairSessionId

        repeat(5) {
            clock.advance(1_000)
            pair.swap()
        }

        assertEquals(session to session, tags())
    }

    @Test
    fun `reset ends the session on both members`() {
        pair.start(onScreen)
        clock.advance(1_000)

        pair.reset()

        assertEquals(null to null, tags())
    }

    @Test
    fun `the next session gets its own tag`() {
        pair.start(onScreen)
        val first = engine.stateOf(onScreen).pairSessionId
        clock.advance(60_000)
        pair.reset()

        clock.advance(60_000)
        pair.start(onScreen)

        val second = engine.stateOf(onScreen).pairSessionId
        assertTrue("expected a fresh tag, both were $second", first != second)
    }

    @Test
    fun `a reset that reached only one member heals at the next handover`() {
        // §12.3's hazard, concretely: the notification's reset button takes a stopwatch id and knows
        // nothing about pairs, so it can end one member's session while the other keeps running. The
        // running member's tag is the surviving truth, and the next handover puts both back on it.
        pair.start(onScreen)
        val session = engine.stateOf(onScreen).pairSessionId
        clock.advance(1_000)

        engine.reset(offScreen)
        assertEquals("the stray reset cleared one half", null, engine.stateOf(offScreen).pairSessionId)

        clock.advance(1_000)
        pair.swap()

        assertEquals(session to session, tags())
    }

    @Test
    fun `the session tag reaches the log`() {
        val seen = mutableListOf<SessionEvent>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { engine.events.toList(seen) }

            pair.start(onScreen)
            clock.advance(1_000)
            pair.swap()
            clock.advance(1_000)
            pair.swap()

            job.cancel()
        }

        // Every segment of one session carries the same tag, which is the whole point: the two
        // members keep their own run ids, and those cannot be relied on to line up (§12.3).
        val tags = seen.filterIsInstance<SessionEvent.Started>().map { it.pairSessionId }
        assertEquals(3, tags.size)
        assertEquals(1, tags.toSet().size)
        assertTrue("segments were logged with no session tag", tags.first() != null)
    }

    // ---- The display modes (§12.2). Same engine calls; only the reading differs. ----

    @Test
    fun `accumulated shows the running total across every stretch`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)
        pair.swap()
        clock.advance(1_000)

        val shown = engine.stateOf(onScreen)
            .dualDisplayMs(DualDisplay.ACCUMULATED, clock.elapsedRealtime)

        assertEquals(4_000L, shown)
    }

    @Test
    fun `current segment shows only the stretch since this member took the baton`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)
        pair.swap()
        clock.advance(1_000)

        val shown = engine.stateOf(onScreen)
            .dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)

        // 4s in total, but one second of it in the stretch the user is being shown.
        assertEquals(1_000L, shown)
    }

    @Test
    fun `a resting member reads the stretch it just finished, not zero`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)

        val shown = engine.stateOf(onScreen)
            .dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)

        // "The phone was down for three seconds" — the number reset mode is for. It used to read
        // zero, which said the opposite of what had happened (PLAN §12.2).
        assertEquals(3_000L, shown)
    }

    @Test
    fun `a resting member's stretch does not grow while it rests`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()

        clock.advance(2_000)
        val early = engine.stateOf(onScreen)
            .dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)
        clock.advance(90_000)
        val late = engine.stateOf(onScreen)
            .dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)

        // The whole reason the notification may draw this as static text: nothing about a resting
        // member moves, so the value can be posted once and left alone (§12.4).
        assertEquals(3_000L, early)
        assertEquals(3_000L, late)
    }

    @Test
    fun `a member that has not run yet reads zero, which is the true answer`() {
        pair.start(onScreen)
        clock.advance(3_000)

        val shown = engine.stateOf(offScreen)
            .dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)

        assertEquals(0L, shown)
    }

    @Test
    fun `a reset clears the stretch, so the next session does not quote the last one`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)

        pair.reset()

        assertEquals(
            0L,
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
        assertEquals(
            0L,
            engine.stateOf(offScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
    }

    @Test
    fun `neither mode disturbs the other, because neither touches the engine`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)

        val state = engine.stateOf(onScreen)
        val accumulated = state.dualDisplayMs(DualDisplay.ACCUMULATED, clock.elapsedRealtime)
        val segment = state.dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime)

        assertEquals(3_000L, accumulated)
        assertEquals(3_000L, segment)
        // Reading did not move anything: the mode is a display property, so a user flipping it mid
        // session changes the number on screen and nothing in the log.
        assertEquals(3_000L, engine.elapsedMs(onScreen))
        assertEquals(offScreen, pair.active)
    }

    @Test
    fun `flipping the mode back and forth mid-session changes no number it reads`() {
        pair.start(onScreen)
        clock.advance(3_000)
        pair.swap()
        clock.advance(2_000)

        fun readings() = listOf(
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.ACCUMULATED, clock.elapsedRealtime),
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
            engine.stateOf(offScreen).dualDisplayMs(DualDisplay.ACCUMULATED, clock.elapsedRealtime),
            engine.stateOf(offScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )

        val before = readings()
        // Six flips, which is what a user poking the button looks like. Reading is not a gesture:
        // the mode is a display property (§12.2), so the fourth flip has to land on exactly the
        // numbers the second one did.
        repeat(6) { readings() }

        assertEquals(before, readings())
        assertEquals(listOf(3_000L, 3_000L, 2_000L, 2_000L), before)
    }

    // --- Pause and resume (PLAN §13c.2) -------------------------------------------------------

    @Test
    fun `pausing stops the running member and starts nothing else`() {
        pair.start(onScreen)
        clock.advance(5_000)
        pair.pause()

        assertNull(pair.active)
        assertTrue(pair.isPaused)
        assertEquals(5_000L, engine.elapsedMs(onScreen))
        assertEquals(0L, engine.elapsedMs(offScreen))
    }

    @Test
    fun `a pause accrues nothing while it lasts`() {
        pair.start(onScreen)
        clock.advance(5_000)
        pair.pause()
        clock.advance(60_000)

        // The whole reason for the feature: a break has to stop counting, or the measurement is a
        // lie about what the user was doing.
        assertEquals(5_000L, engine.elapsedMs(onScreen))
        assertEquals(0L, engine.elapsedMs(offScreen))
    }

    @Test
    fun `resuming returns the baton to the member that was running`() {
        pair.swap()              // onScreen
        pair.swap()              // offScreen
        clock.advance(3_000)
        pair.pause()
        clock.advance(60_000)
        pair.resume()

        assertEquals(offScreen, pair.active)
        assertExactlyOneRunning()
    }

    @Test
    fun `swapping out of a pause hands over rather than resuming the same member`() {
        pair.start(offScreen)
        clock.advance(3_000)
        pair.pause()
        pair.swap()

        // Resume and swap are different requests. A swap that quietly restarted whoever was running
        // before the break would be indistinguishable from resume, and the baton would never move.
        assertEquals(onScreen, pair.active)
    }

    @Test
    fun `a pause does not end the run or the session`() {
        pair.start(onScreen)
        val session = engine.stateOf(onScreen).pairSessionId
        val run = engine.stateOf(onScreen).runId
        clock.advance(3_000)

        pair.pause()

        // Stopping for now is not declaring the thing over — that is what reset is for (§1.3), and
        // the segments either side of a pause still belong to the one session.
        assertEquals(session, engine.stateOf(onScreen).pairSessionId)
        assertEquals(run, engine.stateOf(onScreen).runId)

        pair.resume()
        assertEquals(session, engine.stateOf(onScreen).pairSessionId)
        assertEquals(run, engine.stateOf(onScreen).runId)
    }

    @Test
    fun `a paused pair keeps its total across the break`() {
        pair.start(onScreen)
        clock.advance(4_000)
        pair.pause()
        clock.advance(60_000)
        pair.resume()
        clock.advance(2_000)

        assertEquals(6_000L, engine.elapsedMs(onScreen))
    }

    @Test
    fun `a reset takes the baton back, so the next start uses the default`() {
        pair.start(offScreen)
        clock.advance(3_000)
        pair.pause()
        pair.reset()
        pair.resume()

        // Not offScreen: the run is over, so there is nothing to return to and the arbitrary default
        // applies exactly as it does to a pair that has never run.
        assertEquals(onScreen, pair.active)
    }

    @Test
    fun `resuming from idle starts the default member`() {
        pair.resume()

        assertEquals(onScreen, pair.active)
    }

    @Test
    fun `resuming while running changes nothing`() {
        pair.start(offScreen)
        clock.advance(3_000)
        pair.resume()

        assertEquals(offScreen, pair.active)
        assertEquals(3_000L, engine.elapsedMs(offScreen))
        assertExactlyOneRunning()
    }

    @Test
    fun `pausing an idle pair does nothing`() {
        pair.pause()

        assertNull(pair.active)
        assertTrue(pair.isIdle)
        // Not "paused": nothing has run, so there is no break to be in. The two are told apart by
        // the clock rather than by a flag.
        assertTrue(!pair.isPaused)
    }

    @Test
    fun `a restored baton is honoured, and a foreign one is not`() {
        pair.restoreHolder(offScreen)
        pair.resume()
        assertEquals(offScreen, pair.active)

        pair.reset()
        pair.restoreHolder(StopwatchId("someone-else"))
        pair.resume()
        // Falls back to the default rather than trusting an id that is not part of this pair — the
        // value comes from the session log, and a log can outlive the pair that wrote it.
        assertEquals(onScreen, pair.active)
    }

    @Test
    fun `reset mode carries the stretch across a pause instead of restarting it`() {
        pair.start(onScreen)
        clock.advance(4_000)
        pair.pause()
        clock.advance(60_000)
        pair.resume()
        clock.advance(2_000)

        // **The bug this exists for**, reported from the phone: pausing and resuming sent the
        // reset-mode reading back to zero, because CURRENT_SEGMENT meant "since this segment started"
        // and a resume starts a new one. A break inside a holding is not a handover, so the six
        // seconds this member has held the baton are six seconds (PLAN §13c.4).
        assertEquals(
            6_000L,
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
    }

    @Test
    fun `a handover does start the stretch again`() {
        pair.start(onScreen)
        clock.advance(4_000)
        pair.pause()
        pair.swap()
        clock.advance(2_000)

        // The other half of the rule: a handover *is* what ends a holding, so the incoming member
        // reads its own two seconds and the outgoing one keeps the four it held for.
        assertEquals(
            2_000L,
            engine.stateOf(offScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
        assertEquals(
            4_000L,
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
    }

    @Test
    fun `taking the baton back after resting starts a new stretch`() {
        pair.start(onScreen)
        clock.advance(4_000)
        pair.swap()
        clock.advance(5_000)
        pair.swap()
        clock.advance(1_000)

        // Not 5_000: coming back to a member is a fresh holding, whatever it held for last time.
        assertEquals(
            1_000L,
            engine.stateOf(onScreen).dualDisplayMs(DualDisplay.CURRENT_SEGMENT, clock.elapsedRealtime),
        )
    }

    @Test
    fun `a pause logs the closed segment and nothing else`() {
        val events = mutableListOf<SessionEvent>()
        runTest(UnconfinedTestDispatcher()) {
            val job = launch { engine.events.toList(events) }

            pair.start(onScreen)
            clock.advance(3_000)
            pair.pause()

            job.cancel()
        }

        // One start, one stop. A pause is the first half of a handover with no second half, so it
        // leaves the same record — no new event type, and nothing for statistics to learn.
        assertEquals(2, events.size)
        assertTrue(events.first() is SessionEvent.Started)
        assertTrue(events.last() is SessionEvent.Stopped)
    }
}
