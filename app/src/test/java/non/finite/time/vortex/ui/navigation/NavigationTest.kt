package non.finite.time.vortex.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import non.finite.time.vortex.core.engine.FakeTimeSource
import non.finite.time.vortex.core.engine.StopwatchEngine
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.engine.Timers
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.TimerKind
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationTest {

    private val clock = PagerPage(TimerPage.CLOCK, TimerId("clock"))
    private fun watch(id: String) = PagerPage(TimerPage.STOPWATCH, TimerId(id))

    // State, as they are in the app: the page follows them without being told.
    private var pages by mutableStateOf(listOf(clock, watch("a"), watch("b"), watch("c")))
    private var timers by mutableStateOf(registryOf("a", "b", "c"))
    private var manyTimers by mutableStateOf(true)
    private val navigation = Navigation({ pages }, { timers }, { manyTimers })

    private fun registryOf(vararg watches: String): List<TimerRuntime> =
        Timers(StopwatchEngine(FakeTimeSource()), FakeTimeSource(), builtIns = emptyList())
            .apply { reconcile(listOf(clock.timer to TimerKind.CLOCK) + watches.map { TimerId(it) to TimerKind.STOPWATCH }) }
            .all.value

    @Test
    fun `settings closed is back at the level it covered`() {
        navigation.zoomOut()
        navigation.openSettings()
        assertEquals(Level.SETTINGS, navigation.level)
        assertEquals(Level.OVERVIEW, navigation.underSettings)
        navigation.closeSettings()
        assertEquals(Level.OVERVIEW, navigation.level)
    }

    @Test
    fun `opening a timer goes down to its page`() {
        navigation.zoomOut()
        navigation.open(TimerId("b"))
        assertEquals(Level.PAGES, navigation.level)
        assertEquals(watch("b"), navigation.page)
    }

    @Test
    fun `with many timers off there is no overview, then or when they are on again`() {
        navigation.zoomOut()
        manyTimers = false
        assertEquals(Level.PAGES, navigation.level)
        navigation.reconcile()
        manyTimers = true
        assertEquals(Level.PAGES, navigation.level)
    }

    @Test
    fun `a page switched off is returned to when it is on again`() {
        navigation.settled(watch("c"))
        pages = listOf(clock, watch("a"), watch("b"))
        navigation.reconcile()
        assertEquals(watch("a"), navigation.page)
        pages = listOf(clock, watch("a"), watch("b"), watch("c"))
        assertEquals(watch("c"), navigation.page)
    }

    @Test
    fun `the page standing in for a deleted timer's stays, whatever the order becomes`() {
        navigation.settled(watch("c"))
        timers = registryOf("a", "b")
        pages = listOf(clock, watch("a"), watch("b"))
        navigation.reconcile()
        pages = listOf(clock, watch("b"), watch("a"))
        assertEquals(watch("a"), navigation.page)
    }

    @Test
    fun `the page and the level survive being saved`() {
        navigation.settled(watch("b"))
        navigation.openSettings()
        val restored = saveAndRestore()
        assertEquals(watch("b"), restored.page)
        assertEquals(Level.SETTINGS, restored.level)
    }

    private fun saveAndRestore(): Navigation {
        val saver = Navigation.saver({ pages }, { timers }, { manyTimers })
        val saved = with(saver) { SaverScope { true }.save(navigation) }!!
        return saver.restore(saved)!!
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `each kind remembers its timer last in view`() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { navigation.followPages() }
        navigation.settled(watch("b"))
        Snapshot.sendApplyNotifications()
        navigation.settled(clock)
        Snapshot.sendApplyNotifications()
        assertEquals(TimerId("b"), navigation.lastShown(TimerPage.STOPWATCH))
        assertEquals(TimerId("b"), saveAndRestore().lastShown(TimerPage.STOPWATCH))
        assertEquals(null, navigation.lastShown(TimerPage.PAIR))
    }
}
