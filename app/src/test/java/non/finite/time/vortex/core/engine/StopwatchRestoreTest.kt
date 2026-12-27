package non.finite.time.vortex.core.engine

import non.finite.time.vortex.core.model.Lap
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopwatchRestoreTest {

    private val id = StopwatchId.DEFAULT

    private fun snapshot(engine: StopwatchEngine, clock: FakeTimeSource) =
        engine.stateOf(id).let { state ->
            PersistedStopwatch(
                id = id,
                accumulatedMs = state.accumulatedMs,
                startedAtElapsedRt = state.startedAtElapsedRt,
                bootInstantMs = state.startedAtElapsedRt?.let { clock.bootInstantMs() },
                runId = state.runId,
                laps = state.laps,
                pairSessionId = state.pairSessionId,
                // The app reads this back out of the session log rather than out of the snapshot
                // table (PLAN §12.2); taking it from the live state here is the same value by a
                // shorter route, since the log is written from the same pause.
                heldMs = state.heldMs,
            )
        }

    /**
     * The case the whole design exists for: the OEM battery manager kills the process mid-run. The
     * monotonic clock kept going, so the stopwatch comes back with the correct time and no gap.
     */
    @Test
    fun `process death mid-run loses nothing`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(30_000)
        val persisted = snapshot(engine, clock)

        // Process is killed and restarted 20 seconds later. Same boot.
        clock.advance(20_000)
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertTrue(restored.isRunning)
        assertEquals(50_000L, restored.elapsedMsAt(clock.elapsedRealtimeMs()))
    }

    /**
     * [s8f] PLAN §16b.3. The screen tracker's members: the clock survived the kill, but the screen
     * events did not, so the time since the death belongs to no side that can be named.
     */
    @Test
    fun `an event-driven stopwatch killed mid-run comes back as a reboot leaves it`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(30_000)
        val persisted = snapshot(engine, clock)

        clock.advance(20_000) // same boot
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs(), survivesProcessDeath = false)

        assertFalse(restored.isRunning)
        assertEquals(0L, restored.accumulatedMs)
        assertEquals(persisted.runId + 1, restored.runId)
    }

    // [s8h] Narrowing the gap: what ran before the death was measured, only the rest is unknown.
    @Test
    fun `a segment killed mid-run was measured up to the death`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)
        engine.start(id)
        clock.advance(80_000)
        val deathWallMs = clock.wallClockMs()
        val persisted = snapshot(engine, clock)
        clock.advance(98_000)

        val measured = StopwatchRestore.measuredUntilDeath(
            persisted, deathWallMs, clock.bootInstantMs(), clock.elapsedRealtimeMs(),
        )
        assertEquals(80_000L, measured)
    }

    @Test
    fun `a death that cannot be placed inside the segment is not believed`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)
        val earlierDeathWallMs = clock.wallClockMs() - 1_000 // an older exit record
        engine.start(id)
        clock.advance(80_000)
        val persisted = snapshot(engine, clock)
        clock.advance(10_000)
        val now = clock.elapsedRealtimeMs()
        val boot = clock.bootInstantMs()

        assertNull(StopwatchRestore.measuredUntilDeath(persisted, earlierDeathWallMs, boot, now))
        assertNull(StopwatchRestore.measuredUntilDeath(persisted, clock.wallClockMs() + 5_000, boot, now))
        // A different boot: the stored start belongs to another epoch.
        assertNull(StopwatchRestore.measuredUntilDeath(persisted, clock.wallClockMs(), boot + 3_600_000, now))
        // Not running: no in-flight segment to split.
        engine.pause(id)
        assertNull(StopwatchRestore.measuredUntilDeath(snapshot(engine, clock), clock.wallClockMs(), boot, now))
    }

    @Test
    fun `an event-driven stopwatch that was paused is untouched by a kill`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(30_000)
        engine.pause(id)
        val persisted = snapshot(engine, clock)

        clock.advance(20_000)
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs(), survivesProcessDeath = false)

        assertEquals(30_000L, restored.accumulatedMs)
        assertEquals(persisted.runId, restored.runId)
    }

    @Test
    fun `process death preserves laps and the run id`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(5_000)
        engine.lap(id)
        engine.reset(id)
        engine.start(id)
        clock.advance(2_000)
        engine.lap(id)
        val persisted = snapshot(engine, clock)

        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertEquals(1L, restored.runId)
        assertEquals(listOf(Lap(1, 2_000)), restored.laps)
    }

    @Test
    fun `small wall clock drift is still treated as the same boot`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(10_000)
        val persisted = snapshot(engine, clock)

        // An NTP correction nudges the wall clock, moving the derived boot instant a little.
        clock.skewWallClock(4_000)
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertTrue(restored.isRunning)
    }

    /**
     * A reboot restarts the monotonic clock, so the stored start value belongs to a different epoch.
     * A stopwatch that was running comes back fresh on a new run: the run was interrupted and never
     * properly ended, and there is no honest number to resume with.
     */
    @Test
    fun `reboot while running comes back fresh on a new run`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(60_000)
        engine.pause(id)
        engine.start(id)
        clock.advance(15_000)
        engine.lap(id)
        val persisted = snapshot(engine, clock)

        clock.reboot(downtimeMs = 120_000)
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertFalse(restored.isRunning)
        assertEquals(0L, restored.elapsedMsAt(clock.elapsedRealtimeMs()))
        assertTrue(restored.laps.isEmpty())
        assertEquals(persisted.runId + 1, restored.runId)
    }

    /**
     * A paused stopwatch has nothing in flight to lose, so a reboot must not touch it — the user
     * parked it deliberately and has not said the run is over.
     */
    @Test
    fun `reboot while paused preserves the stopwatch`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(90_000)
        engine.pause(id)
        val persisted = snapshot(engine, clock)

        clock.reboot()
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertFalse(restored.isRunning)
        assertEquals(90_000L, restored.elapsedMsAt(clock.elapsedRealtimeMs()))
        assertEquals(persisted.runId, restored.runId)
    }

    /**
     * A reboot ends the pair session along with the run (PLAN §12.3).
     *
     * The member that was running comes back on a new run id because its run was interrupted, and a
     * session tag that outlived it would file the next session's segments under the last one's name.
     */
    @Test
    fun `a reboot mid-run clears the pair session tag`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.setPairSessionId(id, 4_242L)
        engine.start(id)
        clock.advance(30_000)
        val persisted = snapshot(engine, clock)

        clock.reboot()
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        assertNull(restored.pairSessionId)
        assertEquals(persisted.runId + 1, restored.runId)
    }

    @Test
    fun `process death keeps the stretch a member had already finished`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(12_000)
        engine.pause(id)
        engine.start(id)
        clock.advance(4_000)
        val persisted = snapshot(engine, clock)

        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        // Same boot, so the run continues — and with it the answer to "how long was the last
        // stretch", which the pair's resting label draws in reset mode.
        assertEquals(12_000L, restored.heldMs)
    }

    @Test
    fun `a reboot mid-run takes the previous stretch with the run`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(12_000)
        engine.pause(id)
        engine.start(id)
        clock.advance(4_000)
        val persisted = snapshot(engine, clock)

        clock.reboot()
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        // The run is over and this one starts on a new runId with nothing on it. Carrying the old
        // stretch across would have reset mode quoting a session that ended at the last reboot.
        assertNull(restored.heldMs)
        assertEquals(0L, restored.accumulatedMs)
    }

    @Test
    fun `a paused stopwatch keeps its stretch across a reboot`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.start(id)
        clock.advance(12_000)
        engine.pause(id)
        val persisted = snapshot(engine, clock)

        clock.reboot()
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        // Nothing was in flight, so nothing was lost — same rule as accumulatedMs one line down.
        assertEquals(12_000L, restored.heldMs)
        assertEquals(12_000L, restored.accumulatedMs)
    }

    @Test
    fun `a paused member keeps its pair session across a reboot`() {
        val clock = FakeTimeSource()
        val engine = StopwatchEngine(clock)

        engine.setPairSessionId(id, 4_242L)
        engine.start(id)
        clock.advance(30_000)
        engine.pause(id)
        val persisted = snapshot(engine, clock)

        clock.reboot()
        val restored = StopwatchRestore.restore(persisted, clock.bootInstantMs())

        // Nothing was in flight to lose, so the session it belongs to is not over either. The pair's
        // other half may have been cleared by the branch above; DualStopwatch.start restamps both.
        assertEquals(4_242L, restored.pairSessionId)
    }
}
