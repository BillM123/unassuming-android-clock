package non.finite.time.vortex

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box // [dock]
import androidx.compose.ui.zIndex // [keep]
import androidx.compose.runtime.mutableFloatStateOf // [keep]
import androidx.compose.runtime.mutableIntStateOf // [keep]
import androidx.compose.runtime.withFrameNanos // [keep]
import kotlinx.coroutines.flow.filter // [keep]
import non.finite.time.vortex.ui.layout.LocalPageShown // [keep]
import non.finite.time.vortex.ui.layout.whileShown
import non.finite.time.vortex.ui.layout.CatchUp // [keep]
import non.finite.time.vortex.ui.layout.softStep // [keep]
import non.finite.time.vortex.ui.layout.Stillness // [keep]
import non.finite.time.vortex.ui.layout.watchTouches // [keep]
import non.finite.time.vortex.ui.layout.LocalPageShownState // [keep]
import androidx.compose.material3.MaterialTheme // [dock]
import androidx.compose.foundation.layout.WindowInsets // [dock]
import androidx.compose.foundation.layout.fillMaxSize // [dock]
import androidx.compose.foundation.layout.navigationBars // [dock]
import androidx.compose.foundation.layout.offset // [dock]
import androidx.compose.foundation.layout.padding // [dock]
import androidx.compose.foundation.layout.windowInsetsPadding // [dock]
import androidx.compose.foundation.pager.HorizontalPager // [dock]
import androidx.compose.foundation.gestures.animateScrollBy // [clock]
import androidx.compose.foundation.pager.PagerState // [clock]
import non.finite.time.vortex.ui.clock.ClockScreen // [clock]
import non.finite.time.vortex.ui.alarm.AlarmScreen
import non.finite.time.vortex.ui.alarm.AlarmSetSource
import non.finite.time.vortex.ui.alarm.LocalOpenAlarm
import non.finite.time.vortex.ui.alarm.AlarmTimeSheet
import non.finite.time.vortex.ui.navigation.AlarmList
import non.finite.time.vortex.ui.navigation.PagerPage
import non.finite.time.vortex.ui.navigation.Route
import non.finite.time.vortex.ui.navigation.TimerPage
import non.finite.time.vortex.ui.navigation.ZoomFar
import non.finite.time.vortex.ui.navigation.ZoomMotion
import non.finite.time.vortex.ui.navigation.ZoomNear
import non.finite.time.vortex.ui.navigation.dockTarget
import non.finite.time.vortex.ui.navigation.icon
import non.finite.time.vortex.ui.navigation.isOn
import non.finite.time.vortex.ui.navigation.labelRes
import non.finite.time.vortex.ui.navigation.orderedPages
import non.finite.time.vortex.ui.navigation.Level
import non.finite.time.vortex.ui.navigation.pagerPages
import non.finite.time.vortex.ui.navigation.pinchBetweenLevels
import non.finite.time.vortex.ui.navigation.rememberLevelZoom
import non.finite.time.vortex.ui.navigation.rememberNavigation
import non.finite.time.vortex.ui.navigation.routeOrder
import non.finite.time.vortex.ui.overview.AlarmListPage
import non.finite.time.vortex.ui.overview.eggGroup
import non.finite.time.vortex.ui.egg.EggScreen
import non.finite.time.vortex.ui.settings.PageRow
import non.finite.time.vortex.ui.countdown.CountdownScreen
import non.finite.time.vortex.ui.countdown.CountdownViewModel
import androidx.compose.runtime.derivedStateOf // [dock]
import androidx.compose.ui.Alignment // [dock]
import androidx.compose.ui.Modifier // [dock]
import androidx.compose.ui.graphics.graphicsLayer // [dock]
import androidx.compose.ui.platform.LocalDensity // [dock]
import androidx.compose.ui.unit.dp // [dock]
import non.finite.time.vortex.ui.dock.Dock // [dock]
import non.finite.time.vortex.ui.dock.DockDots
import non.finite.time.vortex.ui.dock.DockChevron // [dock]
import non.finite.time.vortex.ui.dock.DockDestination // [dock]
import non.finite.time.vortex.ui.dock.DockMargin // [dock]
import non.finite.time.vortex.ui.dock.DockSpace // [dock]
import non.finite.time.vortex.ui.dock.FlingMotion
import non.finite.time.vortex.ui.dock.yieldBottom // [dock]
import non.finite.time.vortex.ui.dock.DockAutohideMs // [dock]
import non.finite.time.vortex.ui.dock.LocalDockState // [dock]
import non.finite.time.vortex.ui.dock.dockGestures // [dock]
import non.finite.time.vortex.ui.dock.rememberDockState // [dock]
import non.finite.time.vortex.ui.dock.rememberTouchExploration // [dock]
import androidx.compose.runtime.CompositionLocalProvider // [dock]
import kotlinx.coroutines.delay // [dock]
import kotlin.math.ceil // [dock]
import kotlin.math.floor // [dock]
import kotlin.math.round // [dock]
import androidx.compose.ui.draw.drawBehind // [colour]
import androidx.compose.ui.graphics.lerp // [colour]
import androidx.compose.ui.util.lerp
import non.finite.time.vortex.ui.theme.timerColorScheme // [colour]
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import non.finite.time.vortex.ui.colour.LocalTimerColour // [strip]
import non.finite.time.vortex.ui.colour.TimerColour // [strip]
import non.finite.time.vortex.ui.name.LocalTimerName // [name]
import non.finite.time.vortex.ui.dock.SchemeBlend // [colour]
import non.finite.time.vortex.ui.dock.schemeBlend // [colour]
import non.finite.time.vortex.ui.name.TimerName // [name]
import androidx.compose.foundation.layout.WindowInsetsSides // [dock]
import androidx.compose.foundation.layout.only // [dock]
import androidx.compose.foundation.layout.systemBars // [dock]
import androidx.compose.runtime.SideEffect // [dock]
import androidx.compose.ui.platform.LocalWindowInfo // [dock]
import non.finite.time.vortex.ui.dock.DockBesideControls // [dock]
import non.finite.time.vortex.ui.dock.DockPageMargin // [dock]
import non.finite.time.vortex.ui.dock.DockSide // [dock]
import non.finite.time.vortex.ui.layout.isSideBySide // [dock]
import androidx.compose.foundation.pager.rememberPagerState // [dock]
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key // [dock]
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope // [dock]
import androidx.compose.runtime.rememberUpdatedState // [dock]
import androidx.compose.runtime.snapshotFlow // [dock]
import kotlinx.coroutines.flow.drop // [dock]
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.collectLatest // [perf]
import androidx.lifecycle.compose.LifecycleResumeEffect
import non.finite.time.vortex.screen.ScreenHistory
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateHolder // [keep]
import androidx.compose.runtime.snapshots.Snapshot // [perf]
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.core.model.TimerId // [s13b]
import non.finite.time.vortex.core.model.TimerKind // [s8]
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.engine.UsageRange
import non.finite.time.vortex.ui.overview.LocalFlyingTimer
import non.finite.time.vortex.ui.overview.LocalTimeFlight
import non.finite.time.vortex.ui.overview.LocalZoomOut
import non.finite.time.vortex.ui.overview.TimeFlight
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import non.finite.time.vortex.ui.overview.OverviewScreen
import non.finite.time.vortex.ui.overview.QuickAction
import non.finite.time.vortex.ui.overview.overviewGroups
import non.finite.time.vortex.ui.overview.OverviewGroup // [keep]
import androidx.compose.animation.AnimatedVisibilityScope // [keep]
import androidx.compose.animation.EnterExitState // [keep]
import androidx.compose.animation.SharedTransitionScope // [keep]
import androidx.compose.animation.core.Transition // [keep]
import androidx.compose.animation.core.animateFloat // [keep]
import androidx.compose.animation.core.createChildTransition // [keep]
import androidx.compose.animation.core.ExperimentalTransitionApi // [keep]
import androidx.compose.ui.graphics.GraphicsLayerScope // [keep]
import androidx.compose.ui.layout.layout // [keep]
import non.finite.time.vortex.data.goalsFor
import non.finite.time.vortex.data.countdown
import non.finite.time.vortex.data.isOn
import non.finite.time.vortex.data.ringingAlarms
import non.finite.time.vortex.data.keepsAwake // [awake]
import non.finite.time.vortex.data.inResetMode
import non.finite.time.vortex.data.pairKeepsAwake
import non.finite.time.vortex.data.usesSymbolClock
import non.finite.time.vortex.ui.dual.DualStopwatchScreen
import non.finite.time.vortex.ui.dual.DualStopwatchViewModel
import non.finite.time.vortex.ui.dual.TrackerUsage
import non.finite.time.vortex.ui.settings.SettingsScreen
import non.finite.time.vortex.ui.stopwatch.StopwatchScreen
import non.finite.time.vortex.ui.stopwatch.StopwatchViewModel
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.StopwatchTheme
import non.finite.time.vortex.ui.theme.rootBackdrop // [keep]

// Settings sliding over a page, one page leaving sideways for another, and the zoom between the
// overview and the pages are the same kind of movement, so they share one speed (Motion).
private val PanelSlide = Motion.move<Float>()
private val PageSlide = Motion.move<Float>()

/**
 * An overview row's button, through the same engine calls its page's button makes. Read inside the
 * gate, as the pages' are: before the restore every timer looks idle.
 */
private fun AppContainer.quickControl(id: TimerId, action: QuickAction) {
    repository.whenRestored {
        when (val timer = timers[id]) {
            is TimerRuntime.Countdown -> when (action) {
                QuickAction.START -> timer.countdown.start()
                QuickAction.PAUSE -> timer.countdown.pause()
                QuickAction.RESET -> timer.countdown.reset()
                QuickAction.SWAP -> Unit
            }
            is TimerRuntime.Stopwatch -> when (action) {
                QuickAction.START -> engine.start(timer.counter)
                QuickAction.PAUSE -> engine.pause(timer.counter)
                QuickAction.RESET -> engine.reset(timer.counter)
                QuickAction.SWAP -> Unit
            }
            is TimerRuntime.Dual -> when (action) {
                QuickAction.START -> if (timer.pair.isIdle) timer.pair.resume()
                QuickAction.PAUSE -> if (!timer.pair.isIdle) timer.pair.pause()
                QuickAction.RESET -> timer.pair.reset()
                QuickAction.SWAP -> timer.pair.swap()
            }
            is TimerRuntime.Clock, is TimerRuntime.Alarm, null -> Unit
        }
    }
}

// [dock] How far the chevron's 48dp touch area reaches below the top of the gesture strip. Down rather
// than up, so it never takes the bottom edge of the play button; Android only claims swipes down there.
// The glyph then sits 8dp above the strip, in the controls' bottom padding. Placement is open (§18.2).
private val ChevronDrop = 16.dp

/**
 * [clock] Slides to [page] through every page between, by distance rather than by `animateScrollToPage`,
 * which on a jump of three or more first teleports to the page before the target and slides only the
 * last step — seen as a cut once the clock made four pages. The snap after is only the rounding.
 */
private suspend fun PagerState.slideToPage(page: Int) {
    val stride = layoutInfo.pageSize + layoutInfo.pageSpacing
    animateScrollBy((page - currentPage - currentPageOffsetFraction) * stride, PageSlide)
    scrollToPage(page)
}

/**
 * [keep] The overview and the pages, both kept built (PLAN §19.1): a trip between them used to throw
 * one level away and build the other from nothing. They are stacked, the pages on top as the thing
 * stepped back from, and the zoom is one number between them; a level at rest out of sight is not
 * placed, so it is neither drawn nor touched, and it pauses on [LocalPageShown].
 */
@Composable
private fun TimerLevels(
    state: SeekableTransitionState<Level>,
    levels: Transition<Level>,
    shared: SharedTransitionScope,
    /** The level Settings covers, which is the one the zoom stays at while it is open. */
    under: Level,
    /** How far Settings is over the levels, 0 to 1: they drift aside under it, and rest unplaced. */
    covered: () -> Float,
    overviewBuilt: Boolean,
    overview: @Composable (TimeFlight?) -> Unit,
    pages: @Composable (TimeFlight?) -> Unit,
) {
    // Read through a state: the zoom's derived states keep the first closures, and with `under` captured
    // as it was then, Settings opened over the overview zoomed down to the pages under it.
    val underNow by rememberUpdatedState(under)
    val resolve = { at: Level -> if (at == Level.SETTINGS) underNow else at }
    val rest = { at: Level -> if (resolve(at) == Level.OVERVIEW) 1f else 0f }
    // Only the zoom's length, which the transition takes from the animations on it. **Not the picture**:
    // asked to animate to the level a pinch had already carried it to, the transition reset this value
    // and left it there, and the pages stayed drawn over the overview.
    levels.animateFloat(transitionSpec = { ZoomMotion }, label = "zoomLength") { rest(it) }
    // 0 at the pages, 1 at the overview: from where the transition is, which a pinch seeks directly.
    val zoom = remember(state) {
        derivedStateOf {
            val from = rest(levels.currentState)
            val to = rest(levels.targetState)
            if (from == to) from else lerp(from, to, FastOutSlowInEasing.transform(state.fraction))
        }
    }
    // The zoom moving, not any change of level: Settings sliding over woke the hidden level too.
    val moving = { rest(levels.currentState) != rest(levels.targetState) }
    // Under Settings a level is hidden by alpha, not unplaced: unplacing releases every layer in it,
    // and placing it again re-recorded every page as Settings left.
    val visible = { covered() < 1f }
    if (overviewBuilt) {
        // No scope at rest out of sight, so no flight (levelScope): a level offers its time to fly only
        // while it shows or moves. Offered at rest too, both ends were drawn in place, inside their
        // fading levels.
        val scope = levels.levelScope(Level.OVERVIEW, resolve)
        val flight = remember(shared, scope) { scope?.let { TimeFlight(shared, it, moving) } }
        // Moving counts as shown though nothing of the level is seen yet: its time is then the one
        // drawn in flight, and a pinch held at the very start stopped that time's digits.
        val shownState = remember { derivedStateOf { (zoom.value > 0f || moving()) && visible() } }
        val shown by shownState
        Box(Modifier.fillMaxSize().levelLayer(placed = { zoom.value > 0f || moving() }) {
            val scale = lerp(ZoomNear, 1f, zoom.value)
            scaleX = scale
            scaleY = scale
            alpha = if (visible()) zoom.value else 0f
            translationX = -size.width / 4 * covered()
        }) {
            CompositionLocalProvider(LocalPageShown provides shown, LocalPageShownState provides shownState) {
                overview(flight)
            }
        }
    }
    val scope = levels.levelScope(Level.PAGES, resolve)
    val flight = remember(shared, scope) { scope?.let { TimeFlight(shared, it, moving) } }
    val shownState = remember { derivedStateOf { (zoom.value < 1f || moving()) && visible() } }
    val shown by shownState
    Box(Modifier.fillMaxSize().levelLayer(placed = { zoom.value < 1f || moving() }) {
        val scale = lerp(1f, ZoomFar, zoom.value)
        scaleX = scale
        scaleY = scale
        alpha = if (visible()) 1f - zoom.value else 0f
        translationX = -size.width / 4 * covered()
    }) {
        CompositionLocalProvider(LocalPageShown provides shown, LocalPageShownState provides shownState) {
            pages(flight)
        }
    }
}

/**
 * [keep] One level's enter and exit, as AnimatedContent would give it, for a level that is never
 * removed — what the time's flight between a row and its page (TimeFlight) is driven by. Null while
 * the level rests out of sight.
 *
 * **Made anew for each stay**, as AnimatedContent makes a content, because that is the only way back
 * to PreEnter: a transition kept through the rest stays at PostExit and arrives *from* it, which
 * enter and exit animations read as an exit being reversed — the flying time came back through its
 * exit's fade (TimeFlight's `flying`), and a fading layer cuts off what is drawn past its box.
 */
@OptIn(ExperimentalTransitionApi::class)
@Composable
private fun Transition<Level>.levelScope(level: Level, resolve: (Level) -> Level): AnimatedVisibilityScope? {
    if (resolve(currentState) != level && resolve(targetState) != level) return null
    // Whether this stay has been at the level yet: leaving is PostExit only after that.
    val arrived = remember { booleanArrayOf(false) }
    if (resolve(currentState) == level) arrived[0] = true
    val child = createChildTransition(label = "level") { state ->
        when {
            resolve(state) == level -> EnterExitState.Visible
            arrived[0] -> EnterExitState.PostExit
            else -> EnterExitState.PreEnter
        }
    }
    return remember(child) { LevelScope(child) }
}

private class LevelScope(override val transition: Transition<EnterExitState>) : AnimatedVisibilityScope

/** Placed through a layer drawn by [block] while [placed]; otherwise laid out but not placed at all. */
private fun Modifier.levelLayer(placed: () -> Boolean, block: GraphicsLayerScope.() -> Unit): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (placed()) placeable.placeWithLayer(0, 0, layerBlock = block)
        }
    }

/**
 * [keep] Puts [pager] at [page] as it changes. A leaf, so following the page recomposes this and not
 * the pager; and **before the next layout** rather than by a scroll, which lands a frame or two on —
 * by then the time flying down from the overview had the old page's clock to aim at.
 */
@Composable
private fun PagerOpensAt(pager: PagerState, page: () -> Int) {
    val at = page()
    SideEffect { if (at >= 0 && at != pager.currentPage) pager.requestScrollToPage(at) }
}

/** [keep] [content] while [open]: a scope of its own, so what [open] reads recomposes only this. */
@Composable
private fun Gate(open: () -> Boolean, content: @Composable () -> Unit) {
    if (open()) content()
}

/** [keep] A back handler whose [enabled] is read in its own small scope rather than its caller's. */
@Composable
private fun LeafBackHandler(enabled: () -> Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled(), onBack = onBack)
}

/** How long a page asked for may take to be in the list before the request is let go. */
private const val RequestWaitMs = 2_000L

/** Long enough for a layout or two: how long a jump waits for the pager to find its page again. */
private const val RouteSettleMs = 250L

// [dock] How fast a swipe on the pill must be released to go on to the next page rather than back to
// the nearest. The pager's own figure for a swipe on the page, so the two feel the same.
private val PageFling = 400.dp

/**
 * [dock] The timer pages side by side, in [pages]' order (PLAN §18.2).
 *
 * A pager rather than an `AnimatedContent` with slides because a swipe has to follow the finger — be
 * dragged halfway and let go — and a transition can only play once the gesture is over.
 *
 * **And the dock that moves it**, which is why the two live together: the dock's marker follows the
 * pager's position, and the pager only takes a swipe while the dock is up — down, the page is one
 * timer and a stray sideways swipe cannot carry the user off it (§18.2).
 *
 * [shown] is where it opens and [onSettled] reports where it was left, so the page lives in the
 * caller's saved state rather than the pager's.
 */
@Composable
private fun TimerPager(
    pages: List<PagerPage>,
    /**
     * Where a pager opens, and where it is put while the overview is over it (PagerOpensAt). Not read
     * in this body: following it here would recompose the pager on every settle.
     */
    shown: () -> PagerPage,
    onSettled: (PagerPage) -> Unit,
    onOpenSettings: () -> Unit,
    /** [colour] Each timer's seed colour, null for the default scheme (PLAN §18.1). */
    colours: Map<TimerId, Int>,
    /** The pairs whose second holds them, which wear the celebration colour. */
    swapped: Set<TimerId>,
    onSetColour: (TimerId, Int?) -> Unit, // [strip]
    customColours: Map<TimerId, Int>, // [picker]
    onMakeColour: (TimerId, Int) -> Unit, // [picker]
    names: Map<TimerId, String>, // [name]
    onSetName: (TimerId, String?) -> Unit, // [name]
    /**
     * [keep] Per page, so each page's scheme changes in that page's own turn (CatchUp): a scheme is a
     * static local, and all of them changing together recomposed every page in one frame.
     */
    pureBackground: @Composable (TimerId) -> Boolean,
    /** Sees touches ahead of the dock and the pages: the pinch up to the overview. */
    modifier: Modifier = Modifier,
    /** The timer of a kind last shown, which its dock icon goes back to; null if none yet. */
    lastShown: (TimerPage) -> TimerId? = { null },
    /**
     * Off only with many timers on and its dock switched off: then nothing raises a dock, so the pages
     * do not swipe and the overview is the way between them.
     */
    dockEnabled: Boolean = true,
    /** Up to the overview, for every page's corner; null while there is none. */
    onZoomOut: (() -> Unit)? = null,
    /** What carries a page's time to and from its overview row. */
    flight: TimeFlight? = null,
    /** The pages and the overview are part-way between each other: zooming, or held there by a pinch. */
    zooming: () -> Boolean = { false },
    /** Pages asked for from inside a page (another alarm's, a duplicate's): slid to, once in the list. */
    requests: Flow<TimerId> = emptyFlow(),
    content: @Composable (page: PagerPage) -> Unit,
) {
    // [perf] One pager for every list of pages: a timer made or deleted, or the tracker coming or going,
    // changes the list without rebuilding the pages still in it. The pager follows its page by key
    // (HorizontalPager's `key` below); a page gone from under it lands where [shown] says.
    run {
        var route by remember { mutableStateOf<Route?>(null) }
        // After a route, the page the pager is finding again in the full list; until it has, its page
        // number still counts in the route's order.
        var landing by remember { mutableStateOf<Int?>(null) }
        // A jump, a route or a landing counts in the old list's page numbers: none survives a new list.
        val listed = remember { arrayOf(pages) }
        val pagesChanged = listed[0] != pages
        if (pagesChanged) {
            listed[0] = pages
            route = null
            landing = null
        }
        val opening = remember { Snapshot.withoutReadObservation { pages.indexOf(shown()).coerceAtLeast(0) } }
        val pager = rememberPagerState(initialPage = opening) { pages.size }
        val currentPages by rememberUpdatedState(pages)
        /** The full list's page at one of the pager's. */
        fun pageAt(index: Int): Int = route?.order?.get(index) ?: index
        val scope = rememberCoroutineScope()
        val currentOnSettled by rememberUpdatedState(onSettled)
        // [keep] A settle out of sight is the pager being moved, not a swipe: reported, it overwrote the
        // page left under Settings when that page was switched off, and switching it back could not return.
        // [keep] False while the overview or Settings is over the pages: then no page is showing. As a
        // state, read where it is needed: read here, the whole pager re-ran each time Settings covered it.
        val levelShown = LocalPageShownState.current
        LaunchedEffect(pager) {
            // drop(1): the first value is only where it opened. Reporting it would overwrite a page
            // that is being shown in place of another — the stopwatch's, standing in for the tracker
            // while tracking is switched off — and the tracker would be forgotten.
            //
            // By key, from the last layout: while a route comes or goes the page number is briefly in
            // the other list, but a layout's numbers and keys always belong to each other.
            snapshotFlow { pager.layoutInfo.visiblePagesInfo.firstOrNull { it.index == pager.settledPage }?.key }
                .filterNotNull()
                .drop(1)
                .collect { key ->
                    if (levelShown.value) currentPages.firstOrNull { it.timer.value == key }?.let { currentOnSettled(it) }
                }
        }
        // A route ends when its slide has and nothing is still moving the pages: then the pager goes
        // back to the full list, at the page it is on.
        LaunchedEffect(pager) {
            snapshotFlow { route?.takeIf { it.measured && !it.sliding && !pager.isScrollInProgress } }
                .filterNotNull()
                .collect { ended ->
                    landing = ended.order[pager.currentPage.coerceIn(ended.order.indices)]
                    route = null
                }
        }
        LaunchedEffect(pager) {
            snapshotFlow { landing?.takeIf { it == pager.currentPage } }.filterNotNull().collect { landing = null }
        }
        // A page just made (a duplicate, PLAN §22) is in the list a turn or two after it is asked for.
        LaunchedEffect(pager) {
            requests.collectLatest { id ->
                val index = withTimeoutOrNull(RequestWaitMs) {
                    snapshotFlow {
                        currentPages.indexOfFirst { it.timer == id }.takeIf { route == null && landing == null }
                    }.first { it != null && it >= 0 }
                } ?: return@collectLatest
                pager.slideToPage(index)
            }
        }

        // [keep] Kept under the overview, the pager is not opened afresh at the row chosen up there, so
        // it is moved to it while nobody can see. Only then: in view, [shown] changes by the pager's own
        // settling, and during a route its page numbers are not the full list's.
        // And when the list changes: the page in view stays in view, or if it went, the pager goes where
        // a fresh one would have opened.
        Gate({ !levelShown.value || pagesChanged }) {
            PagerOpensAt(pager) { pages.indexOf(shown()).let { page -> route?.order?.indexOf(page) ?: page } }
        }
        val dock = rememberDockState()
        val raised = dock.raised
        // Not composed while fully down, so TalkBack does not find a dock nobody can see.
        val dockShown by remember { derivedStateOf { dock.isUp || raised.value > 0f } }

        LeafBackHandler({ dock.isUp && levelShown.value }) { dock.hide() }

        // [dock] The autohide (§18.2). Restarted by anything done with the dock — every key here — and
        // not counting while a finger is on it, while pages are sliding, or at all under TalkBack.
        // Nor while the levels move, a held pinch included: the dock going down re-measures the page,
        // and the time in flight was left aiming at a clock that had moved. Under the overview it does
        // count, and goes unseen; back on the page in time, it counts afresh.
        // [perf] Watched from inside the effect rather than passed as its keys: as keys they were read in
        // this composition, and `held` and the scroll flag flip at both ends of every swipe, rebuilding
        // the whole pager each time.
        val exploring by rememberUpdatedState(rememberTouchExploration())
        val levelsMoving by rememberUpdatedState(zooming)
        LaunchedEffect(dock, pager) {
            snapshotFlow {
                val counting = dock.isUp && !dock.held && !pager.isScrollInProgress && !exploring &&
                    !levelsMoving()
                Triple(counting, levelShown.value, dock.touches)
            }.collectLatest { (counting, seen, _) ->
                if (!counting) return@collectLatest
                delay(DockAutohideMs)
                dock.autohide(seen)
            }
        }

        // How far below its resting place the dock waits: its own height, its margin and the gesture
        // strip, so it is entirely off screen rather than peeking out from behind the bar.
        val density = LocalDensity.current
        val navigationBarPx = WindowInsets.navigationBars.getBottom(density)

        // [dock] Which arrangement the pages are in, by TimerLayout's own rule, from the window's size
        // rather than a BoxWithConstraints so the pages are not subcomposed for it. Landscape puts the
        // dock beside the controls instead of under them (2026-10-12).
        val window = LocalWindowInfo.current.containerSize
        val sideBySide = with(density) { isSideBySide(window.width.toDp(), window.height.toDp()) }
        // The dock is per kind while the pages are per timer: one icon for every stopwatch, its marker
        // moving only on a swipe that crosses into another kind.
        val kinds = remember(pages) { pages.map { it.kind }.distinct() }
        val kindAt = remember(pages, kinds) { pages.map { kinds.indexOf(it.kind) } }
        // A kind's pages sit together, so a page's place among its kind's is its distance from the first.
        val firstOfKind = remember(pages, kinds) { kinds.map { kind -> pages.indexOfFirst { it.kind == kind } } }
        val countOfKind = remember(pages, kinds) { kinds.map { kind -> pages.count { it.kind == kind } } }
        fun placeInKind(page: Int) = (page - firstOfKind[kindAt[page]]).toFloat()
        SideEffect {
            dock.sideBySide = sideBySide
            dock.destinations = kinds.size
        }

        // [dock] A sideways swipe on the pill, moving the pages as a swipe on the page would: finger
        // left scrolls forward. Released, it settles where the pager's own swipe would — the nearest
        // page, or the next one in the flick's direction. Remembered, because the gesture watcher is
        // keyed on its inputs and a fresh lambda every composition would restart it mid-touch.
        val swipePages: (Float) -> Unit = remember(pager) { { dx -> pager.dispatchRawDelta(-dx) } }
        val settlePages: (Float) -> Unit = remember(pager, pages, density) {
            { speed ->
                val position = pager.currentPage + pager.currentPageOffsetFraction
                val fling = with(density) { PageFling.toPx() }
                val target = when {
                    speed < -fling -> floor(position) + 1
                    speed > fling -> ceil(position) - 1
                    else -> round(position)
                }.toInt().coerceIn(0, pager.pageCount - 1)
                scope.launch(FlingMotion) { pager.animateScrollToPage(target, animationSpec = PageSlide) }
            }
        }

        // Painted, because the room a page gives up is outside every page: without this the window's
        // own launch-theme colour shows through under the raised dock. [colour] And now **the only
        // background the pages have**: their Scaffolds are transparent, so this blend is what a swipe
        // between two tinted timers shows — one tint becoming the other, not two meeting at an edge.
        //
        // [dock] Provided to everything below, so each page's controls row can register itself as the
        // dock's handle, and the dock and chevron as the dock.
        // [colour] Each page's scheme, animated, in page order (PLAN §18.1). One per page rather than one
        // for the page in view, because during a swipe two are on screen at once and the dock wears the
        // blend of both. Keyed by timer: by position, a page deleted would hand every page after it its
        // neighbour's scheme, and each would fade across to its own.
        val schemes = pages.map {
            key(it.timer) { timerColorScheme(colours[it.timer], pureBackground(it.timer), swapped = it.timer in swapped) }
        }

        // [colour] A dock tap's jump while it runs (from page, to page, in the pager's numbers), so the
        // dock and the background blend straight from one to the other rather than through every page
        // between (schemeBlend).
        var jump by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var jumping by remember { mutableStateOf<Job?>(null) }
        if (pagesChanged) {
            jump = null
            SideEffect { jumping?.cancel() }
        }
        // Where the pager is, in the full list's pages: the two either side and how far between. While
        // a route comes or goes, the one page known to be showing.
        val seen: (Pair<Int, Int>?) -> SchemeBlend = { across ->
            val r = route
            val known = landing ?: r?.from?.takeIf { !r.measured }
            if (known != null) {
                SchemeBlend(known, known, 0f)
            } else {
                val at = schemeBlend(pager.currentPage + pager.currentPageOffsetFraction, pager.pageCount, across)
                SchemeBlend(pageAt(at.from), pageAt(at.to), at.t)
            }
        }
        val blend: () -> SchemeBlend = { seen(jump) }

        CompositionLocalProvider(
            LocalDockState provides dock,
            LocalZoomOut provides onZoomOut,
            LocalTimeFlight provides flight,
        ) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    // [colour] The room under a raised dock belongs to no page, so it takes the blend
                    // of the two either side of the swipe — read in the draw phase, so a swipe repaints
                    // it and recomposes nothing. Otherwise a coloured page would end in a strip of the
                    // default background just above the dock.
                    .drawBehind {
                        val mix = blend()
                        drawRect(lerp(schemes[mix.from].background, schemes[mix.to].background, mix.t))
                    }
                    // [dock] Taps that close it, swipes that move it, and sideways swipes on the pill
                    // that turn the pages.
                    .then(
                        if (dockEnabled) Modifier.dockGestures(dock, onSwipePages = swipePages, onSwipePagesEnd = settlePages)
                        else Modifier,
                    ),
            ) {
                val pageBody: @Composable (Int, Boolean, Boolean) -> Unit = { index, current, shown ->
                    // [colour] The page's own scheme, its sheets included: a bottom sheet inherits the
                    // composition's theme, so choosing a colour recolours the sheet as well as the page.
                    //
                    // [strip] And the page's own colour, for whatever on it chooses one: the pager is
                    // what knows which timer each page is, so no screen has to be told.
                    val timerId = pages[index].timer
                    val timerColour = TimerColour(
                        colour = colours[timerId],
                        onSet = { colour -> onSetColour(timerId, colour) },
                        custom = customColours[timerId], // [picker]
                        onMake = { colour -> onMakeColour(timerId, colour) },
                    )
                    // [name] And its name, the same way.
                    val timerName = TimerName(
                        name = names[timerId],
                        label = stringResource(pages[index].kind.labelRes),
                        onSet = { name -> onSetName(timerId, name) },
                    )
                    MaterialTheme(colorScheme = schemes[index]) {
                        CompositionLocalProvider(
                            LocalTimerColour provides timerColour,
                            LocalTimerName provides timerName,
                            // The page in view only: the pager composes its neighbours ahead of time,
                            // and their clocks flew in from off screen.
                            LocalFlyingTimer provides timerId.takeIf { current },
                            LocalPageShown provides (shown && levelShown.value), // [keep] read per page
                        ) {
                            content(pages[index])
                        }
                    }
                }

                // [keep] Every page stays built (PLAN §19). A page the pager lets go of is built again from
                // nothing when it comes back, and a dock jump brings several at once. Raised to all of them
                // a step a frame while nothing moves, so launch does not build every page in its first frame.
                var keptAround by remember { mutableIntStateOf(1) }
                // Keyed on the count too: a timer made after the loop ended has to be kept as well.
                LaunchedEffect(pager, dock, pages.size) {
                    while (keptAround < pages.size) {
                        snapshotFlow {
                            !pager.isScrollInProgress && jump == null && !dock.held &&
                                (raised.value == 0f || raised.value == 1f)
                        }.first { it }
                        keptAround++
                        withFrameNanos {}
                        withFrameNanos {}
                    }
                }
                // Where the dock last came to rest. A page off screen yields only that, so the dock's motion
                // re-measures the page in view rather than every page kept.
                var restingRaise by remember { mutableFloatStateOf(raised.value) }
                LaunchedEffect(dock) {
                    snapshotFlow { raised.value }.filter { it == 0f || it == 1f }.collect { restingRaise = it }
                }
                // By key: while a route comes or goes, the layout's page numbers belong to the other list.
                val onScreen by remember { derivedStateOf { pager.layoutInfo.visiblePagesInfo.map { it.key }.toSet() } }

                HorizontalPager(
                    state = pager,
                    userScrollEnabled = dock.isUp,
                    beyondViewportPageCount = keptAround, // [keep]
                    key = { pages[pageAt(it)].timer.value },
                    modifier = Modifier.fillMaxSize(),
                ) { slot ->
                    val index = pageAt(slot)
                    val id = pages[index].timer.value
                    // Before the first layout nothing is on screen yet, and the opening page would start blank.
                    val shown by remember(id, slot) {
                        derivedStateOf { id in onScreen || (onScreen.isEmpty() && slot == pager.currentPage) }
                    }
                    Box(
                        // Portrait only: beside the clock the controls make room sideways (DockHandle).
                        Modifier.fillMaxSize().yieldBottom(DockSpace) {
                            when {
                                sideBySide -> 0f
                                shown -> raised.value
                                else -> restingRaise
                            }
                        },
                    ) {
                        pageBody(index, slot == pager.currentPage, shown)
                    }
                }

                if (dockEnabled && dockShown) {
                    Dock(
                        // [name] A named timer is announced by its name, then its kind — the one place a
                        // name reaches before stage 13 gives it a visible home.
                        // A kind with one timer is announced by that timer's name; with several, an icon
                        // stands for them all and is only the kind.
                        // The kind being shown says which of its timers, as the dots do.
                        destinations = kinds.mapIndexed { k, kind ->
                            val label = stringResource(kind.labelRes)
                            val settled = pageAt(pager.settledPage.coerceIn(0, pager.pageCount - 1))
                            val single = pages.singleOrNull { it.kind == kind }
                            val named = single?.let { names[it.timer] }
                            DockDestination(
                                kind.icon,
                                when {
                                    named != null -> stringResource(R.string.dock_named, named, label)
                                    single == null && kindAt[settled] == k -> stringResource(
                                        R.string.dock_place_in_kind,
                                        label,
                                        placeInKind(settled).toInt() + 1,
                                        countOfKind[k],
                                    )
                                    else -> label
                                },
                            )
                        },
                        // The colours stay per page: a swipe from one stopwatch to the next still
                        // carries the dock from one's colour to the other's.
                        schemes = schemes, // [colour]
                        blend = blend, // [colour]
                        position = {
                            val at = seen(null)
                            lerp(kindAt[at.from].toFloat(), kindAt[at.to].toFloat(), at.t)
                        },
                        // Which of its kind's timers this is. Within a kind the light slides with the
                        // swipe; crossing into another, one kind's dots go before the next one's come,
                        // so the two rows never show at once.
                        dots = {
                            val at = seen(null)
                            val from = kindAt[at.from]
                            val to = kindAt[at.to]
                            if (from == to) {
                                listOf(DockDots(countOfKind[from], lerp(placeInKind(at.from), placeInKind(at.to), at.t), 1f))
                            } else {
                                listOf(
                                    DockDots(countOfKind[from], placeInKind(at.from), (1f - 2 * at.t).coerceIn(0f, 1f)),
                                    DockDots(countOfKind[to], placeInKind(at.to), (2 * at.t - 1f).coerceIn(0f, 1f)),
                                )
                            }
                        },
                        hasDots = { countOfKind[it] > 1 },
                        onSelect = { kindIndex ->
                            val here = landing
                                ?: route?.let { if (it.measured) pageAt(pager.currentPage) else it.from }
                                ?: pager.currentPage
                            val target = dockTarget(kinds[kindIndex], here, pages, lastShown)
                            // **The dock stays up** (the user's call, 2026-10-12): a tap is not proof
                            // of having chosen — the user may only be peeking at the next page — so
                            // intent is not inferred, and the autohide is what puts it away.
                            //
                            // [colour] Remembered as a jump while it runs, so the colours go straight
                            // from here to there (schemeBlend); cleared however it ends, a swipe that
                            // interrupts it included.
                            jumping?.cancel()
                            val made = routeOrder(here, target, pages, lastShown)?.let { Route(it, here, target) }
                            val across = if (made != null) {
                                route = made
                                made.order.indexOf(here) to made.order.indexOf(target)
                            } else {
                                // A tap mid-route that needs none goes back to the full list first.
                                if (route != null) {
                                    route = null
                                    landing = here
                                }
                                here to target
                            }
                            jump = across
                            jumping = scope.launch {
                                try {
                                    // Bounded, so a page the pager somehow fails to find again cannot
                                    // hold the jump forever.
                                    withTimeoutOrNull(RouteSettleMs) {
                                        if (made != null) {
                                            snapshotFlow { pager.currentPage }.first { it == across.first }
                                        } else {
                                            snapshotFlow { landing }.first { it == null }
                                        }
                                    }
                                    made?.measured = true
                                    pager.slideToPage(across.second) // [clock]
                                } finally {
                                    // Only its own: a later tap's jump may already have replaced it.
                                    if (jump === across) jump = null
                                    made?.sliding = false
                                }
                            }
                        },
                        onOpenSettings = onOpenSettings,
                        modifier = if (sideBySide) {
                            // [dock] Beside the controls, lined up with the page's own margin on the
                            // side the user opened it from, in the room DockHandle has them give up.
                            // Still rises from the bottom edge, so it lives where it does in portrait.
                            Modifier
                                .align(
                                    if (dock.side == DockSide.Start) Alignment.BottomStart
                                    else Alignment.BottomEnd,
                                )
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(
                                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                                    ),
                                )
                                .padding(horizontal = DockPageMargin)
                                .padding(bottom = DockBesideControls)
                                .graphicsLayer {
                                    translationY = (1f - raised.value) *
                                        (size.height + DockBesideControls.toPx() + navigationBarPx)
                                }
                        } else {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(bottom = DockMargin)
                                // Rises out of the bottom edge rather than fading in, so it is
                                // somewhere: down there, under the page, and a swipe down will put it
                                // back.
                                .graphicsLayer {
                                    translationY = (1f - raised.value) *
                                        (size.height + DockMargin.toPx() + navigationBarPx)
                                }
                        },
                    )
                }

                // Last, so it is over both the page and the dock. Sits in the strip under the controls
                // (their 32dp bottom padding) with its 48dp touch area reaching down into the gesture
                // strip rather than up into the play button; Android only takes swipes there. Rides up
                // by exactly what the page gives up, so it stays in that strip — just above the dock.
                //
                // [dock] Beside the clock nothing rises, so it stays where it is, in the centre of the
                // strip, and only turns over (the user's call, 2026-10-12). Travelling sideways with
                // the controls was tried first: it made the chevron look like part of the controls
                // rather than the screen's fixed handle.
                if (dockEnabled) {
                    DockChevron(
                        raised = { raised.value },
                        onClick = dock::toggle,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .offset(y = ChevronDrop)
                            .graphicsLayer {
                                if (!sideBySide) translationY = -DockSpace.toPx() * raised.value
                            },
                    )
                }
            }
        }
    }
}

/**
 * Asks for `POST_NOTIFICATIONS`, once, on the first launch that could use it.
 *
 * This was originally deferred to the first time a stopwatch started, on the theory that a permission
 * dialog means more when the thing it is for is imminent. Testing on a real device killed that idea
 * twice over. It is not what people expect — a prompt at first launch is the familiar shape — and,
 * worse, it broke the first run every time: the dialog is still up when the service tries to post, so
 * that post goes nowhere, and granting the permission a second later changes nothing about the
 * stopwatch, so there is no state change to trigger another attempt. The first stopwatch of a fresh
 * install silently had no notification and every one after it worked.
 *
 * Asking at launch removes the race. [NotificationController.refresh] closes the remaining hole, for
 * a user who grants the permission from system settings later.
 *
 * Draws nothing. It is a composable only because that is where the permission launcher lives.
 */
@Composable
private fun NotificationPermissionRequest(container: AppContainer, settings: Settings) {
    // The permission does not exist below API 33; there, notifications are granted at install and
    // there is nothing to ask for.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED

    // A refusal is not an error state to handle: the service runs either way and the stopwatch is
    // unaffected, the notification is simply never seen. The setting stays on so that granting the
    // permission later in system settings just works. A *grant* does need acting on, though — see
    // NotificationController.refresh.
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { wasGranted ->
            if (wasGranted) container.refreshNotifications()
        },
    )

    val shouldAsk = !granted &&
        settings.notificationEnabled &&
        !settings.notificationPermissionRequested

    LaunchedEffect(shouldAsk) {
        if (!shouldAsk) return@LaunchedEffect
        // Recorded before the dialog rather than after: the user may dismiss it without answering,
        // and that still counts as having been asked. Otherwise every start would ask again.
        container.scope.launch { container.settings.setNotificationPermissionRequested() }
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

class MainActivity : ComponentActivity() {

    /**
     * [s8b] Asks, through the system's own dialog, to be exempt from battery optimisation (PLAN §5.1
     * item 3) — on turning screen tracking on, and only if not already exempt.
     *
     * The tracker is the one feature that needs the process alive to be correct at all: a killed
     * process misses screen events. On a Xiaomi this exemption is the main defence. Declining is
     * respected — the tracker still runs, and is simply more likely to be interrupted.
     */
    @SuppressLint("BatteryLife") // the permission exists for exactly this; see the manifest note
    private fun askToRunInBackground() {
        val power = getSystemService(PowerManager::class.java)
        if (power.isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(
                // Qualified: `Settings` in this file is the app's own.
                Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData("package:$packageName".toUri()),
            )
        } catch (e: ActivityNotFoundException) {
            // Some builds strip the dialog. Nothing to fall back to that is not a nag.
            Log.w("MainActivity", "Battery optimisation dialog unavailable", e)
        }
    }

    /**
     * [s8i] Opens the system page where Usage access is granted or withdrawn — both directions, since
     * the app cannot change it itself. Aimed at this app first; some builds refuse the package data,
     * and the plain list is the fallback rather than nothing.
     */
    private fun openUsageAccess() {
        try {
            startActivity(ScreenHistory.settingsIntent(this))
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e: ActivityNotFoundException) {
                Log.w("MainActivity", "Usage access settings unavailable", e)
            }
        }
    }

    /**
     * Coming back to the app expires an earlier swipe-away of the notification.
     *
     * In onStart rather than onCreate so it covers returning to an activity that was only stopped,
     * which is the common case — the user dismissed the notification, carried on, and came back.
     */
    override fun onStart() {
        super.onStart()
        (application as StopwatchApp).container.let { container ->
            // Every timer's: brings back what was swiped away, and repairs a chain of alarms broken by
            // a force-stop, the one thing that both drops an alarm and can only be undone by the user
            // arriving here (PLAN §13.9c).
            container.onAppOpened()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // Otherwise three-button navigation gets the system's scrim: near-solid white in light mode, over
        // a page tinted in its timer's colour. In dark mode the scrim is dark and hides on the page.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)

        val container = (application as StopwatchApp).container

        setContent {
            // Nothing is composed until the stored settings arrive from disk. That read is one
            // frame or two, and the window is already painted with the launch theme's DayNight
            // background underneath, so the wait is invisible.
            //
            // Composing with defaults and correcting afterwards would be visible: the theme's
            // surface colours animate on change, so a corrected value would play the fade on every
            // cold start. Holding here is what makes that animation mean "you just changed this".
            val settings by container.settingsState.collectAsStateWithLifecycle() // [review] the one source
            // Followed so the pages recompose when a timer is made, removed or moved (stage 13 step 3d).
            val registry by container.timers.all.collectAsStateWithLifecycle()
            // The pairs whose second holds them, and so wear the celebration colour (swappedAccents).
            // Derived, so only a change of holder recomposes, not every start and pause of every timer.
            val engineStates = container.engine.states.collectAsStateWithLifecycle()
            val swappedPairs by remember {
                derivedStateOf {
                    engineStates.value
                    registry.filter { it.kind == TimerKind.PAIR && (it as? TimerRuntime.Dual)?.secondHolds == true }
                        .map { it.id }
                        .toSet()
                }
            }

            // The pager's restored page number counts the user's own timers: with only the built-ins listed
            // it is another timer's, and the pager would keep to that one once the rest arrived.
            val timersRead by container.timers.read.collectAsStateWithLifecycle()

            settings?.takeIf { timersRead }?.let { loaded ->
                // Shared, so a timer's time can fly between its overview row and its page (TimeFlight).
                // Painted, because mid-zoom the arriving level is still half faded and the window's
                // launch-theme grey showed through round the edges of the shrinking page.
                // [keep] Not given pure background: a root scheme changing recomposes the whole app, hidden
                // pages included, on every frame of its fade. Each level wears its own; this paints the gap.
                StopwatchTheme { val backdrop = rootBackdrop(loaded.pureBackground); SharedTransitionLayout(
                    modifier = Modifier.drawBehind { drawRect(backdrop.value) },
                ) {
                    // Every page in the user's order, then the ones that are on. With none on, the egg.
                    val order = remember(loaded.pageOrder) { orderedPages(loaded.pageOrder) }
                    val pages = remember(order, loaded.pagesOff, loaded.screenTracking, loaded.timersOff, registry) {
                        order.filter { it.isOn(loaded, registry) }.ifEmpty { listOf(TimerPage.EGG) }
                    }
                    val timerPages = remember(
                        pages, registry, loaded.pagesOff, loaded.screenTracking, loaded.timersOff,
                        loaded.manyTimers, loaded.severalAlarms, loaded.sortAlarms, loaded.alarms,
                    ) { pagerPages(pages, registry, loaded) }
                    val navigation = rememberNavigation(timerPages, registry, loaded.manyTimers)
                    // [keep] The settings as the timer levels have them (CatchUp): under Settings a
                    // change reaches them a reader a frame, not every hidden page in the switch's frame.
                    // Settings itself reads `loaded`; under it, the levels read this.
                    val levelSettings = remember { CatchUp(loaded) }
                    // Touches on Settings, so the turns wait until it has been left alone.
                    val settingsStill = remember { Stillness() }
                    LaunchedEffect(levelSettings) {
                        levelSettings.follow(container.settingsState.filterNotNull(), { navigation.settingsOpen }, settingsStill)
                    }
                    val levelLoaded = levelSettings.take("levels")

                    // The overview's + on the alarms: an alarm is made with a time, so the wheel first.
                    var addingAlarm by rememberSaveable { mutableStateOf(false) }
                    val level = navigation.level
                    // Read once for the lambdas below, which are not composable and cannot ask for a string.
                    val resources = LocalResources.current
                    val pageLabels = remember(resources) {
                        TimerPage.entries.associateWith { resources.getString(it.labelRes) }
                    }
                    // [keep] The pager's list under Settings: it only grows, a page a frame (softStep),
                    // and a page switched off is kept until Settings closes, in case it comes back on.
                    var softPages by remember { mutableStateOf<List<PagerPage>?>(null) }
                    val currentTimerPages by rememberUpdatedState(timerPages)
                    LaunchedEffect(navigation.settingsOpen) {
                        if (!navigation.settingsOpen) {
                            softPages = null
                            return@LaunchedEffect
                        }
                        softPages = currentTimerPages
                        snapshotFlow { currentTimerPages }.collectLatest { live ->
                            while (true) {
                                val held = softPages ?: break
                                val next = softStep(held, live)
                                if (next == held) break
                                settingsStill.await()
                                withFrameNanos {}
                                softPages = next
                            }
                        }
                    }
                    val levelPages = softPages ?: timerPages
                    // The egg keeps its dock whatever the switch says: it is all there is to look at.
                    val dockEnabled = !levelLoaded.manyTimers || levelLoaded.manyTimersDock ||
                        levelPages.all { it.kind == TimerPage.EGG }

                    // [polish] Where each timer screen's own remembered state waits while another
                    // one is showing. A screen that is not being drawn has left the composition, and
                    // leaving takes every `rememberSaveable` inside it along — so without this, coming
                    // back from the pair reset the stopwatch to its defaults (lap list, open).
                    //
                    // **This knows nothing about what is inside.** Each slot is a key and whatever the
                    // screen under it chose to remember: the stopwatch keeps which list and whether
                    // it is open, and a countdown will keep no lap flag because it will never declare
                    // one. One key per timer, not per flag — which is what keeps this file from
                    // turning into a register of every screen's fields.
                    val screenStates = rememberSaveableStateHolder()

                    NotificationPermissionRequest(container = container, settings = loaded)

                    // Settings arrives from the right and leaves the same way, so the two screens
                    // keep a fixed relationship to each other — settings is *over there*, and going
                    // back puts it back. The stopwatch underneath drifts only a quarter as far, the
                    // parallax that reads as one screen sliding over another rather than two
                    // unrelated screens being swapped. [keep] Settings is a layer over the levels,
                    // both kept built, so its z-index is fixed rather than chosen per direction.
                    //
                    // The overview and the pages are levels rather than neighbours, so they zoom
                    // instead of sliding: going up, the page shrinks away into the list, which settles
                    // from slightly nearer — both moving the way a rising camera would move them. The
                    // page stays on top both ways, as the thing being stepped back from. The time itself
                    // does not zoom: it flies between the row and the clock (TimeFlight, §9c.4).
                    //
                    // Seekable, so a pinch can hold the zoom part-way under the fingers; every other
                    // change of level just animates to it.
                    val zoom = rememberLevelZoom(level, onLevel = navigation::zoomTo)
                    val levels = zoom.state
                    // Out here, so the overview's scroll outlives the overview leaving the composition.
                    val overviewList = rememberLazyListState()
                    // The page is the focused state and the overview a level stepped up to, so back
                    // undoes the step: from the overview, down to the page it came from — following the
                    // gesture as a spread does, and settling back if the gesture is withdrawn. From a
                    // page, back leaves the app.
                    zoom.BackHandler(to = Level.PAGES, enabled = level == Level.OVERVIEW)
                    // [keep] Built on the first trip up, or a pinch towards it, and kept after (TimerLevels).
                    var overviewBuilt by remember { mutableStateOf(false) }
                    val wantsOverview = level == Level.OVERVIEW || levels.targetState == Level.OVERVIEW
                    SideEffect { if (wantsOverview) overviewBuilt = true }
                    val levelTransition = rememberTransition(levels, label = "settingsPanel")
                    // [keep] 0 with Settings away, 1 with it over the levels. Read only in layout and
                    // draw, so the slide recomposes nothing. **Drawn from where the transition is**, as
                    // the zoom is (PLAN §19.2), not from an animation on it: asked to animate to the level
                    // it was already at (Settings opened and closed before the slide began), the
                    // transition reset that value to 1 and left it, and Settings stayed over the pages.
                    // The animation stays only to give the transition its length.
                    levelTransition.animateFloat(transitionSpec = { PanelSlide }, label = "settingsLength") {
                        if (it == Level.SETTINGS) 1f else 0f
                    }
                    val settingsOver = remember(levels) {
                        derivedStateOf {
                            val from = if (levelTransition.currentState == Level.SETTINGS) 1f else 0f
                            val to = if (levelTransition.targetState == Level.SETTINGS) 1f else 0f
                            if (from == to) from else lerp(from, to, FastOutSlowInEasing.transform(levels.fraction))
                        }
                    }
                    // [keep] Built on the first trip and kept after, as the overview is: swapped in and
                    // out, opening it threw every page away and closing it built them all again (§19).
                    var settingsBuilt by remember { mutableStateOf(false) }
                    SideEffect { if (navigation.settingsOpen) settingsBuilt = true }
                    val settingsShown = remember { derivedStateOf { navigation.settingsOpen || settingsOver.value > 0f } }
                    // [keep] The pager's two composable lambdas, kept the same objects: written inline,
                    // each recompose of this body handed over a changed one, and every page slot and
                    // every page's scheme re-ran on each Settings open, close and zoom.
                    // In view the pager moves only by its own slides, so a page asked for goes to it.
                    val pageRequests = remember { MutableSharedFlow<TimerId>(extraBufferCapacity = 1) }
                    val openAlarm: (TimerId) -> Unit = remember { { id -> pageRequests.tryEmit(id) } }
                    val pageContent: @Composable (PagerPage) -> Unit = remember(registry, pageLabels) {
                        @Composable { pagerPage ->
                            CompositionLocalProvider(LocalOpenAlarm provides openAlarm) {
                                TimerPageContent(pagerPage, levelSettings, container, screenStates, registry, pageLabels)
                            }
                        }
                    }
                    val pureOf: @Composable (TimerId) -> Boolean = remember {
                        @Composable { id -> levelSettings.take("scheme" to id.value).pureBackground }
                    }
                    Box(Modifier.fillMaxSize()) {
                        val overviewLevel: @Composable (TimeFlight?) -> Unit = { flight ->
                            val loaded = levelSettings.take("overview") // [keep] its turn, not the live one
                            val states by container.engine.states.collectAsStateWithLifecycle()
                            // [keep] The rows' inputs and the rows they made: made afresh on every recompose
                            // of this lambda, the rows never equalled the last ones, and every row recomposed
                            // on each Settings open, close and zoom.
                            val groupsMade = remember { arrayOfNulls<Any?>(2) }
                            // [keep] Its own scheme, so pure black reaches it in its own turn: from the
                            // root theme, the switch recomposed the whole app at once (rootBackdrop).
                            MaterialTheme(colorScheme = timerColorScheme(null, loaded.pureBackground)) {
                            CompositionLocalProvider(LocalTimeFlight provides flight) { OverviewScreen(
                                // Every kind, the ones switched off included: edit mode shows them.
                                // Not while it rests under the pages: every start and lap down there
                                // would rebuild a list nobody is looking at.
                                allGroups = whileShown {
                                    val inputs = listOf(registry, order, states, loaded, pages)
                                    if (groupsMade[0] != inputs) {
                                        groupsMade[0] = inputs
                                        groupsMade[1] = overviewGroups(
                                            timers = registry,
                                            kinds = order.map { TimerKind.valueOf(it.name) },
                                            states = states,
                                            settings = loaded,
                                            isOn = { loaded.isOn(it.id, it.kind) },
                                            iconOf = { TimerPage.valueOf(it.name).icon },
                                            labelOf = { pageLabels.getValue(TimerPage.valueOf(it.name)) },
                                            kindOn = { TimerPage.valueOf(it.name).isOn(loaded, registry) },
                                        ) + if (pages == listOf(TimerPage.EGG)) {
                                            // Every page off: the egg is all there is, so the list holds it too.
                                            listOf(eggGroup(TimerId("egg"), TimerPage.EGG.icon, pageLabels.getValue(TimerPage.EGG)))
                                        } else {
                                            emptyList()
                                        }
                                    }
                                    @Suppress("UNCHECKED_CAST")
                                    groupsMade[1] as List<OverviewGroup>
                                },
                                timeSource = container.timeSource,
                                pureBackground = loaded.pureBackground,
                                onOpen = { id -> navigation.open(id) },
                                onControl = container::quickControl,
                                onSetOn = { id, on ->
                                    container.setTimerEnabled(id, on)
                                    if (on && container.timers[id]?.kind == TimerKind.SCREEN) askToRunInBackground() // [s8b]
                                },
                                onReorder = container::reorderTimers,
                                // Stays up here: the new row arriving in its group is the answer.
                                onAdd = { kind ->
                                    if (kind == TimerKind.ALARM) {
                                        addingAlarm = true
                                    } else {
                                        container.scope.launch {
                                            container.settings.addTimer(kind, container.timeSource.wallClockMs())
                                        }
                                    }
                                },
                                onDelete = { id -> container.deleteTimer(id) },
                                onOpenSettings = { navigation.openSettings() },
                                onSetGroupOn = { group, on -> container.changeAlarms { setGroupOn(group, on) } },
                                onMoveToGroup = { id, to, undoJoin -> container.changeAlarms { moveToGroup(id, to, undoJoin) } },
                                onDeleteGroup = { group -> container.changeAlarms { deleteGroup(group) } },
                                listState = overviewList,
                                // Read as the overview arrives, while the level it is leaving is still
                                // the current one: from a page, that page's timer is kept in view.
                                focus = whileShown { navigation.page.timer.takeIf { levels.currentState == Level.PAGES } },
                                // Spreading goes back down to the page it came up from: two fingers
                                // land too far apart to say which row they mean.
                                // [keep] Remembered: made anew, it never equalled the last one, and the
                                // overview could not skip a single recompose of the body above it.
                                modifier = remember(zoom) {
                                    Modifier.pinchBetweenLevels(zoom, closing = false, to = Level.PAGES)
                                },
                            ) }
                            if (addingAlarm) {
                                AlarmTimeSheet(
                                    onClosed = { addingAlarm = false },
                                    onSet = { hour, minute -> container.changeAlarms { add(hour, minute) } },
                                    timeSource = container.timeSource,
                                )
                            }
                            }
                        }
                        // Away, it stays placed (unplacing releases its layers) but is off the right
                        // edge, where it takes no touch, and transparent, so it is not drawn.
                        if (settingsBuilt || navigation.settingsOpen) Box(
                            // The watcher after the layer, so it moves off screen with it.
                            Modifier.zIndex(1f).fillMaxSize().graphicsLayer {
                                translationX = size.width * (1f - settingsOver.value)
                                alpha = if (settingsOver.value > 0f) 1f else 0f
                            }.watchTouches(settingsStill),
                        ) { CompositionLocalProvider(LocalPageShown provides settingsShown.value, LocalPageShownState provides settingsShown) {
                            // Composed anew on each open, so it is the newest handler and comes before
                            // any the pages underneath registered.
                            if (navigation.settingsOpen) BackHandler { navigation.closeSettings() }
                            // Held while away: the page it would wear, a pair's swap or any settings
                            // write would otherwise recompose all of Settings out of sight.
                            val settingsFor = whileShown { navigation.page.timer }
                            val settingsSwapped = whileShown { settingsFor in swappedPairs }
                            val settingsNow = whileShown { loaded }
                            // [s8i] A system permission, not a stored setting, so it is asked of the
                            // system — again on every resume, because the only way to change it is
                            // to leave for the system page and come back.
                            var usageAccess by remember { mutableStateOf(container.screenHistory.permitted()) }
                            LifecycleResumeEffect(Unit) {
                                usageAccess = container.screenHistory.permitted()
                                onPauseOrDispose {}
                            }
                            // [colour] In the colours of the timer it slid over (PLAN §18.1, the user's
                            // call): it is opened *from* that timer, by a gear on a dock that already
                            // wears the timers' colours.
                            MaterialTheme(
                                colorScheme = timerColorScheme(
                                    settingsNow.colours[settingsFor],
                                    settingsNow.pureBackground,
                                    swapped = settingsSwapped,
                                ),
                            ) {
                                SettingsScreen(
                                    usageAccess = usageAccess, // [s8i]
                                    onOpenUsageAccess = ::openUsageAccess, // [s8i]
                                    settings = settingsNow,
                                    // Launched on the application scope, not a composition scope: the
                                    // write must finish even though the composable that asked for it is
                                    // about to be recomposed or left behind.
                                    onSetPureBackground = { enabled ->
                                        container.scope.launch {
                                            container.settings.setPureBackground(enabled)
                                        }
                                    },
                                    onSetNotificationEnabled = { enabled ->
                                        container.scope.launch {
                                            container.settings.setNotificationEnabled(enabled)
                                        }
                                    },
                                    // The tint the page's scheme has before pure black flattens it, as
                                    // the name field's card takes it.
                                    pageSegment = timerColorSchemeTarget(
                                        settingsNow.colours[settingsFor],
                                        pureBackground = false,
                                        swapped = settingsSwapped,
                                    ).surfaceContainerHigh,
                                    pageSegmentLifted = timerColorSchemeTarget(
                                        settingsNow.colours[settingsFor],
                                        pureBackground = false,
                                        swapped = settingsSwapped,
                                    ).surfaceContainerHighest,
                                    // [keep] Kept until its inputs change: a new list each recompose of the
                                    // body re-ran every row of it on each open and close.
                                    pages = remember(order, settingsNow, registry, pageLabels) {
                                        order.map { listed ->
                                            PageRow(
                                                kind = TimerKind.valueOf(listed.name),
                                                icon = listed.icon,
                                                title = pageLabels.getValue(listed),
                                                on = listed.isOn(settingsNow, registry),
                                            )
                                        }
                                    },
                                    onSetPageOn = { kind, on ->
                                        container.setPageOn(kind, on)
                                        if (kind == TimerKind.SCREEN && on) askToRunInBackground() // [s8b]
                                    },
                                    onReorderPages = container::setPageOrder,
                                    onSetManyTimers = container::setManyTimers,
                                    onSetRingFor = { ms -> container.scope.launch { container.settings.setRingFor(ms) } },
                                    onSetAlarmRingFor = { ms -> container.scope.launch { container.settings.setAlarmRingFor(ms) } },
                                    onSetSnooze = { ms -> container.scope.launch { container.settings.setSnooze(ms) } },
                                    onSetRisingVolume = { enabled -> container.scope.launch { container.settings.setRisingVolume(enabled) } },
                                    onSetPreviewMuted = { muted -> container.scope.launch { container.settings.setPreviewMuted(muted) } },
                                    onSetAnnoyingAlarms = { enabled -> container.scope.launch { container.settings.setAnnoyingAlarms(enabled) } },
                                    onSetPhotoColours = { colours -> container.scope.launch { container.settings.setPhotoColours(colours) } },
                                    onSetFinishTrack = { enabled -> container.scope.launch { container.settings.setFinishTrack(enabled) } },
                                    onSetManyTimersDock = { enabled ->
                                        container.scope.launch { container.settings.setManyTimersDock(enabled) }
                                    },
                                    onSetSeveralAlarms = { enabled ->
                                        container.scope.launch { container.settings.setSeveralAlarms(enabled) }
                                    },
                                    onSetSortAlarms = { enabled ->
                                        container.scope.launch { container.settings.setSortAlarms(enabled) }
                                    },
                                    onSetWeekFlipped = { enabled ->
                                        container.scope.launch { container.settings.setScreenWeekFlipped(enabled) }
                                    },
                                    // [flip] Count a lit screen and pop up on unlock moved to the
                                    // tracker's back side (PLAN §18.1).
                                    onBack = { navigation.closeSettings() },
                                )
                            }
                        } }
                        TimerLevels(
                            state = levels,
                            levels = levelTransition,
                            shared = this@SharedTransitionLayout,
                            under = navigation.underSettings,
                            covered = { settingsOver.value },
                            overviewBuilt = levelLoaded.manyTimers && overviewBuilt,
                            overview = overviewLevel,
                        ) { flight ->
                            val loaded = levelLoaded // [keep] the pager's turn (CatchUp)
                            // [dock] The three pages below are unchanged apart from moving into the
                            // pager. The gear and the zoom-out button have left them for the dock.
                            TimerPager(
                                pages = levelPages,
                                shown = { navigation.page },
                                onSettled = { navigation.settled(it) },
                                onOpenSettings = { navigation.openSettings() },
                                colours = loaded.colours, // [colour]
                                swapped = swappedPairs,
                                // [strip] The one place a colour is written: every page's strip comes
                                // here through LocalTimerColour.
                                onSetColour = { timerId, colour ->
                                    container.scope.launch { container.settings.setColour(timerId, colour) }
                                },
                                customColours = loaded.customColours, // [picker]
                                onMakeColour = { timerId, colour ->
                                    container.scope.launch { container.settings.setCustomColour(timerId, colour) }
                                },
                                names = loaded.names, // [name]
                                onSetName = { timerId, name ->
                                    container.scope.launch { container.settings.setName(timerId, name) }
                                },
                                pureBackground = pureOf, // [colour]
                                lastShown = { kind -> navigation.lastShown(kind) },
                                dockEnabled = dockEnabled,
                                onZoomOut = if (loaded.manyTimers) { { navigation.zoomOut() } } else null,
                                flight = flight,
                                modifier = remember(zoom, loaded.manyTimers) {
                                    if (!loaded.manyTimers) Modifier
                                    else Modifier.pinchBetweenLevels(zoom, closing = true, to = Level.OVERVIEW)
                                },
                                zooming = { levelTransition.currentState != levelTransition.targetState },
                                requests = pageRequests,
                                content = pageContent,
                            )
                        }
                    }
                } }
            }
        }
    }
}

/**
 * [keep] One page's screen. A function rather than the pager's lambda: anything that recomposed
 * `setContent`'s body handed the pager a new lambda, and every composed page ran its whole content
 * again to find it had nothing to change. As a function with these parameters, it skips.
 */
@Composable
private fun TimerPageContent(
    pagerPage: PagerPage,
    levelSettings: CatchUp<Settings>,
    container: AppContainer,
    screenStates: SaveableStateHolder,
    registry: List<TimerRuntime>,
    pageLabels: Map<TimerPage, String>,
) {
    val loaded = levelSettings.take("page" to pagerPage.timer.value) // [keep] its own turn
    // Settings are written by the page's own timer, from the registry.
    val timer = pagerPage.timer
    val timerPage = pagerPage.kind
    if (timerPage == TimerPage.CLOCK) {
        ClockScreen(timeSource = container.timeSource) // [clock]
    } else if (timerPage == TimerPage.ALARM) {
        val setSource = remember(loaded.alarms, loaded.names, loaded.colours, loaded.pureBackground, loaded.annoyingAlarms) {
            // The alarms that ring, as the scheduler sees them: with several alarms off, only the first does.
            AlarmSetSource(loaded.ringingAlarms, loaded.names, loaded.colours, loaded.pureBackground, loaded.annoyingAlarms) { set, winner, atWallMs ->
                container.changeAlarms { setWinner(set, winner, atWallMs) }
            }
        }
        val alarmPage = @Composable { id: TimerId ->
            AlarmScreen(
                alarm = loaded.alarms.firstOrNull { it.id == id },
                timeSource = container.timeSource,
                onSetTime = { hour, minute -> container.changeAlarms { setTime(id, hour, minute) } },
                onSetDays = { days -> container.changeAlarms { setDays(id, days) } },
                onSetOn = { on -> container.setTimerEnabled(id, on) },
                // The new alarm's page takes this one's place: see pageToShow.
                onAdd = { hour, minute -> container.changeAlarms { add(hour, minute) } },
                onSetVibrate = { vibrate -> container.changeAlarms { setVibrate(id, vibrate) } },
                onSetNotice = { noticeMs -> container.changeAlarms { setNotice(id, noticeMs) } },
                onSetRingtone = { ringtone, title, artist -> container.changeAlarms { setSound(id, ringtone, title, artist) } },
                soundSource = loaded.soundSource,
                onSetSoundSource = { component -> container.scope.launch { container.settings.setSoundSource(component) } },
                setSource = setSource,
                // Only where alarms have a list (PLAN §22).
                onDuplicate = if (loaded.manyTimers || loaded.severalAlarms) {
                    { container.changeAlarms { duplicate(id) } }
                } else {
                    null
                },
                // As pages, the slide is drawn by the page itself, and the copy made once it has landed.
                slidesOnDuplicate = loaded.manyTimers,
            )
        }
        screenStates.SaveableStateProvider(timer.value) {
            if (timer == AlarmList) {
                AlarmListPage(
                    group = overviewGroups(
                        timers = registry,
                        kinds = listOf(TimerKind.ALARM),
                        states = emptyMap(),
                        settings = loaded,
                        isOn = { loaded.isOn(it.id, it.kind) },
                        iconOf = { TimerPage.valueOf(it.name).icon },
                        labelOf = { pageLabels.getValue(TimerPage.valueOf(it.name)) },
                        kindOn = { true },
                    ).single(),
                    timeSource = container.timeSource,
                    pureBackground = loaded.pureBackground,
                    onMake = { hour, minute -> container.changeAlarms { add(hour, minute) } },
                    onDelete = container::deleteTimer,
                    onSetOn = container::setTimerEnabled,
                    onReorder = container::reorderTimers,
                    onSetGroupOn = { group, on -> container.changeAlarms { setGroupOn(group, on) } },
                    onDeleteGroup = { group -> container.changeAlarms { deleteGroup(group) } },
                    onMoveToGroup = { id, to, undoJoin -> container.changeAlarms { moveToGroup(id, to, undoJoin) } },
                    // Opened from the list, it is not a page of the pager's, so it
                    // is handed its colours and name here, and paints its own
                    // background over the list it covers.
                    alarmPage = { id ->
                        MaterialTheme(colorScheme = timerColorScheme(loaded.colours[id], loaded.pureBackground)) {
                            CompositionLocalProvider(
                                LocalTimerColour provides TimerColour(
                                    colour = loaded.colours[id],
                                    onSet = { colour -> container.scope.launch { container.settings.setColour(id, colour) } },
                                    custom = loaded.customColours[id],
                                    onMake = { colour -> container.scope.launch { container.settings.setCustomColour(id, colour) } },
                                ),
                                LocalTimerName provides TimerName(
                                    name = loaded.names[id],
                                    label = pageLabels.getValue(TimerPage.ALARM),
                                    onSet = { name -> container.scope.launch { container.settings.setName(id, name) } },
                                ),
                            ) {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                    alarmPage(id)
                                }
                            }
                        }
                    },
                )
            } else {
                alarmPage(timer)
            }
        }
    } else if (timerPage == TimerPage.EGG) {
        EggScreen(
            seenMs = loaded.eggSeenMs,
            onSeen = { ms -> container.scope.launch { container.settings.addEggSeen(ms) } },
        )
    } else if (timerPage == TimerPage.COUNTDOWN) {
        // The view model and the saved state are keyed by the timer, so two
        // countdowns never share either.
        val countdown: CountdownViewModel = viewModel(
            key = timer.value,
            factory = CountdownViewModel.Factory(
                countdown = (container.timers[timer] as TimerRuntime.Countdown).countdown,
                engine = container.engine,
                gate = container.repository,
                timeSource = container.timeSource,
            ),
        )
        screenStates.SaveableStateProvider(timer.value) {
            CountdownScreen(
                viewModel = countdown,
                plan = loaded.countdown(timer),
                onSetDuration = { duration ->
                    container.scope.launch {
                        container.settings.setDuration(timer, duration)
                    }
                },
                onSetRingUntilStopped = { enabled ->
                    container.scope.launch {
                        container.settings.setRingUntilStopped(timer, enabled)
                    }
                },
                sound = loaded.countdownSounds[timer],
                onSetSound = { ringtone, title, artist ->
                    container.scope.launch {
                        container.settings.setCountdownRingtone(timer, ringtone, title, artist)
                    }
                },
                soundSource = loaded.soundSource,
                onSetSoundSource = { component ->
                    container.scope.launch {
                        container.settings.setSoundSource(component)
                    }
                },
                symbols = loaded.usesSymbolClock(countdown.id),
                onSetSymbols = { enabled ->
                    container.scope.launch {
                        container.settings.setSymbolClock(timer, enabled)
                    }
                },
                keepAwake = loaded.keepsAwake(countdown.id),
                onSetKeepAwake = { enabled ->
                    container.scope.launch {
                        container.settings.setKeepAwake(timer, enabled)
                    }
                },
                onSetAddStep = { step ->
                    container.scope.launch {
                        container.settings.setAddStep(timer, step)
                    }
                },
                customAddStepMs = loaded.customAddSteps[timer],
                onSetCustomAddStep = { step ->
                    container.scope.launch {
                        container.settings.setCustomAddStep(timer, step)
                    }
                },
                onAddTime = {
                    (container.timers[timer] as? TimerRuntime.Countdown)?.let(container.countdownAlarm::addTime)
                },
                notification = countdown.id !in loaded.silencedIds,
                onSetNotification = { enabled ->
                    container.scope.launch {
                        container.settings.setNotification(timer, enabled)
                    }
                },
                notificationsAllowed = loaded.notificationEnabled,
            )
        }
    } else if (timerPage == TimerPage.SCREEN) {
        // [s8] The screen tracker: the pair's page and machinery over its own
        // counters. Keyed, because two dual view models live side by side now and
        // the default key is the class name — the pair would get this one.
        val tracker: DualStopwatchViewModel = viewModel(
            key = "screen",
            factory = DualStopwatchViewModel.Factory(
                pair = container.screen,
                engine = container.engine,
                gate = container.repository,
                timeSource = container.timeSource,
            ),
        )
        screenStates.SaveableStateProvider("screen") {
            // Remembered: the panel collects the flow this makes, per day.
            val usageStretches = remember(container) {
                { range: UsageRange ->
                    container.repository.screenStretches(
                        inUse = container.screen.first,
                        down = container.screen.second,
                        range = range,
                    )
                }
            }
            DualStopwatchScreen(
                viewModel = tracker,
                kind = TimerKind.SCREEN,
                // [s8d] From the settings already loaded, as the stopwatch's is —
                // see the note there on a second collector's first frame.
                symbols = loaded.usesSymbolClock(container.screen.first),
                onSetSymbols = { enabled ->
                    container.scope.launch {
                        container.settings.setSymbolClock(TimerId.SCREEN, enabled)
                    }
                },
                // [s8b] Through the container, so the page, the notification
                // and the settings switch all start and stop it the same way.
                // Already on the main thread, which the engine wants.
                onSetTracking = { on ->
                    if (on) container.startScreenTracking()
                    else container.stopScreenTracking()
                },
                // [flip] On the tracker's back now, out of Settings (§18.1).
                popUp = loaded.screenPopUp,
                onSetPopUp = { enabled -> // [s8j]
                    container.scope.launch {
                        container.settings.setScreenPopUp(enabled)
                    }
                },
                litCounts = loaded.screenLitCounts,
                onSetLitCounts = { enabled -> // [s8b]
                    container.scope.launch {
                        container.settings.setScreenLitCounts(enabled)
                    }
                },
                trackerUsage = TrackerUsage(
                    stretches = usageStretches,
                    span = loaded.screenUsageSpan,
                    onSetSpan = { span ->
                        container.scope.launch { container.settings.setScreenUsageSpan(span) }
                    },
                    customDays = loaded.screenCustomDays,
                    onSetCustomDays = { days ->
                        container.scope.launch { container.settings.setScreenCustomDays(days) }
                    },
                    weekFlipped = loaded.screenWeekFlipped,
                    offGoalMs = loaded.screenOffGoalMs,
                    onSetOffGoal = { ms ->
                        container.scope.launch { container.settings.setScreenOffGoal(ms) }
                    },
                    celebrated = loaded.screenCelebrated,
                    onCelebrated = { range, goalMs ->
                        val now = container.timeSource.wallClockMs()
                        container.scope.launch { container.settings.markScreenCelebrated(range, goalMs, now) }
                    },
                    panelCollapsed = TimerId.SCREEN in loaded.collapsedPanels,
                    onSetPanelCollapsed = { collapsed ->
                        container.scope.launch { container.settings.setPanelCollapsed(TimerId.SCREEN, collapsed) }
                    },
                ),
            )
        }
    } else if (timerPage == TimerPage.PAIR) {
        val dual: DualStopwatchViewModel = viewModel(
            key = timer.value,
            factory = DualStopwatchViewModel.Factory(
                pair = container.timers.dual(timer),
                engine = container.engine,
                gate = container.repository,
                timeSource = container.timeSource,
            ),
        )

        // [polish] The pair's timer id rather than a member's: the pair is two
        // stopwatches, and neither member's id names the screen.
        screenStates.SaveableStateProvider(timer.value) {
            DualStopwatchScreen(
                viewModel = dual,
                // Read from the settings this screen is already waiting on, for
                // the same reason the symbol clock is — see the note on
                // StopwatchScreen.
                resetMode = loaded.inResetMode(timer),
                onSetResetMode = { enabled ->
                    container.scope.launch {
                        container.settings.setResetMode(timer, enabled) // [s13b]
                    }
                },
                targetPercent = loaded.pairTargets[timer],
                onSetTarget = { percent ->
                    container.scope.launch { container.settings.setPairTarget(timer, percent) }
                },
                // [flip2] The pair's own toggle, under the app-wide one.
                notification = timer !in loaded.silencedPairs,
                onSetNotification = { enabled ->
                    container.scope.launch {
                        container.settings.setNotification(timer, enabled)
                    }
                },
                notificationsAllowed = loaded.notificationEnabled,
                keepAwake = loaded.pairKeepsAwake(timer), // [awake]
                onSetKeepAwake = { enabled ->
                    container.scope.launch {
                        container.settings.setKeepAwake(timer, enabled) // [s13b]
                    }
                },
            )
        }
    } else {
        val stopwatch: StopwatchViewModel = viewModel(
            key = timer.value,
            factory = StopwatchViewModel.Factory(
                engine = container.engine,
                gate = container.repository,
                timeSource = container.timeSource,
                id = (container.timers[timer] as TimerRuntime.Stopwatch).counter,
            ),
        )

        // [polish] Keyed by the stopwatch's id, so stage 6's one-per-category
        // screens each get their own slot without anything here changing.
        screenStates.SaveableStateProvider(stopwatch.id.value) {
            StopwatchScreen(
                viewModel = stopwatch,
                // Read from the settings this screen is already waiting on
                // rather than collected again inside it. A second collector would
                // start at its own default and correct itself a frame later —
                // which for this particular setting means one frame of the real
                // time on a clock the user asked to hide.
                symbols = loaded.usesSymbolClock(stopwatch.id),
                onSetSymbols = { enabled ->
                    container.scope.launch {
                        container.settings.setSymbolClock(timer, enabled) // [s13b]
                    }
                },
                // Same source as `symbols`, for the same reason: a second
                // collector would start empty and draw a frame with no ring
                // before correcting itself.
                goals = loaded.goalsFor(stopwatch.id),
                onAddGoal = { target ->
                    container.scope.launch {
                        container.settings.addGoal(timer, target) // [s13b]
                    }
                },
                onReplaceGoal = { from, to ->
                    container.scope.launch {
                        container.settings.replaceGoal(timer, from, to) // [s13b]
                    }
                },
                onRemoveGoal = { target ->
                    container.scope.launch {
                        container.settings.removeGoal(timer, target) // [s13b]
                    }
                },
                // [awake] Same source as the rest, so the button is never drawn
                // in the wrong shade for a frame on the way in.
                // [flip2] This stopwatch's own toggle, under the app-wide one.
                notification = stopwatch.id !in loaded.silencedIds,
                onSetNotification = { enabled ->
                    container.scope.launch {
                        container.settings.setNotification(timer, enabled)
                    }
                },
                notificationsAllowed = loaded.notificationEnabled,
                lastGoalTarget = loaded.lastGoalTarget, // [lastgoal]
                onSetLastGoalTarget = { target ->
                    container.scope.launch {
                        container.settings.setLastGoalTarget(target)
                    }
                },
                keepAwake = loaded.keepsAwake(stopwatch.id),
                onSetKeepAwake = { enabled ->
                    container.scope.launch {
                        container.settings.setKeepAwake(timer, enabled) // [s13b]
                    }
                },
                panelCollapsed = timer in loaded.collapsedPanels,
                onSetPanelCollapsed = { collapsed ->
                    container.scope.launch { container.settings.setPanelCollapsed(timer, collapsed) }
                },
            )
        }
    }
}
