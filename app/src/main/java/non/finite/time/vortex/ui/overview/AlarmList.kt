package non.finite.time.vortex.ui.overview

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.alarm.AlarmTimeSheet
import non.finite.time.vortex.ui.alarm.LocalOpenAlarm
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.layout.LocalPageShown // [keep]
import non.finite.time.vortex.ui.navigation.ZoomFar
import non.finite.time.vortex.ui.navigation.ZoomMotion
import non.finite.time.vortex.ui.navigation.ZoomNear
import non.finite.time.vortex.ui.navigation.pinchBetweenLevels
import non.finite.time.vortex.ui.navigation.rememberLevelZoom

/**
 * The alarms' page with many timers off and several alarms on (PLAN §18.4.D): the overview's alarm
 * group standing in for the overview that is not there, and each alarm's page a level above it,
 * zoomed into and out of as the overview's pages are, the time flying between the row and the page.
 * The same rows, so turning many timers on later moves them into the overview rearranging nothing.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AlarmListPage(
    group: OverviewGroup,
    timeSource: TimeSource,
    pureBackground: Boolean,
    onMake: (hour: Int, minute: Int) -> Unit,
    onDelete: (TimerId) -> Unit,
    onSetOn: (TimerId, Boolean) -> Unit,
    onReorder: (List<TimerId>) -> Unit,
    onSetGroupOn: (group: String, on: Boolean) -> Unit,
    onDeleteGroup: (group: String) -> Unit,
    onMoveToGroup: (id: TimerId, to: String?, undoJoin: Boolean) -> Unit,
    /** One alarm's page, in its own colours over its own background: it covers the list. */
    alarmPage: @Composable (TimerId) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // The alarm last opened, which a spread on the list goes back down to, as the overview's does.
    var last by rememberSaveable { mutableStateOf<String?>(null) }
    var making by rememberSaveable { mutableStateOf(false) }
    fun exists(id: String?) = id != null && group.rows.any { it.id.value == id }
    // One deleted, or made on the page standing in for none, has no row any more: back to the list.
    val shown = open?.takeIf(::exists)
    // An alarm just made (a duplicate, PLAN §22) has no row for a turn or two: opened once it has, rather
    // than this falling back to the list meanwhile.
    var pending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pending, group) {
        val id = pending ?: return@LaunchedEffect
        if (exists(id)) {
            open = id
            last = id
            pending = null
        }
    }
    val listState = rememberLazyListState()

    val zoom = rememberLevelZoom(shown, onLevel = { open = it })
    val up = { open = null }
    // [keep] Pages stay built off screen, so only while this one is showing.
    zoom.BackHandler(to = null, enabled = shown != null && LocalPageShown.current)

    SharedTransitionLayout(modifier = modifier.fillMaxSize()) {
        rememberTransition(zoom.state, label = "alarmLevel").AnimatedContent(
            // The app's own zoom between the overview and a page: up, the list settles from slightly
            // nearer and the page shrinks away on top; down, the page grows in over the list.
            transitionSpec = {
                if (targetState == null) {
                    ContentTransform(
                        targetContentEnter = fadeIn(ZoomMotion) + scaleIn(ZoomMotion, initialScale = ZoomNear),
                        initialContentExit = fadeOut(ZoomMotion) + scaleOut(ZoomMotion, targetScale = ZoomFar),
                        targetContentZIndex = -1f,
                    )
                } else {
                    ContentTransform(
                        targetContentEnter = fadeIn(ZoomMotion) + scaleIn(ZoomMotion, initialScale = ZoomFar),
                        initialContentExit = fadeOut(ZoomMotion) + scaleOut(ZoomMotion, targetScale = ZoomNear),
                        targetContentZIndex = 1f,
                    )
                }
            },
        ) { level ->
            val flight = TimeFlight(this@SharedTransitionLayout, this@AnimatedContent)
            CompositionLocalProvider(LocalTimeFlight provides flight) {
                if (level == null) {
                    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { padding ->
                        TimerLayout(
                            panelVisible = false,
                            panelSide = PanelSide.Start,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .then(
                                    if (!exists(last)) Modifier
                                    else Modifier.pinchBetweenLevels(zoom, closing = false, to = last),
                                ),
                            clock = {
                                OverviewScreen(
                                    allGroups = listOf(group),
                                    timeSource = timeSource,
                                    pureBackground = pureBackground,
                                    onOpen = {
                                        open = it.value
                                        last = it.value
                                    },
                                    onControl = { _, _ -> },
                                    onAdd = { making = true },
                                    onDelete = onDelete,
                                    onSetOn = onSetOn,
                                    onReorder = onReorder,
                                    onSetGroupOn = onSetGroupOn,
                                    onDeleteGroup = onDeleteGroup,
                                    onMoveToGroup = onMoveToGroup,
                                    onOpenSettings = {},
                                    listState = listState,
                                    focus = null,
                                    embedded = true,
                                )
                            },
                            panel = {},
                            // The row is the dock's handle, at every page's height; the + is the group's.
                            controls = { Spacer(Modifier.height(24.dp + 72.dp + 32.dp)) },
                        )
                    }
                } else {
                    // Up by a pinch, as from a page to the overview, or by the corner's zoom-out button.
                    Box(Modifier.pinchBetweenLevels(zoom, closing = true, to = null)) {
                        CompositionLocalProvider(
                            LocalFlyingTimer provides TimerId(level),
                            LocalZoomOut provides up,
                            LocalOpenAlarm provides { id ->
                                if (exists(id.value)) {
                                    open = id.value
                                    last = id.value
                                } else {
                                    pending = id.value
                                }
                            },
                        ) { alarmPage(TimerId(level)) }
                    }
                }
            }
        }
    }
    if (making) AlarmTimeSheet(onClosed = { making = false }, onSet = onMake, timeSource = timeSource)
}
