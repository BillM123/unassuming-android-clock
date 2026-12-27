package non.finite.time.vortex.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.model.TimerId

/** What fills the window: the pages, the overview above them, or settings over either. */
internal enum class Level { PAGES, OVERVIEW, SETTINGS }

/**
 * Where the user is: which level, and which page is in view or waits under the other two. It only says
 * so — the zoom, the slide and the pager are what move, and follow it.
 *
 * [pages], [timers] and [manyTimers] are asked rather than told: what there is to be at, as it is now.
 */
@Stable
internal class Navigation(
    private val pages: () -> List<PagerPage>,
    private val timers: () -> List<TimerRuntime>,
    private val manyTimers: () -> Boolean,
    settingsOpen: Boolean = false,
    zoomedOut: Boolean = false,
    lastPage: PagerPage = PagerPage(TimerPage.STOPWATCH, TimerId.DEFAULT),
    lastShown: Map<TimerPage, TimerId> = emptyMap(),
) {
    /** Settings covers a level rather than being one to go up or down to, so closing it uncovers that one. */
    var settingsOpen by mutableStateOf(settingsOpen)
        private set
    private var zoomedOut by mutableStateOf(zoomedOut)
    private var lastPage by mutableStateOf(lastPage)
    private var lastShown by mutableStateOf(lastShown)

    /** The level Settings covers, or would. */
    val underSettings: Level
        get() = if (zoomedOut && manyTimers()) Level.OVERVIEW else Level.PAGES

    val level: Level
        get() = if (settingsOpen) Level.SETTINGS else underSettings

    /**
     * The page in view, or the one to go back down to. A page switched off gives way without being
     * forgotten, so switching it on again returns to it.
     *
     * [perf] Changes on every settled swipe: read in the body the pages are composed from, it recomposes
     * them all each time (PLAN §19).
     */
    val page: PagerPage by derivedStateOf { pageToShow(this.lastPage, pages()) }

    /** The timer of [kind] last in view, which its dock icon goes back to; null if none yet. */
    fun lastShown(kind: TimerPage): TimerId? = lastShown[kind]

    fun openSettings() {
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
    }

    fun zoomOut() {
        zoomedOut = true
    }

    fun zoomIn() {
        zoomedOut = false
    }

    /** To [level], up or down; Settings is neither. */
    fun zoomTo(level: Level) {
        zoomedOut = level == Level.OVERVIEW
    }

    /** Down from the overview to [timer]'s page. */
    fun open(timer: TimerId) {
        pageOf(timer, pages(), timers())?.let { lastPage = it }
        zoomIn()
    }

    /** The pager came to rest on [page]. */
    fun settled(page: PagerPage) {
        lastPage = page
    }

    /**
     * After the timers or *many timers* changed. A timer deleted is forgotten, the page standing in for it
     * the one now; with many timers off there is no overview to be at, nor to come back to later.
     */
    fun reconcile() {
        if (timers().none { it.id == lastPage.timer }) lastPage = page
        if (!manyTimers()) zoomIn()
    }

    /** Keeps [lastShown] up with [page], for as long as it runs. */
    suspend fun followPages() {
        snapshotFlow { page }.collect { lastShown = lastShown + (it.kind to it.timer) }
    }

    companion object {
        /** One flat list: the saved state takes neither maps nor these types. */
        fun saver(
            pages: () -> List<PagerPage>,
            timers: () -> List<TimerRuntime>,
            manyTimers: () -> Boolean,
        ): Saver<Navigation, Any> = listSaver(
            save = {
                listOf(it.settingsOpen, it.zoomedOut, it.lastPage.kind.name, it.lastPage.timer.value) +
                    it.lastShown.flatMap { (kind, timer) -> listOf(kind.name, timer.value) }
            },
            restore = { saved ->
                val names = saved.drop(2).map { it as String }.chunked(2)
                    .map { (kind, timer) -> PagerPage(TimerPage.valueOf(kind), TimerId(timer)) }
                Navigation(
                    pages, timers, manyTimers,
                    settingsOpen = saved[0] as Boolean,
                    zoomedOut = saved[1] as Boolean,
                    lastPage = names.first(),
                    lastShown = names.drop(1).associate { it.kind to it.timer },
                )
            },
        )
    }
}

@Composable
internal fun rememberNavigation(pages: List<PagerPage>, timers: List<TimerRuntime>, manyTimers: Boolean): Navigation {
    val currentPages = rememberUpdatedState(pages)
    val currentTimers = rememberUpdatedState(timers)
    val currentManyTimers = rememberUpdatedState(manyTimers)
    val saver = remember {
        Navigation.saver({ currentPages.value }, { currentTimers.value }, { currentManyTimers.value })
    }
    val navigation = rememberSaveable(saver = saver) {
        Navigation({ currentPages.value }, { currentTimers.value }, { currentManyTimers.value })
    }
    LaunchedEffect(navigation, timers, manyTimers) { navigation.reconcile() }
    LaunchedEffect(navigation) { navigation.followPages() }
    return navigation
}
