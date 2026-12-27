package non.finite.time.vortex.core.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import non.finite.time.vortex.core.model.StopwatchId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CountdownRunTest {

    private val clock = FakeTimeSource()
    private val engine = StopwatchEngine(clock)
    private val run = CountdownRun(engine, StopwatchId("c"))

    @Test
    fun `every start is logged as the timer's, a resume included`() = runTest {
        val events = mutableListOf<SessionEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { engine.events.toList(events) }
        run.start()
        clock.advance(1_000L)
        run.toggle()
        run.toggle()
        val sources = events.filterIsInstance<SessionEvent.Started>().map { it.source }
        assertEquals(listOf(SessionSource.TIMER, SessionSource.TIMER), sources)
    }

    @Test
    fun `it pauses, resumes and resets its own counter`() {
        run.toggle()
        clock.advance(5_000L)
        run.toggle()
        clock.advance(5_000L)
        assertEquals(5_000L, run.elapsedMs)
        run.reset()
        assertTrue(run.state.isIdle)
    }
}
