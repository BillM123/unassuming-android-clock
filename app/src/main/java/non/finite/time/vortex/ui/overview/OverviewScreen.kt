package non.finite.time.vortex.ui.overview

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable // [keep]
import androidx.compose.ui.draw.drawWithContent // [morph]
import androidx.compose.ui.graphics.drawscope.DrawScope // [morph]
import androidx.compose.ui.geometry.Offset // [morph]
import androidx.compose.ui.geometry.Size // [morph]
import androidx.compose.ui.geometry.CornerRadius // [morph]
import androidx.compose.material3.SwitchDefaults // [morph]
import androidx.compose.material3.SwitchColors // [morph]
import androidx.compose.ui.graphics.painter.Painter // [morph]
import androidx.compose.ui.unit.Dp // [morph]
import androidx.compose.ui.graphics.ColorFilter // [morph]
import androidx.compose.ui.graphics.drawscope.translate // [morph]
import androidx.compose.ui.graphics.vector.rememberVectorPainter // [morph]
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.withoutVisualEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout // [keep]
import androidx.compose.ui.util.lerp // [keep]
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.toSize
import non.finite.time.vortex.ui.dock.rememberTouchExploration
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import non.finite.time.vortex.ui.alarm.HookedLoops
import androidx.compose.foundation.MutatePriority
import androidx.compose.runtime.MutableFloatState
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.layout.EdgeFade
import non.finite.time.vortex.ui.layout.LocalPageShown // [keep]
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.FilledTonalIconButton
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import non.finite.time.vortex.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.derivedStateOf
import kotlin.math.abs
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.snapshotFlow
import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.TimerRuntime
import non.finite.time.vortex.core.engine.dualDisplayMs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.ui.alarm.NoAlarm
import non.finite.time.vortex.ui.egg.Face
import non.finite.time.vortex.ui.alarm.alarmTimeText
import non.finite.time.vortex.ui.alarm.daysLabel
import non.finite.time.vortex.ui.alarm.formatUntil
import non.finite.time.vortex.ui.alarm.rememberArmed
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.AlarmGroup
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.countdown
import non.finite.time.vortex.ui.stopwatch.ringingBreathAlpha
import non.finite.time.vortex.data.inResetMode
import non.finite.time.vortex.data.usesSymbolClock
import non.finite.time.vortex.data.goalsFor
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.progressAt
import non.finite.time.vortex.ui.layout.FrameLoop
import non.finite.time.vortex.ui.layout.rememberReading
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import non.finite.time.vortex.ui.stopwatch.formatElapsed
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse
import non.finite.time.vortex.ui.clock.MarkerScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.withFrameMillis
import non.finite.time.vortex.ui.theme.timerColorScheme
import non.finite.time.vortex.ui.theme.neutralColorScheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What a row's one button does. Each kind declares its own, or none. */
internal enum class QuickAction { START, PAUSE, RESET, SWAP }

private val RowRadius = 20.dp
private val RowGap = 8.dp

/**
 * How the list's items slide when their place changes. While a row is pinned, on the curve the list
 * scrolls by, so beside the held row the two cancel out; on the list's own spring the rows around it
 * drifted off it and back.
 */
private fun placement(pinned: Boolean): FiniteAnimationSpec<IntOffset> =
    if (pinned) Motion.layout() else spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
/** The list's own fade for an item arriving, as `animateItem` has it by default. */
private val ListFade = spring<Float>(stiffness = Spring.StiffnessMediumLow)
private val RowHeight = 72.dp
/** How far a lifted row's tint moves towards its content colour. */
private const val LiftedShade = 0.12f

/** What a row reads its time from. Frozen at the last state change; the row works out the rest. */
internal sealed interface RowTime {
    class Count(val state: StopwatchState, val hidden: Boolean, val goals: Goals = Goals.EMPTY) : RowTime
    class Countdown(val state: StopwatchState, val plan: CountdownPlan, val hidden: Boolean) : RowTime

    /** [controlled]: a pair, which the user drives; the tracker is driven by the phone. */
    class Dual(
        val first: StopwatchState,
        val second: StopwatchState,
        val held: StopwatchId?,
        val display: DualDisplay,
        val hidden: Boolean,
        val controlled: Boolean,
    ) : RowTime

    data object TimeOfDay : RowTime

    /** Null only in the moment the registry knows an alarm and the settings do not yet. */
    class Alarm(val alarm: non.finite.time.vortex.core.model.Alarm?) : RowTime

    /** The egg's face, which flies to its page as a time does. */
    data object Face : RowTime
}

internal class OverviewRow(
    val id: TimerId,
    val icon: ImageVector,
    val name: String,
    val colour: Int?,
    val time: RowTime,
    /** Switched on: off, it is shown only in edit mode, untinted. */
    val on: Boolean,
    /** A pair its second holds, in the celebration colour as its page is. */
    val swapped: Boolean = false,
    /** The alarm group it is a member of (PLAN §22), shown as a folder; null for none. */
    val folder: String? = null,
    /** Shown in [folder] while not yet stored there, mid-drag or on its way: its time is still its own. */
    val visiting: Boolean = false,
)

/**
 * [kind] null for the egg's group, with every page off: no title, no +, its one row the face. [sorted]:
 * in an order of the app's, which a drag would only fight, so its rows are not dragged.
 */
internal class OverviewGroup(
    val kind: TimerKind?,
    val rows: List<OverviewRow>,
    val sorted: Boolean = false,
    /** The alarm groups its rows are in, by id (PLAN §22). */
    val folders: Map<String, AlarmGroup> = emptyMap(),
)

/** The egg's group: what is left to look at with every page off. */
internal fun eggGroup(id: TimerId, icon: ImageVector, label: String) =
    OverviewGroup(null, listOf(OverviewRow(id, icon, label, colour = null, RowTime.Face, on = true)))

/**
 * The overview's contents: a group per kind, **in the pages' order**, each holding that kind's timers in
 * the registry's order — the order the pages are in. By kind rather than by family, because the dock
 * is per kind (PLAN stage 13 step 4). Every kind and timer, the ones switched off included: edit mode
 * shows those too, so [OverviewScreen] decides what is shown.
 */
internal fun overviewGroups(
    timers: List<TimerRuntime>,
    kinds: List<TimerKind>,
    states: Map<StopwatchId, StopwatchState>,
    settings: Settings,
    isOn: (TimerRuntime) -> Boolean,
    iconOf: (TimerKind) -> ImageVector,
    labelOf: (TimerKind) -> String,
    /** Whether a kind's page is on, for a row standing in for none of its timers. */
    kindOn: (TimerKind) -> Boolean,
): List<OverviewGroup> = kinds.mapNotNull { kind ->
    val rows = timers.filter { it.kind == kind }.map { timer ->
        OverviewRow(
            id = timer.id,
            icon = iconOf(kind),
            name = settings.names[timer.id] ?: labelOf(kind),
            colour = settings.colours[timer.id],
            time = timer.rowTime(states, settings),
            on = isOn(timer),
            swapped = timer.kind == TimerKind.PAIR && (timer as? TimerRuntime.Dual)?.secondHolds == true,
            folder = if (kind == TimerKind.ALARM) settings.alarms.firstOrNull { it.id == timer.id }?.group else null,
        )
    }
    val folders = if (kind == TimerKind.ALARM) settings.alarmGroups else emptyMap()
    when {
        // By time of day: stable, so alarms for the same minute keep the user's order between them.
        kind == TimerKind.ALARM && settings.sortAlarms && rows.isNotEmpty() -> OverviewGroup(
            kind,
            rows.sortedBy { row -> alarmSortKey((row.time as? RowTime.Alarm)?.alarm) },
            sorted = true,
            folders = folders,
        )
        rows.isNotEmpty() -> OverviewGroup(kind, rows, folders = folders)
        // Alarms have no built-in, so with none the row is the page that stands in for one.
        kind == TimerKind.ALARM -> OverviewGroup(
            kind,
            listOf(OverviewRow(NoAlarm, iconOf(kind), labelOf(kind), colour = null, RowTime.Alarm(null), on = kindOn(kind))),
        )
        else -> null
    }
}

/**
 * Where an alarm goes when alarms are sorted: by time of day, none last. The pages and the dock sort
 * by this too, so the overview and the dock never disagree about the order.
 */
internal fun alarmSortKey(alarm: Alarm?): Int = alarm?.let { it.hour * 60 + it.minute } ?: Int.MAX_VALUE

/** What a level shows: outside edit mode, only what is on, and no group left empty by that. */
private fun List<OverviewGroup>.shown(editing: Boolean): List<OverviewGroup> =
    if (editing) this else mapNotNull { group ->
        group.rows.filter { it.on }.takeIf { it.isNotEmpty() }?.let { OverviewGroup(group.kind, it, group.sorted, group.folders) }
    }

private fun TimerRuntime.rowTime(states: Map<StopwatchId, StopwatchState>, settings: Settings): RowTime {
    fun stateOf(id: StopwatchId) = states[id] ?: StopwatchState(id)
    return when (this) {
        is TimerRuntime.Countdown ->
            RowTime.Countdown(stateOf(countdown.counter), settings.countdown(id), settings.usesSymbolClock(countdown.counter))
        is TimerRuntime.Stopwatch ->
            RowTime.Count(stateOf(counter), settings.usesSymbolClock(counter), settings.goalsFor(counter))
        is TimerRuntime.Dual -> RowTime.Dual(
            first = stateOf(pair.first),
            second = stateOf(pair.second),
            held = pair.heldBy,
            // The pages' own rule: the tracker always reads the current stretch.
            display = if (kind == TimerKind.SCREEN || settings.inResetMode(id)) {
                DualDisplay.CURRENT_SEGMENT
            } else {
                DualDisplay.ACCUMULATED
            },
            hidden = settings.usesSymbolClock(pair.first),
            controlled = kind == TimerKind.PAIR,
        )
        is TimerRuntime.Clock -> RowTime.TimeOfDay
        is TimerRuntime.Alarm -> RowTime.Alarm(settings.alarms.firstOrNull { it.id == id })
    }
}

/** Kinds the user can make more of. The tracker is one per phone, and so is the clock. */
private val TimerKind.addable: Boolean
    get() = when (this) {
        TimerKind.STOPWATCH, TimerKind.COUNTDOWN, TimerKind.PAIR -> true
        // Through onAdd like the rest, where an alarm's + opens the wheel: it is made with its time.
        TimerKind.ALARM -> true
        TimerKind.SCREEN, TimerKind.CLOCK -> false
    }

/** Null for a kind that is not [addable]. */
@StringRes
private fun addLabel(kind: TimerKind): Int? = when (kind) {
    TimerKind.STOPWATCH -> R.string.overview_new_stopwatch
    TimerKind.COUNTDOWN -> R.string.overview_new_countdown
    TimerKind.PAIR -> R.string.overview_new_pair
    TimerKind.ALARM -> R.string.overview_new_alarm
    TimerKind.SCREEN, TimerKind.CLOCK -> null
}

@StringRes
private fun groupTitle(kind: TimerKind): Int = when (kind) {
    TimerKind.STOPWATCH -> R.string.overview_group_stopwatches
    TimerKind.COUNTDOWN -> R.string.overview_group_countdowns
    TimerKind.PAIR -> R.string.overview_group_pairs
    TimerKind.SCREEN -> R.string.page_screen
    TimerKind.CLOCK -> R.string.page_clock
    TimerKind.ALARM -> R.string.overview_group_alarms
}

/**
 * The level above the pages (PLAN §9c.3): every timer as a row, grouped, a tap away from its page.
 *
 * **Rows tick once a second, each on its own second** (§9c.4). A dozen per-frame leaves would undo
 * what `ElapsedDisplay` exists for, and one shared 1 Hz tick would turn each stopwatch's seconds over
 * up to a second late, since every run started at its own millisecond.
 *
 * In the app's own colours, with each row in its timer's: this belongs to no one timer.
 */
@Composable
internal fun OverviewScreen(
    allGroups: List<OverviewGroup>,
    timeSource: TimeSource,
    pureBackground: Boolean,
    onOpen: (TimerId) -> Unit,
    onControl: (TimerId, QuickAction) -> Unit,
    onAdd: (TimerKind) -> Unit,
    onDelete: (TimerId) -> Unit,
    onSetOn: (TimerId, Boolean) -> Unit,
    /** One kind's timers, in their new order. */
    onReorder: (List<TimerId>) -> Unit,
    onOpenSettings: () -> Unit,
    /** Kept by the caller, so the list is where it was left each time the level comes back. */
    listState: LazyListState,
    /** The timer whose page this was reached from, kept in view; null coming back from Settings. */
    focus: TimerId?,
    modifier: Modifier = Modifier,
    /** An alarm group's own switch (PLAN §22). */
    onSetGroupOn: (group: String, on: Boolean) -> Unit = { _, _ -> },
    /** An alarm group deleted, every member with it. */
    onDeleteGroup: (group: String) -> Unit = {},
    /**
     * An alarm moved between groups by a drag (PLAN §22): out of the one it is in — [undoJoin] for a
     * join made in this edit mode, which returns it as it was — and into [to], or none.
     */
    onMoveToGroup: (id: TimerId, to: String?, undoJoin: Boolean) -> Unit = { _, _, _ -> },
    /**
     * Inside a page rather than a level of its own — the alarms' small list, with many timers off. No
     * title and no gear, which the dock has; and no background, which the pager paints.
     */
    embedded: Boolean = false,
) {
    // Once per arrival, and against the last layout, which is still the list's as it was left: if the
    // timer's row would not be wholly on screen, its group is brought to the top. In time for the first
    // layout, so the time flying up from the page has its row to land in.
    var editing by rememberSaveable { mutableStateOf(false) }
    // [keep] Kept built under the pages, so leaving no longer ends editing by itself.
    val shown = LocalPageShown.current
    LaunchedEffect(shown) { if (!shown) editing = false }
    // Ahead of the app's own back, which leaves from up here.
    BackHandler(enabled = editing && shown) { editing = false }

    // Alarm groups unrolled (PLAN §22). Edit mode opens every one, so a member can be worked on, and
    // remembers apart the ones folded during it: leaving, each is back as it was before.
    var openFolders by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var editFolded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Cleared on the way out, not in: a folder held into edit mode is folded in the same moment.
    LaunchedEffect(editing) { if (!editing) editFolded = emptyList() }
    fun isOpen(folder: String) = if (editing) folder !in editFolded else folder in openFolders
    fun toggleFolder(folder: String) {
        if (editing) {
            editFolded = if (folder in editFolded) editFolded - folder else editFolded + folder
        } else {
            openFolders = if (folder in openFolders) openFolders - folder else openFolders + folder
        }
    }

    // A row being dragged, and its group's order while it is: held here and written once, on the drop,
    // as the Settings page list does, so the pages do not rearrange under every swap. Kept after the drop
    // until the registry's order arrives, or the rows would flick back to the old order for a moment.
    var dragging by remember { mutableStateOf<TimerId?>(null) }
    var dragKind by remember { mutableStateOf<TimerKind?>(null) }
    var dragOrder by remember { mutableStateOf(emptyList<TimerId>()) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    // How far the finger itself has moved the dragged row from where it was held. A row held into edit
    // mode is a drag from the start; until the finger moves it is only held, and the list's edge does not
    // carry it off.
    var fingerTravel by remember { mutableFloatStateOf(0f) }
    // The alarm group the dragged row would land in, and for a whole group carried by its folder, that
    // group (PLAN §22). A step across a group's bottom edge moves no row, so the row's place is then
    // reckoned half a row further on: [dragBias].
    var dragFolder by remember { mutableStateOf<String?>(null) }
    var dragBlock by remember { mutableStateOf<String?>(null) }
    var dragBias by remember { mutableFloatStateOf(0f) }
    // The group the row was in when picked up, which the drop compares against. Recorded rather than
    // looked up again on the drop, where the list read can be one from before an earlier drop arrived.
    var dragFrom by remember { mutableStateOf<String?>(null) }
    // Groups rows were dropped into or out of, shown so until the registry says so too — or for a moment
    // at most: a move the registry refused would otherwise stand, and every later drag start from it.
    var folderMoves by remember { mutableStateOf(emptyMap<TimerId, String?>()) }
    LaunchedEffect(folderMoves) {
        if (folderMoves.isEmpty()) return@LaunchedEffect
        delay(FolderMoveWaitMs)
        folderMoves = emptyMap()
    }
    // Joins made in this edit mode, with the time each joiner had, which its row shows faded until the
    // join settles as edit mode closes; dragged back out before then, it returns as it was.
    var drafts by remember { mutableStateOf(emptyMap<TimerId, Draft>()) }
    LaunchedEffect(editing) { if (!editing) drafts = emptyMap() }
    val rowHeights = remember { mutableMapOf<TimerId, Int>() }
    val gapPx = with(LocalDensity.current) { RowGap.toPx() }
    LaunchedEffect(allGroups) {
        val arrived = allGroups.flatMap { it.rows }.associate { it.id to it.folder }
        folderMoves = folderMoves.filter { (id, folder) -> id in arrived && arrived[id] != folder }
        val stored = allGroups.firstOrNull { it.kind == dragKind }?.rows?.map { it.id }
        // Arrived — or overtaken, by a timer made or deleted in the group meanwhile.
        if (dragging == null && (stored == dragOrder || stored?.toSet() != dragOrder.toSet())) dragKind = null
    }
    // Remembered: the rows' callbacks hold their group, so a fresh copy each recompose made every row
    // look changed and recompose with it.
    // Leaving edit mode near the list's end: the rows it hides shorten the list, which scrolls back at
    // once to stay filled, and the rows above came into view at their place without moving — the list
    // animates a row in from off screen only if its index changed. So the end keeps their room and
    // gives it up as a layout move: the list scrolls back gradually and the rows above drift into view.
    val titleHeights = remember { mutableMapOf<TimerKind?, Int>() }
    val endHold = remember { mutableFloatStateOf(0f) }
    val wasEditing = remember { booleanArrayOf(editing) }
    if (wasEditing[0] && !editing) {
        // Added to whatever a held row's accordion already put there.
        endHold.floatValue += allGroups.sumOf { group ->
            val hidden = group.rows.filter { !it.on }
            val title = if (hidden.size == group.rows.size) (titleHeights[group.kind] ?: 0) + gapPx else 0f
            // And the members of groups that fold back.
            val folding = group.rows.filter { it.on && it.folder != null && it.folder !in openFolders && it.folder in group.folders }
            (hidden + folding).sumOf { ((rowHeights[it.id] ?: 0) + gapPx).toDouble() } + title
        }.toFloat()
    }
    wasEditing[0] = editing
    LaunchedEffect(editing) {
        if (editing || endHold.floatValue == 0f) return@LaunchedEffect
        animate(endHold.floatValue, 0f, animationSpec = Motion.layout()) { value, _ -> endHold.floatValue = value }
    }
    val groups = remember(allGroups, editing, dragKind, dragOrder, dragFolder, dragBlock, dragging, folderMoves) {
        allGroups.shown(editing).map { group ->
            val moved = group.rows.map { row ->
                when {
                    row.id == dragging && dragBlock == null && dragKind == group.kind -> row.inFolder(dragFolder)
                    row.id in folderMoves -> row.inFolder(folderMoves[row.id])
                    else -> row
                }
            }
            if (dragKind == null || group.kind != dragKind) return@map OverviewGroup(group.kind, moved, group.sorted, group.folders)
            val byId = moved.associateBy { it.id }
            OverviewGroup(group.kind, dragOrder.mapNotNull { byId[it] } + moved.filter { it.id !in dragOrder }, group.sorted, group.folders)
        }
    }

    // [keep] On every arrival: the overview stays built under the pages, so it arrives without being made.
    val arrived = remember { booleanArrayOf(false) }
    SideEffect {
        val arriving = shown && !arrived[0]
        arrived[0] = shown
        if (!arriving) return@SideEffect
        // From a member's page, its group unrolls: the time flying up has its row to land in.
        groups.firstNotNullOfOrNull { group -> group.rows.firstOrNull { it.id == focus }?.folder?.takeIf { it in group.folders } }
            ?.let { folder -> if (!editing && folder !in openFolders) openFolders = openFolders + folder }
        if (focus != null && !listState.wholly(focus.value)) {
            focusIndex(groups, focus, ::isOpen)?.let { listState.requestScrollToItem(it) }
        }
    }

    // A row held into edit mode stays under the finger, and one tapped out of it stays for the second
    // tap: the rows edit mode shows or hides above it would move its place, and the list would carry it
    // off. It is drawn back where it was, apart from the drag so that this is not read as the finger
    // moving, and the list then scrolls by as much — a scroll rather than a jump, which Compose would
    // not animate — so what moves is the rows around it. Whatever the list cannot scroll, the row
    // slides itself. The list keeps it laid out while pinned, or a push off screen could not be measured.
    var pinnedRow by remember { mutableStateOf<TimerId?>(null) }
    var pinFollowing by remember { mutableStateOf(false) }
    var pinShift by remember { mutableFloatStateOf(0f) }
    val pinTop = remember { floatArrayOf(0f) }
    // How far the rows edit mode shows or hides above the pinned row will move its place.
    val pinPush = remember { floatArrayOf(0f) }
    // Nothing shown above it, the list does not scroll, and the rows shown below it fade as with no hold.
    fun pinScrolls() = pinnedRow != null && pinPush[0] != 0f
    // How far the pin's scroll has gone, of how far it goes. The rows a hold shows keep out of it: they
    // arrive where they stand, as they do with no row held, and the rows around them make way — above
    // the held row upward, as below it downward.
    val pinScrolled = remember { mutableFloatStateOf(0f) }
    val pinScrollBy = remember { floatArrayOf(0f) }
    // Over the rows making way, not under them: uncovered, they read as revealed rather than arriving.
    // So they fade along the scroll, faint while the others still cross them.
    val standStill = remember {
        Modifier.zIndex(0.5f).graphicsLayer {
            val by = pinScrollBy[0]
            val held = editing && (by != 0f || pinScrolls())
            translationY = if (held) pinScrolled.floatValue - by else 0f
            // Not yet begun, it is not yet there.
            alpha = if (!held) 1f else if (by == 0f) 0f else (pinScrolled.floatValue / by).coerceIn(0f, 1f)
        }
    }
    // The list's own fade draws a row within its slot, which cut off the part held back above it.
    fun arrivalFade(shownByHold: Boolean) = if (shownByHold && pinScrolls()) null else ListFade

    fun folderNow(row: OverviewRow) = if (row.id in folderMoves) folderMoves[row.id] else row.folder
    val latestGroups by rememberUpdatedState(allGroups)
    fun startDrag(group: OverviewGroup, row: TimerId, block: String? = null) {
        if (group.kind == null) return // the egg's one row
        // Sorted, only alarms move, and only for what the time cannot decide: into, out of, and within
        // a group (PLAN §22). Anything else settles back on the drop.
        if (group.sorted && (group.kind != TimerKind.ALARM || block != null)) return
        // The whole group, the rows switched off included: the drag is always in edit mode. The latest:
        // the callbacks that start and end a drag can be ones made before the last drop arrived.
        val rows = latestGroups.firstOrNull { it.kind == group.kind }?.rows ?: return
        val folders = rows.associate { it.id to folderNow(it) }
        val full = rows.map { it.id }
        // From the order on screen, which may still be an earlier drop's on its way to the registry, and
        // with each group's members together, as they are drawn.
        val pending = if (dragKind == group.kind) dragOrder.filter { it in full } else emptyList()
        dragOrder = gathered(pending + full.filter { it !in pending }, folders::get)
        dragKind = group.kind
        dragging = row
        dragBlock = block
        dragFolder = rows.firstOrNull { it.id == row }?.let(::folderNow)
        dragFrom = dragFolder
        dragOffset = 0f
        dragBias = 0f
        fingerTravel = 0f
    }
    fun move(from: Int, to: Int) {
        dragOrder = dragOrder.toMutableList().apply { add(to, removeAt(from)) }
    }
    fun drag(dy: Float) {
        val row = dragging ?: return
        // The latest groups: this is called from the screen's touch watcher, made once.
        val rows = latestGroups.firstOrNull { it.kind == dragKind }?.rows ?: return
        val block = dragBlock
        // The dragged row's own group is where it is now, not where it was picked up.
        val folders = rows.associate { it.id to folderNow(it) }.let { if (block == null) it + (row to dragFolder) else it }
        // A group is carried by its folder, folded.
        val own = (if (block != null) rowHeights[folderKey(block)] else rowHeights[row]) ?: return
        val stride = own + gapPx
        dragOffset += dy
        // Past half the way to the next place it takes it, the offset giving back how far its place moved
        // so it stays under the finger; a loop, so a fast flick passes several in one event.
        // A pin holds the row against its place moving, and would undo this one too, then slide it off.
        val pinned = row == pinnedRow || (block != null && folderKey(block) == pinnedRow)
        repeat(dragOrder.size * 2 + 2) {
            val down = dragOffset > dragBias
            val step = if (block != null) {
                groupStep(dragOrder, folders::get, block, ::isOpen, down)
            } else {
                rowStep(dragOrder, folders::get, row, dragFolder, ::isOpen, down)
            }
            if (step == null) {
                // Held inside its group: a timer's kind is its group.
                dragOffset = if (down) minOf(dragOffset, dragBias) else maxOf(dragOffset, dragBias)
                return
            }
            val shift = step.passes.sumOf { ((rowHeights[it] ?: own) + gapPx).toDouble() }.toFloat()
            // An edge crossed moves no row: half a row of finger, its place reckoned on by as much.
            val way = when {
                shift == 0f -> stride / 2
                down -> shift - dragBias
                else -> shift + dragBias
            }
            val beyond = if (down) dragOffset - dragBias > way / 2 else dragOffset - dragBias < -way / 2
            if (!beyond) return
            // The list holds its top row in place by key: were that a row this step moves, the whole list
            // would shift under the finger, the row with it, by however the list happened to be scrolled.
            // Held by index instead, nothing scrolls, and the row's place moves by exactly `shift`.
            val top = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            val touched = step.passes.map { it.value } + row.value +
                listOfNotNull(folders[row], step.folder, block).map { folderKey(it).value }
            if (top != null && top.key in touched) {
                listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
            dragOrder = step.order
            if (block == null) dragFolder = step.folder
            if (shift == 0f) {
                dragBias += if (down) stride / 2 else -stride / 2
            } else {
                val moved = if (down) shift else -shift
                dragOffset -= moved
                dragBias = 0f
                if (pinned) pinTop[0] += moved
            }
        }
    }
    fun endDrag() {
        val row = dragging ?: return
        dragging = null
        dragOffset = 0f
        dragBias = 0f
        val group = latestGroups.firstOrNull { it.kind == dragKind }
        val rows = group?.rows.orEmpty()
        val sorted = group?.sorted == true
        val block = dragBlock
        dragBlock = null
        if (block != null) {
            onReorder(dragOrder)
            return
        }
        val dragged = rows.firstOrNull { it.id == row }
        val was = dragFrom
        val landed = dragFolder
        if (dragged != null && landed != was) {
            val draft = drafts[row]
            val undo = draft != null && draft.group == was
            if (landed == null) {
                drafts = drafts - row
            } else {
                // A member of another group keeps the time it had before it first joined, if that join
                // was this edit mode's, as undoing it would give back.
                val former = if (undo) draft!!.former else (dragged.time as? RowTime.Alarm)?.alarm?.let { it.hour to it.minute }
                drafts = drafts + (row to Draft(landed, former))
            }
            folderMoves = folderMoves + (row to landed)
            onMoveToGroup(row, landed, undo)
        }
        if (sorted) {
            // The time decides the rest: only a group's own order is the user's.
            if (landed != null) {
                val inLanded = rows.associate { it.id to if (it.id == row) landed else folderNow(it) }
                onReorder(dragOrder.filter { inLanded[it] == landed })
            }
            dragKind = null
        } else {
            onReorder(dragOrder)
        }
    }

    // Where each row's place is on screen, outside its own translation.
    val slotTops = remember { mutableMapOf<TimerId, Float>() }
    var pins by remember { mutableIntStateOf(0) }
    // Where the pinned row was drawn apart from its place when the pin began.
    val pinStart = remember { floatArrayOf(0f) }
    val titleLead = with(LocalDensity.current) { TitleLead.toPx() }
    // Counted rather than measured: once the push takes a row's place off screen, the list has not laid
    // out the rows between, and puts it just past the edge. As leaving edit mode counts its end's room.
    fun hiddenAbove(row: TimerId): Float {
        val fallback = rowHeights[row] ?: 0
        val titleFallback = titleHeights.values.maxOrNull() ?: 0
        // The list holds its first visible item where it is by key, so what edit mode shows or hides
        // above that item pushes nothing: only what lies between it and the held row counts. Counted
        // from the top regardless, a push never came, and the rows edit mode shows below the held one
        // waited for it unseen, then popped in.
        val order = buildList {
            for (group in allGroups) {
                add("title-${group.kind}")
                folderEntries(group) { true }.forEach { entry ->
                    add(if (entry is FolderEntry.Header) entry.key.value else (entry as FolderEntry.Member).row.id.value)
                }
            }
        }
        val anchor = order.indexOf(listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key)
        fun pushes(key: String) = order.indexOf(key) > anchor
        var sum = 0f
        for ((index, group) in allGroups.withIndex()) {
            // A folder's own row stands where its first member does.
            val at = group.rows.indexOfFirst { it.id == row || (it.folder != null && folderKey(it.folder) == row) }
            // Off rows, and the members of folded groups, which edit mode opens.
            val hidden = (if (at >= 0) group.rows.take(at) else group.rows)
                .filter { !it.on || (it.folder != null && it.folder !in openFolders && it.folder in group.folders) }
                .filter { pushes(it.id.value) }
            sum += hidden.sumOf { (rowHeights[it.id] ?: fallback) + gapPx.toDouble() }.toFloat()
            if (group.rows.none { it.on } && pushes("title-${group.kind}")) {
                sum += (titleHeights[group.kind] ?: titleFallback) + gapPx
                // The group after it is no longer first, and its title gains the gap above it.
                if (index == 0) sum += titleLead
            }
            if (at >= 0) break
        }
        return sum
    }
    fun pin(row: TimerId) {
        val slot = slotTops[row] ?: return
        // Mid-slide, a row is not at its place: it is pinned where it is drawn.
        val shift = if (row == pinnedRow) pinShift else 0f
        pinTop[0] = slot + shift
        pinStart[0] = shift
        pinPush[0] = hiddenAbove(row)
        pinnedRow = row
        pinFollowing = true
        pinShift = shift
        // A pin cut short leaves its scroll's progress, which the rows this one shows would start from.
        pinScrollBy[0] = 0f
        pinScrolled.floatValue = 0f
        pins++
    }
    LaunchedEffect(pins) {
        if (pinnedRow == null) return@LaunchedEffect
        // Nothing shown above it, nothing to undo: the list lays out within a frame or two.
        val start = pinStart[0]
        val moved = withTimeoutOrNull(PinWaitMs) { snapshotFlow { pinShift - start }.first { abs(it) >= 1f } }
        // Off screen, the list puts the row's place just past its edge without laying out the rows
        // between: real only if that agrees with the push counted from the rows.
        var placeIsReal = false
        val pushed = moved?.let {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { item -> item.key == pinnedRow?.value }
            val onScreen = item != null && item.offset < info.viewportEndOffset &&
                item.offset + item.size > info.viewportStartOffset
            placeIsReal = onScreen || abs(abs(it) - pinPush[0]) < 1f
            if (onScreen) it else kotlin.math.sign(it) * pinPush[0]
        }
        if (pushed != null) {
            // An accordion seen from the held band: the rows above spread upward, those below
            // downward. A list too short to scroll that far takes the room at its end for as long as
            // edit mode lasts. All of it at first — how far the list can scroll is unknown while its
            // end is off screen — and whatever is still below the screen afterwards is taken back,
            // where nothing can be seen to move.
            val added = if (pushed < 0f) -pushed else 0f
            if (added > 0f) {
                endHold.floatValue += added
                withFrameNanos {} // the list measures its new end before scrolling into it
            }
            try {
                pinScrollBy[0] = -pushed
                // Leaving, the list may not go as far as the push — its top stops it, or the end's room
                // going pulls it further. Held where it was, the row was crossed by the rows sliding
                // round it, then slid after them; it gives up the push with them instead, cancelled only
                // by what the list really scrolls. Where its place is not real, it stays held.
                val follows = pushed > 0f && placeIsReal
                if (follows) pinFollowing = false
                listState.pinScroll(-pushed, pinScrolled) { progress ->
                    if (follows) pinShift = start + pushed * (1f - progress)
                }
            } catch (e: CancellationException) {
                // Another scroll took the list: the pin still ends, or the row stays where it was held.
                ensureActive()
            }
            if (added > 0f) {
                val info = listState.layoutInfo
                val end = info.visibleItemsInfo.lastOrNull { it.key == EndKey }
                val below = end?.let { (it.offset + it.size - info.viewportEndOffset).toFloat() } ?: Float.MAX_VALUE
                endHold.floatValue -= below.coerceIn(0f, added)
            }
        }
        pinFollowing = false
        animate(pinShift, 0f, animationSpec = Motion.move()) { value, _ -> pinShift = value }
        pinnedRow = null
        // The rows that left have faded by now; a later exit without a pin holds none back.
        pinScrolled.floatValue = 0f
        pinScrollBy[0] = 0f
    }

    // Held near the list's top or bottom edge, the list scrolls, the faster the nearer the edge, so a row
    // can be carried past what is on screen. The row is moved back by what the list scrolled, so it
    // stays under the finger, and passes its neighbours as it would under a moving finger. Not past
    // its group's ends, where it could go no further anyway.
    val edgePx = with(LocalDensity.current) { ScrollEdge.toPx() }
    val speedPx = with(LocalDensity.current) { ScrollSpeed.toPx() }
    val slop = LocalViewConfiguration.current.touchSlop
    LaunchedEffect(dragging) {
        val row = dragging ?: return@LaunchedEffect
        // Moved away from where it was held, not jittered there; and not while a pin scrolls the list.
        snapshotFlow { abs(fingerTravel) >= slop && pinnedRow == null }.first { it }
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1_000_000_000f
            last = now
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == row.value } ?: continue
            val top = item.offset + dragOffset + pinShift
            val bottom = top + item.size
            val at = dragOrder.indexOf(row)
            val depth = when {
                at > 0 && top < info.viewportStartOffset + edgePx ->
                    -((info.viewportStartOffset + edgePx - top) / edgePx).coerceAtMost(1f)
                at < dragOrder.lastIndex && bottom > info.viewportEndOffset - edgePx ->
                    ((bottom - (info.viewportEndOffset - edgePx)) / edgePx).coerceAtMost(1f)
                else -> 0f
            }
            if (depth == 0f) continue
            val scrolled = listState.scrollBy(depth * speedPx * seconds)
            drag(scrolled)
        }
    }

    // The row whose delete has been tapped once, red and waiting for the second tap. Disarmed by any
    // touch elsewhere, by leaving edit mode, or by waiting — the wait held while a finger is down, and
    // never under TalkBack, where finding the button again takes longer than any wait.
    var armed by remember { mutableStateOf<TimerId?>(null) }
    var armedButton by remember { mutableStateOf<Rect?>(null) }
    // Each alarm group's unrolling and its delete's red, as states read only where its outline is drawn.
    val folderUnroll = remember { mutableMapOf<String, State<Float>>() }
    val folderDoom = remember { mutableMapOf<String, State<Float>>() }
    // How far below its folder each group's last member ends, kept for folding once the members are gone.
    val folderExtent = remember { mutableMapOf<String, Float>() }
    var fingerDown by remember { mutableStateOf(false) }
    val exploring = rememberTouchExploration()
    LaunchedEffect(editing) { if (!editing) armed = null }
    // fingerDown is watched inside rather than keyed on: written on every touch, read in composition it
    // recomposed the whole list, every row included, on each finger down and up.
    LaunchedEffect(armed, exploring) {
        if (armed == null || exploring) return@LaunchedEffect
        snapshotFlow { fingerDown }.collectLatest { down ->
            if (!down) {
                delay(DisarmMs)
                armed = null
            }
        }
    }
    val screen = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // The list scrolls under the header, so its top edge says when there is more above.
    val topFade = animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "overviewTopFade")
    val bottomFade = animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "overviewBottomFade")
    val list = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val band = with(LocalDensity.current) { EdgeFade.toPx() }
    // Where fadingEdges' two ramps lie across a row's time, in shares of its height.
    val restFade = remember(band) {
        { time: LayoutCoordinates ->
            val box = list[0]?.takeIf { it.isAttached }
            val height = time.size.height.toFloat()
            if (box == null || height <= 0f) {
                RestFade(0f, 1f, 0f, 0f, 1f, 0f)
            } else {
                val y = box.localPositionOf(time, Offset.Zero).y
                val bottom = box.size.height - y
                RestFade(
                    topFrom = -y / height,
                    topTo = (band - y) / height,
                    top = topFade.value,
                    bottomFrom = (bottom - band) / height,
                    bottomTo = bottom / height,
                    bottom = bottomFade.value,
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = if (embedded) Color.Transparent else MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        // The page around it has already kept clear of the system bars.
        contentWindowInsets = if (embedded) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onGloballyPositioned { screen[0] = it }
                // Sees every touch before the rows do, and consumes none.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            fingerDown = event.changes.any { it.pressed }
                            // A held row follows the finger as measured here: in the row's own
                            // coordinates, the list moving it under a still finger read as a drag.
                            if (dragging != null) {
                                event.changes.firstOrNull { it.pressed && it.previousPressed }?.let {
                                    val dy = it.position.y - it.previousPosition.y
                                    if (dy != 0f) {
                                        fingerTravel += dy
                                        drag(dy)
                                    }
                                }
                            }
                            if (armed == null) continue
                            val elsewhere = event.changes.any { change ->
                                change.changedToDown() &&
                                    screen[0]?.localToRoot(change.position)?.let { armedButton?.contains(it) } != true
                            }
                            if (elsewhere) armed = null
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Pinned: what it holds is for the whole list, wherever it has been scrolled to. Settings is
            // app-wide, so it belongs up here rather than to any one page (§9c.6).
            Row(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(start = 24.dp, end = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!embedded) Text(text = stringResource(R.string.overview_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                EditToggle(editing = editing, onToggle = { editing = !editing })
                if (!embedded) {
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                }
            }
            // An alarm group's own row (PLAN §22): the folder its members unroll from.
            // How far each is unrolled and how red it is, read where its outline is drawn.
            @Composable
            fun LazyItemScope.FolderItem(group: OverviewGroup, entry: FolderEntry.Header) {
                val key = entry.key
                val folder = entry.folder
                if (key == pinnedRow) {
                    val container = LocalPinnableContainer.current
                    DisposableEffect(container) {
                        val handle = container?.pin()
                        onDispose { handle?.release() }
                    }
                }
                val unroll = animateFloatAsState(if (entry.open && entry.shownMembers > 0) 1f else 0f, Motion.move(), label = "folderUnroll")
                val doom = animateFloatAsState(if (armed == key) 1f else 0f, Motion.move(), label = "folderDoomed")
                SideEffect {
                    folderUnroll[folder.id] = unroll
                    folderDoom[folder.id] = doom
                }
                val anchor = entry.members.first().id
                val lifted = dragging != null && dragBlock == folder.id
                FolderPill(
                    members = entry.members,
                    group = folder,
                    open = entry.open,
                    draggable = !group.sorted,
                    lifted = lifted,
                    // Picked up, it folds, and stays folded where it is put: a tap unrolls it again.
                    onDragStart = {
                        if (isOpen(folder.id)) toggleFolder(folder.id)
                        startDrag(group, anchor, block = folder.id)
                    },
                    onDragEnd = ::endDrag,
                    editing = editing,
                    timeSource = timeSource,
                    pureBackground = pureBackground,
                    armed = armed == key,
                    onToggle = { toggleFolder(folder.id) },
                    onSetOn = { on -> onSetGroupOn(folder.id, on) },
                    onLongPress = {
                        if (!editing) pin(key)
                        editing = true
                        if (!group.sorted) {
                            if (isOpen(folder.id)) toggleFolder(folder.id)
                            startDrag(group, anchor, block = folder.id)
                        }
                    },
                    onDeleteTap = { bounds ->
                        if (armed == key) {
                            armed = null
                            onDeleteGroup(folder.id)
                        } else {
                            armed = key
                            armedButton = bounds
                        }
                    },
                    onDeletePlaced = { bounds -> if (armed == key) armedButton = bounds },
                    modifier = Modifier
                        .onPlaced {
                            val top = it.positionInRoot().y
                            slotTops[key] = top
                            if (key == pinnedRow && pinFollowing) pinShift = pinTop[0] - top
                        }
                        .then(
                            if (lifted || key == pinnedRow) {
                                Modifier.zIndex(1f).graphicsLayer {
                                    translationY = (if (lifted) dragOffset else 0f) + if (key == pinnedRow) pinShift else 0f
                                }
                            } else {
                                Modifier.animateItem(fadeInSpec = ListFade, placementSpec = placement(pinnedRow != null))
                            },
                        )
                        .onSizeChanged { rowHeights[key] = it.height }
                        .padding(horizontal = 16.dp),
                )
            }
            val neutral = neutralColorScheme(pureBackground)
            val outlineColours = FolderColours(
                line = neutral.outline,
                fill = neutral.onSurface.copy(alpha = FolderFillAlpha),
                doomLine = MaterialTheme.colorScheme.error,
                doomFill = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
            )
            // The stretch past either end drawn round the outlines too, not only the rows: drawn by the
            // list itself, it pulled the rows out of outlines that stayed where they were.
            val overscroll = rememberOverscrollEffect()
            CompositionLocalProvider(LocalRestFade provides restFade) { LazyColumn(
                state = listState,
                overscrollEffect = overscroll?.withoutVisualEffect(),
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .onPlaced { list[0] = it }
                    .fadingEdges({ topFade.value }, { bottomFade.value })
                    .overscroll(overscroll)
                    .drawBehind { drawFolderOutlines(listState, groups, folderUnroll, folderDoom, folderExtent, ::isOpen, pinnedRow, pinShift, outlineColours) },
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                item(key = "top") { Spacer(Modifier.height(4.dp)) }
                groups.forEachIndexed { index, group ->
                    // Animated items throughout, so a timer made pushes everything below it aside.
                    item(key = "title-${group.kind}") {
                        // The egg's group has no title: an item of no height, so the list's items still
                        // count as focusIndex counts them.
                        if (group.kind == null) {
                            Spacer(Modifier.animateItem(placementSpec = placement(pinnedRow != null)))
                            return@item
                        }
                        Row(
                            // The end centres the + over the rows' buttons below it.
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = arrivalFade(group.rows.none { it.on } && pinnedRow != null),
                                    placementSpec = placement(pinnedRow != null),
                                )
                                .then(if (group.rows.any { it.on }) Modifier else standStill)
                                .onSizeChanged { titleHeights[group.kind] = it.height }
                                .fillMaxWidth()
                                .padding(start = 32.dp, end = 32.dp, top = if (index > 0) TitleLead else 0.dp)
                                // The button's height, so a group without one has the same title row.
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(groupTitle(group.kind)),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Squiggle(Modifier.weight(1f).padding(horizontal = 12.dp))
                            if (group.kind.addable) {
                                val add = @Composable {
                                    Icon(imageVector = Icons.Filled.Add, contentDescription = addLabel(group.kind)?.let { stringResource(it) })
                                }
                                // Filled in the app's colours, as the rows' buttons are; under pure black,
                                // a white disc, the app's other buttons' look there.
                                if (pureBackground) {
                                    FilledIconButton(
                                        onClick = { onAdd(group.kind) },
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.onSurface,
                                            contentColor = MaterialTheme.colorScheme.surface,
                                        ),
                                        content = add,
                                    )
                                } else {
                                    FilledTonalIconButton(onClick = { onAdd(group.kind) }, content = add)
                                }
                            }
                        }
                    }
                    folderEntries(group, ::isOpen).forEach { entry ->
                    if (entry is FolderEntry.Header) {
                        item(key = entry.key.value) { FolderItem(group, entry) }
                        return@forEach
                    }
                    val row = (entry as FolderEntry.Member).row
                    val slice = entry.slice
                    // Inside a group: not moved by a drag of its own yet, and red with it while its delete waits.
                    val inFolder = slice != null
                    val folderArmed = inFolder && armed == folderKey(row.folder!!)
                    // Shown only because edit mode unrolled its group: it arrives as a row switched off does.
                    val shownByEdit = !row.on || (inFolder && row.folder !in openFolders)
                    item(key = row.id.value) {
                        val dragged = dragging == row.id && dragBlock == null
                        if (row.id == pinnedRow) {
                            val container = LocalPinnableContainer.current
                            DisposableEffect(container) {
                                val handle = container?.pin()
                                onDispose { handle?.release() }
                            }
                        }
                        OverviewPill(
                            row = row,
                            timeSource = timeSource,
                            pureBackground = pureBackground,
                            editing = editing,
                            lifted = dragged,
                            draggable = group.kind != null && row.id != NoAlarm && (!group.sorted || group.kind == TimerKind.ALARM),
                            // Once the row has the group's time: on its way in, it still has its own.
                            // And only if the time changes: one rejoining, or already at the group's, has nothing to say.
                            former = drafts[row.id]?.takeIf { it.group == row.folder && !row.visiting }?.former
                                ?.takeIf { was -> (row.time as? RowTime.Alarm)?.alarm?.let { it.hour to it.minute } != was },
                            doomed = folderArmed,
                            switchEnabled = row.folder?.let { group.folders[it]?.on } != false,
                            onSetOn = { on -> onSetOn(row.id, on) },
                            onDragStart = { startDrag(group, row.id) },
                            onLongPress = {
                                if (!editing) pin(row.id)
                                editing = true
                                startDrag(group, row.id)
                            },
                            onDragEnd = ::endDrag,
                            // A drag is not something a screen reader can make.
                            moveActions = if (!editing || group.kind == null || group.sorted || inFolder) emptyList() else listOfNotNull(
                                CustomAccessibilityAction(stringResource(R.string.action_move_up)) {
                                    startDrag(group, row.id)
                                    val from = dragOrder.indexOf(row.id)
                                    if (from > 0) move(from, from - 1)
                                    endDrag()
                                    from > 0
                                },
                                CustomAccessibilityAction(stringResource(R.string.action_move_down)) {
                                    startDrag(group, row.id)
                                    val from = dragOrder.indexOf(row.id)
                                    if (from < dragOrder.lastIndex) move(from, from + 1)
                                    endDrag()
                                    from < dragOrder.lastIndex
                                },
                            ),
                            // The tracker and the clock are one per phone: nothing to delete them for.
                            // Nor the last of a kind, greyed rather than gone so the row keeps its shape.
                            // Except an alarm's: the alarms' page has a face for none.
                            deletable = group.kind?.addable == true,
                            canDelete = group.rows.size > 1 || group.kind == TimerKind.ALARM,
                            armed = armed == row.id,
                            // With the button's bounds, so the second tap is not taken for one elsewhere.
                            onDeleteTap = { bounds ->
                                if (armed == row.id) {
                                    armed = null
                                    onDelete(row.id)
                                } else {
                                    armed = row.id
                                    armedButton = bounds
                                }
                            },
                            onDeletePlaced = { bounds -> if (armed == row.id) armedButton = bounds },
                            // While editing, a tap on a card is done with editing rather than a way into
                            // its page: the card was a place to work on, not a thing being opened. One that
                            // stays shown stays where it is, so a second tap opens it.
                            onOpen = {
                                if (editing) {
                                    if (row.on) pin(row.id)
                                    editing = false
                                } else {
                                    onOpen(row.id)
                                }
                            },
                            onControl = { action -> onControl(row.id, action) },
                            onMakeAlarm = { onAdd(TimerKind.ALARM) },
                            // Held, it follows the finger above the others while they slide aside into
                            // its old place; at rest, it moves as any item does.
                            // Pinned, it keeps its own translation until the pin is over, let go or not.
                            modifier = Modifier
                                .onPlaced {
                                    val top = it.positionInRoot().y
                                    slotTops[row.id] = top
                                    // After placing and before drawing, so no frame shows it carried off.
                                    if (row.id == pinnedRow && pinFollowing) pinShift = pinTop[0] - top
                                }
                                .then(
                                    if (dragged || row.id == pinnedRow) {
                                        Modifier.zIndex(1f).graphicsLayer {
                                            translationY = (if (dragged) dragOffset else 0f) +
                                                if (row.id == pinnedRow) pinShift else 0f
                                        }
                                    } else {
                                        Modifier.animateItem(
                                            fadeInSpec = arrivalFade(shownByEdit && pinnedRow != null),
                                            placementSpec = placement(pinnedRow != null),
                                        ).then(if (shownByEdit) standStill else Modifier)
                                    },
                                )
                                .onSizeChanged { rowHeights[row.id] = it.height }
                                .padding(horizontal = 16.dp),
                        )
                    }
                    }
                }
                // Read in layout, so the room given back after edit mode re-measures and recomposes nothing.
                item(key = EndKey) {
                    Spacer(
                        Modifier.layout { measurable, constraints ->
                            val height = 24.dp.roundToPx() + endHold.floatValue.roundToInt()
                            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                            layout(placeable.width, height) { placeable.place(0, 0) }
                        },
                    )
                }
            } }
        }
    }
}

/**
 * Edit mode's switch: filled while on, as the corner's toggles show theirs, and the glyph saying which
 * way the press goes.
 */
@Composable
private fun EditToggle(editing: Boolean, onToggle: () -> Unit) {
    val fill by animateColorAsState(
        if (editing) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        label = "editFill",
    )
    IconButton(
        onClick = onToggle,
        colors = IconButtonDefaults.iconButtonColors(containerColor = fill),
    ) {
        SwapIn(editing) { on ->
            Icon(
                imageVector = if (on) Icons.Filled.Check else Icons.Filled.Edit,
                contentDescription = stringResource(if (on) R.string.overview_done_editing else R.string.overview_edit),
            )
        }
    }
}

/**
 * One thing in place of another in the same spot: the arriving one grows in over the leaving one, which
 * shrinks away — never both legible at once for long.
 */
@Composable
private fun <T> SwapIn(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = target,
        transitionSpec = {
            (fadeIn(SwapFade) + scaleIn(SwapScale, initialScale = 0.6f)) togetherWith
                (fadeOut(SwapFade) + scaleOut(SwapScale, targetScale = 0.6f)) using
                SizeTransform(clip = false) { _, _ -> SwapSize }
        },
        contentAlignment = Alignment.Center,
        modifier = modifier,
        label = "swapIn",
    ) { content(it) }
}

/**
 * [keep] [SwapIn]'s look, with both kept built: the row's button left the composition in edit mode and was
 * built again on the way out — the lag leaving edit mode, and its wave starting over. One number drives
 * both, read in layout and draw: the width between them, and each one's grow and fade. At rest only the
 * one showing is placed, so the other takes no touch; the button hidden counts as not shown, so it ticks
 * nothing. [second] is built the first time it is wanted, and moves its parts itself ([SwapMotion]).
 */
@Composable
private fun KeptSwap(
    toSecond: Boolean,
    first: @Composable (SwapMotion) -> Unit,
    second: @Composable (SwapMotion) -> Unit,
    /** Drawn over both while the swap is between them, from its progress; [first] then only fades. */
    morph: (DrawScope.(Float) -> Unit)? = null,
) {
    val t = animateFloatAsState(if (toSecond) 1f else 0f, if (morph != null) SwapMorph else SwapScale, label = "keptSwap")
    var secondBuilt by remember { mutableStateOf(toSecond) }
    SideEffect { if (toSecond) secondBuilt = true }
    val arriving by rememberUpdatedState(toSecond)
    val motion = remember(t) { SwapMotion(t) { arriving } }
    val shown = LocalPageShown.current
    val drawMorph by rememberUpdatedState(morph)
    Layout(
        modifier = Modifier.drawWithContent {
            drawContent()
            val p = t.value
            if (p > 0f && p < 1f) drawMorph?.invoke(this, p)
        },
        content = {
            Box(
                if (morph != null) {
                    Modifier // it hides its own parts as the morph takes them over (SwapMotion)
                } else {
                    Modifier.swapPart(t, isSecond = false, toSecond)
                },
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalPageShown provides (shown && !toSecond)) { first(motion) }
            }
            Box(contentAlignment = Alignment.Center) {
                if (secondBuilt || toSecond) second(motion)
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val a = measurables[0].measure(loose)
        val b = measurables[1].measure(loose)
        val p = t.value
        val width = lerp(a.width, b.width, p)
        val height = lerp(a.height, b.height, p)
        // Against the end, not centred: centred, the wider one stuck out past the row's edge while the
        // width grew, and the card's clip uncovered it like a blind rather than letting it zoom.
        layout(width, height) {
            if (p < 1f) a.place(width - a.width, (height - a.height) / 2)
            if (p > 0f) b.place(width - b.width, (height - b.height) / 2)
        }
    }
}

/**
 * One side of a [KeptSwap], as [SwapIn] moves its two: each grows from 0.6 or shrinks to it over the
 * whole swap, and both fades happen in its first half, the arriving one in and the leaving one out.
 */
private fun Modifier.swapPart(t: State<Float>, isSecond: Boolean, toSecond: Boolean): Modifier = graphicsLayer {
    val p = if (isSecond) t.value else 1f - t.value // how far this side is in
    val scale = lerp(0.6f, 1f, p)
    scaleX = scale
    scaleY = scale
    alpha = if (isSecond == toSecond) (2f * p).coerceIn(0f, 1f) else (2f * p - 1f).coerceIn(0f, 1f)
}

/**
 * How a [KeptSwap]'s second side moves its parts, from the swap's one number: an icon zooms in its place,
 * as [SwapIn]'s do; a control that was not there slides in from past the row's end, whose edge hides it.
 */
@Stable
private class SwapMotion(private val t: State<Float>, private val arriving: () -> Boolean) {
    val zoom: Modifier = Modifier.graphicsLayer {
        val p = t.value
        val scale = lerp(0.6f, 1f, p)
        scaleX = scale
        scaleY = scale
        alpha = if (arriving()) (2f * p).coerceIn(0f, 1f) else (2f * p - 1f).coerceIn(0f, 1f)
    }

    /** Shown only at the end: until then the morph draws it ([drawSwitchMorph]). */
    val handover: Modifier = Modifier.graphicsLayer { alpha = if (t.value >= 1f) 1f else 0f }

    /** Shown only at the start: from there the morph draws it. */
    val buttonHandover: Modifier = Modifier.graphicsLayer { alpha = if (t.value <= 0f) 1f else 0f }

    /** How far the swap is, for a part fading along it. Read where drawn. */
    val progress: Float get() = t.value

    /**
     * On the way to the second side and not there yet: a wave calms only then, to hide where the fill
     * starts. Arrived, it is hidden and grows back unseen, so the way back starts already waving.
     */
    val calming: Boolean get() = arriving() && t.value < 1f
}

/**
 * What a row's button looks like, for the morph to start from: written by [QuickButton] after each
 * composition, read only while drawing.
 */
private class ButtonLook {
    var present = false
    /** 0 filled, 1 hollow (its ring showing), as the button animates between them. */
    var outline = 0f
    var painter: Painter? = null
    var glyph: Color = Color.Unspecified
}

/**
 * The row's button turning into its switch, as the user pictured it: the button grows a tail on its left
 * that becomes the track, and itself shrinks into the thumb, its glyph shrinking and fading with it. All of
 * it together over the whole swap: a hollow button's circle fills in as it goes while its ring fades
 * where it is. Geometry is Material's switch at the end of [EditControls]; the real switch takes over at 1.
 */
private fun DrawScope.drawSwitchMorph(p: Float, look: ButtonLook, on: Boolean, fill: Color, colors: SwitchColors) {
    if (!look.present) return
    val g = FastOutSlowInEasing.transform(p)
    val right = size.width
    val cy = size.height / 2f
    val buttonR = MorphButton.toPx() / 2f
    val buttonCx = right - buttonR
    val trackRight = right - MorphSwitchEnd.toPx()
    val trackLeft = trackRight - MorphTrackWidth.toPx()
    val thumbR = (if (on) MorphThumbOn else MorphThumbOff).toPx() / 2f
    val thumbCx = if (on) trackRight - MorphThumbInset.toPx() else trackLeft + MorphThumbInset.toPx()
    val half = lerp(buttonR, MorphTrackHeight.toPx() / 2f, g)
    val left = lerp(buttonCx - buttonR, trackLeft, g)
    val end = lerp(buttonCx + buttonR, trackRight, g)
    val alpha = lerp(1f, g, look.outline)
    val trackColour = if (on) colors.checkedTrackColor else colors.uncheckedTrackColor
    val thumbColour = if (on) colors.checkedThumbColor else colors.uncheckedThumbColor
    val corner = CornerRadius(half)
    drawRoundRect(lerp(fill, trackColour, g), Offset(left, cy - half), Size(end - left, half * 2f), corner, alpha = alpha)
    if (!on) {
        val stroke = MorphBorder.toPx()
        drawRoundRect(
            colors.uncheckedBorderColor,
            Offset(left + stroke / 2f, cy - half + stroke / 2f),
            Size(end - left - stroke, half * 2f - stroke),
            CornerRadius(half - stroke / 2f),
            alpha = alpha * g,
            style = Stroke(stroke),
        )
    }
    val radius = lerp(buttonR, thumbR, g)
    val centre = Offset(lerp(buttonCx, thumbCx, g), cy)
    // A hollow button's squiggle moves and shrinks with the circle (QuickButton), keeping its wave. The fill
    // starts as a line along the squiggle's middle, widens outward over the wave first, then inward to the
    // centre: the squiggle is covered as it fades, never flattened, and nothing starts out thick.
    val middle = radius * MorphRingMiddle
    val outer = lerp(radius, lerp(middle, radius, (g * 3f).coerceAtMost(1f)), look.outline)
    val inner = lerp(0f, lerp(middle, 0f, g), look.outline)
    val circleColour = lerp(fill, thumbColour, g)
    // Faint while it is still a thin line between the wave's peaks, solid once it covers them.
    val fillAlpha = lerp(1f, (g * 3f).coerceAtMost(1f), look.outline)
    if (inner <= 0.5f) {
        drawCircle(circleColour, outer, centre, alpha = fillAlpha)
    } else if (outer - inner > 0.01f) {
        drawCircle(circleColour, (outer + inner) / 2f, centre, alpha = fillAlpha, style = Stroke(outer - inner))
    }
    // The glyph rides the circle, shrinking with it, fading out by the time it is a thumb.
    val painter = look.painter ?: return
    val side = MorphGlyph.toPx() * radius / buttonR
    translate(centre.x - side / 2f, centre.y - side / 2f) {
        with(painter) { draw(Size(side, side), alpha = 1f - g, colorFilter = ColorFilter.tint(look.glyph)) }
    }
}

private val SwapMorph = Motion.layout<Float>()
private val MorphGlyph = 24.dp
/** Where the squiggle runs, as a share of the button's radius: the line a hollow button's fill starts on. */
private const val MorphRingMiddle = 0.75f

/** Where the morph's circle goes from the button's centre: right to an on switch's thumb, left to an off one's. */
private fun morphShift(on: Boolean): Dp =
    if (on) MorphButton / 2 - MorphSwitchEnd - MorphThumbInset
    else MorphButton / 2 - MorphSwitchEnd - MorphTrackWidth + MorphThumbInset

/** The thumb's size as a share of the button's: what the circle, and a squiggle riding it, shrink to. */
private fun morphShrink(on: Boolean): Float = (if (on) MorphThumbOn else MorphThumbOff) / MorphButton
// Material's switch, and the button, as drawn at the row's end.
private val MorphButton = 48.dp
private val MorphSwitchEnd = 4.dp
private val MorphTrackWidth = 52.dp
private val MorphTrackHeight = 32.dp
private val MorphThumbOn = 24.dp
private val MorphThumbOff = 16.dp
private val MorphThumbInset = 16.dp
private val MorphBorder = 2.dp

private val SwapFade = tween<Float>(durationMillis = Motion.MoveMs / 2, easing = FastOutSlowInEasing)
private val SwapScale = Motion.move<Float>()
private val SwapSize = Motion.move<IntSize>()

/**
 * One timer: a pill in its own colours, its time, and the one control its kind offers — or, while
 * [editing], a handle to drag it by, and delete and an on/off switch in place of that control.
 */
@Composable
private fun OverviewPill(
    row: OverviewRow,
    timeSource: TimeSource,
    pureBackground: Boolean,
    editing: Boolean,
    deletable: Boolean,
    canDelete: Boolean,
    armed: Boolean,
    onDeleteTap: (buttonBounds: Rect?) -> Unit,
    onDeletePlaced: (Rect) -> Unit,
    lifted: Boolean,
    /** Off for a row in a sorted group, or the egg's: then edit mode shows no handle. */
    draggable: Boolean,
    /** Going with its whole group, whose delete is waiting for the second tap (PLAN §22). */
    doomed: Boolean = false,
    /** An alarm's switch, off while its group's is (PLAN §22): disabled rather than doing nothing. */
    switchEnabled: Boolean = true,
    /** The time an alarm had before a join not settled yet (PLAN §22), as hour and minute. */
    former: Pair<Int, Int>? = null,
    onSetOn: (Boolean) -> Unit,
    onDragStart: () -> Unit,
    onLongPress: () -> Unit,
    onDragEnd: () -> Unit,
    moveActions: List<CustomAccessibilityAction>,
    onOpen: () -> Unit,
    onControl: (QuickAction) -> Unit,
    onMakeAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialTheme(colorScheme = timerColorScheme(row.colour, pureBackground, swapped = row.swapped)) {
        // Under pure black a container colour read as the row being selected, so there it is only a
        // tint — taken before pure black flattens it, as the Settings page list's rows take theirs.
        // Switched off, no tint at all: an outline of where it would be. Lifted, a shade nearer its
        // content colour, as a Settings page row turns a step lighter while dragged.
        val baseContent = if (pureBackground) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer
        val resting = when {
            // Grey, wearing no colour: it is not an alarm yet, only the place for one. Under pure black
            // too, from the scheme before black flattens its surfaces.
            row.id == NoAlarm -> if (pureBackground) {
                timerColorSchemeTarget(null, pureBackground = false).surfaceContainerHighest
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
            pureBackground -> timerColorSchemeTarget(row.colour, pureBackground = false, swapped = row.swapped).surfaceContainerHigh
            else -> MaterialTheme.colorScheme.secondaryContainer
        }
        // On and lifted are animated as numbers and the colours read straight from the scheme, which
        // fades by itself: animated as colours, they chased a pair's swap and trailed behind it.
        val onness by animateFloatAsState(if (row.on) 1f else 0f, label = "rowOn")
        val lift by animateFloatAsState(if (lifted && row.on) 1f else 0f, label = "rowLift")
        val shaded = lerp(resting, baseContent, LiftedShade * lift)
        val tint = shaded.copy(alpha = shaded.alpha * onness)
        val outlineVariant = MaterialTheme.colorScheme.outlineVariant
        val outline = outlineVariant.copy(alpha = outlineVariant.alpha * (1f - onness))
        // Picked up off the stack, as the Settings page list's rows are.
        val elevation by animateDpAsState(if (lifted) 8.dp else 0.dp, label = "rowLift")
        val currentOnDragEnd by rememberUpdatedState(onDragEnd)
        val currentOnLongPress by rememberUpdatedState(onLongPress)
        val currentOnDragStart by rememberUpdatedState(onDragStart)
        // Armed, the red spreads out of the delete button's circle until the card is covered: the
        // button is what the next tap acts through, and the card is what it acts on.
        val spread by animateFloatAsState(
            if (armed) 1f else 0f,
            Motion.move(),
            label = "deleteSpread",
        )
        val red = MaterialTheme.colorScheme.errorContainer
        val doom by animateFloatAsState(if (doomed) 1f else 0f, Motion.move(), label = "rowDoomed")
        val places = remember { arrayOfNulls<LayoutCoordinates>(2) } // the card, the delete button
        Surface(
            // Opens the page, or while editing, ends editing: the caller decides which.
            onClick = onOpen,
            // The page list's row as it is while being dragged: a card picked up off the stack.
            shape = RoundedCornerShape(RowRadius),
            color = lerp(tint, red, doom),
            contentColor = lerp(baseContent, MaterialTheme.colorScheme.onErrorContainer, maxOf(spread, doom)),
            border = BorderStroke(1.dp, outline),
            shadowElevation = elevation,
            modifier = modifier
                .fillMaxWidth()
                .semantics { customActions = moveActions }
                .longPressDrag(
                    onStart = { currentOnLongPress() },
                    onEnd = { currentOnDragEnd() },
                ),
        ) {
            Row(
                modifier = Modifier
                    .onGloballyPositioned { places[0] = it }
                    .drawBehind {
                        if (spread == 0f) return@drawBehind
                        val card = places[0] ?: return@drawBehind
                        val button = places[1]?.takeIf { it.isAttached } ?: return@drawBehind
                        val centre = card.localPositionOf(button, button.size.toSize().center)
                        // Far enough to reach the corner furthest from the button.
                        val reach = maxOf(centre.x, size.width - centre.x).let { x ->
                            kotlin.math.hypot(x, maxOf(centre.y, size.height - centre.y))
                        }
                        drawCircle(red, radius = reach * spread, center = centre)
                    }
                    .heightIn(min = RowHeight)
                    .padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The handle's target is the card's whole leading edge, top to bottom, as a Settings
                // page row's is; the glyph stays where the icon was. It drags at once, while anywhere
                // else on the card takes a hold first.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 56.dp, height = RowHeight)
                        .then(
                            if (!editing || !draggable) {
                                Modifier
                            } else {
                                Modifier.pointerInput(row.id) {
                                    detectDragGestures(
                                        onDragStart = { currentOnDragStart() },
                                        onDragEnd = { currentOnDragEnd() },
                                        onDragCancel = { currentOnDragEnd() },
                                        // The screen moves the row: here, its own movement reads as the finger's.
                                        onDrag = { change, _ -> change.consume() },
                                    )
                                }
                            },
                        ),
                ) {
                    SwapIn(editing && draggable) { on ->
                        Icon(
                            imageVector = if (on) Icons.Filled.DragHandle else row.icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    // The egg's row is the face alone, with no name over it.
                    if (row.time != RowTime.Face) {
                        Text(
                            text = row.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.onErrorContainer, spread),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RowTimeText(row.time, row.id, timeSource, former, outOfGroup = row.folder == null)
                }
                if (row.time is RowTime.Alarm) {
                    AlarmRowControls(
                        name = row.name,
                        alarm = row.time.alarm,
                        timeSource = timeSource,
                        editing = editing,
                        deleteArmed = armed,
                        placeholder = row.id == NoAlarm,
                        onMake = onMakeAlarm,
                        switchEnabled = switchEnabled,
                        onSetOn = onSetOn,
                        onDeleteTap = { onDeleteTap(places[1]?.takeIf { it.isAttached }?.boundsInRoot()) },
                        onDeletePlaced = { coordinates ->
                            places[1] = coordinates
                            onDeletePlaced(coordinates.boundsInRoot())
                        },
                    )
                } else if (row.time != RowTime.Face) { // the egg's: nothing to switch, delete or press
                    // Its size animates with the swap, so the time beside it narrows rather than jumping.
                    // The button turns into the switch (drawSwitchMorph); a row with no button zooms.
                    val look = remember { ButtonLook() }
                    val fill = MaterialTheme.colorScheme.primary
                    val switchColours = SwitchDefaults.colors()
                    val on = row.on
                    KeptSwap(
                        toSecond = editing,
                        first = { motion -> QuickButton(row, timeSource, onControl, look, motion) },
                        morph = { p -> drawSwitchMorph(p, look, on, fill, switchColours) },
                        second = { motion ->
                            EditControls(
                                motion = motion,
                                fromButton = look.present,
                                name = row.name,
                                deletable = deletable,
                                canDelete = canDelete,
                                armed = armed,
                                on = row.on,
                                onSetOn = onSetOn,
                                onDeleteTap = { onDeleteTap(places[1]?.takeIf { it.isAttached }?.boundsInRoot()) },
                                onDeletePlaced = { coordinates ->
                                    places[1] = coordinates
                                    onDeletePlaced(coordinates.boundsInRoot())
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickButton(
    row: OverviewRow,
    timeSource: TimeSource,
    onControl: (QuickAction) -> Unit,
    look: ButtonLook,
    /** Turning into the switch: the morph draws the circle and glyph, the ring fades in place. */
    motion: SwapMotion,
) {
    val action = quickControl(row.time, timeSource)
    SideEffect { look.present = action != null }
    if (action == null) return
    val vector = when (action) {
        QuickAction.START -> Icons.Filled.PlayArrow
        QuickAction.PAUSE -> Icons.Filled.Pause
        QuickAction.RESET -> Icons.Filled.Stop
        QuickAction.SWAP -> Icons.Filled.Autorenew
    }
    val painter = rememberVectorPainter(vector)
    val icon = @Composable {
        Icon(
            imageVector = vector,
            contentDescription = stringResource(
                when (action) {
                    QuickAction.START -> R.string.overview_start_timer
                    QuickAction.PAUSE -> R.string.overview_pause_timer
                    QuickAction.RESET -> R.string.overview_reset_timer
                    QuickAction.SWAP -> R.string.overview_swap_timer
                },
                row.name,
            ),
        )
    }
    val progress = rowProgress(row.time)
    // A pair's outline is its page's ring instead: the two members' shares of the run.
    val pair = (row.time as? RowTime.Dual)?.takeIf { it.controlled }
    // Hollow once under way, its outline the progress: the page's ring, small enough to hold the
    // button. Fresh or reset there is nothing to show yet, so it is filled as every other row's is.
    val hollow = (progress != null && progress.started) || (pair != null && pair.started)
    // Filled, in the timer's primary: tonal, it was the row's own container colour and sank into it.
    // Only filled-to-hollow is animated here, as one number: the colours come straight from the
    // scheme, which fades by itself. Animating the colours too chased a pair's swap fade, every frame
    // restarting from behind it, and the button arrived well after the row.
    val outline by animateFloatAsState(if (hollow) 1f else 0f, Motion.move(), label = "quickOutline")
    SideEffect { look.outline = outline }
    val primary = MaterialTheme.colorScheme.primary
    val container = primary.copy(alpha = primary.alpha * (1f - outline))
    val glyph = lerp(MaterialTheme.colorScheme.onPrimary, LocalContentColor.current, outline)
    SideEffect {
        look.painter = painter
        look.glyph = glyph
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(8.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
            // The squiggle rides the morph's circle, moving and shrinking with it, fading as the fill covers
            // it (drawSwitchMorph); the circle and glyph are the morph's.
            val shift = morphShift(row.on)
            val shrink = morphShrink(row.on)
            val ringAlpha = Modifier.matchParentSize().graphicsLayer {
                val g = FastOutSlowInEasing.transform(motion.progress)
                val scale = lerp(1f, shrink, g)
                scaleX = scale
                scaleY = scale
                translationX = lerp(0f, shift.toPx(), g)
                alpha = outline * (1f - g)
            }
            if (progress != null) {
                ProgressOutline(progress, timeSource, ringAlpha, morph = { motion.progress }, calm = { motion.calming })
            } else if (pair != null) {
                PairOutline(pair, row.colour, timeSource, ringAlpha, morph = { motion.progress }, calm = { motion.calming })
            }
            IconButton(
                onClick = { onControl(action) },
                colors = IconButtonDefaults.iconButtonColors(containerColor = container, contentColor = glyph),
                modifier = Modifier.size(48.dp).then(motion.buttonHandover),
                content = icon,
            )
        }
    }
}

/**
 * Edit mode's two controls. Delete takes two taps, the first arming it; armed, it turns the error
 * colour and its glyph says the next tap is final.
 */
@Composable
private fun EditControls(
    motion: SwapMotion,
    /** The row's button turns into the switch: then the morph draws it until the end. */
    fromButton: Boolean,
    name: String,
    deletable: Boolean,
    canDelete: Boolean,
    armed: Boolean,
    on: Boolean,
    onSetOn: (Boolean) -> Unit,
    onDeleteTap: () -> Unit,
    onDeletePlaced: (LayoutCoordinates) -> Unit,
) {
    val switchLabel = stringResource(if (on) R.string.overview_switch_off else R.string.overview_switch_on, name)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(8.dp))
        if (deletable) {
            Box(motion.zoom) { DeleteButton(name, canDelete, armed, onDeleteTap, onDeletePlaced) }
            Spacer(Modifier.width(8.dp))
        }
        Switch(
            checked = on,
            onCheckedChange = onSetOn,
            modifier = (if (fromButton) motion.handover else motion.zoom).semantics { contentDescription = switchLabel },
        )
        Spacer(Modifier.width(4.dp))
    }
}

/**
 * An alarm's controls. Its switch is whether it rings, in edit mode too: so nothing is swapped out,
 * and editing only opens room for delete beside it.
 */
@Composable
private fun AlarmRowControls(
    name: String,
    alarm: Alarm?,
    timeSource: TimeSource,
    editing: Boolean,
    /** Delete's first tap made, not the alarm's. */
    deleteArmed: Boolean,
    /** The row standing in for no alarms. */
    placeholder: Boolean,
    onMake: () -> Unit,
    switchEnabled: Boolean,
    onSetOn: (Boolean) -> Unit,
    onDeleteTap: () -> Unit,
    onDeletePlaced: (LayoutCoordinates) -> Unit,
) {
    val ringing = rememberArmed(alarm, timeSource).ringAt != null
    // Standing in for none, there is nothing to switch: the pencil makes the first, as its page's
    // button does.
    if (placeholder) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(onClick = onMake, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.overview_make_alarm))
            }
        }
        return
    }
    val switchLabel = stringResource(if (ringing) R.string.overview_turn_off else R.string.overview_turn_on, name)
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = editing,
            // Zoomed as the other rows' delete is, on the morph's time the rows beside it keep.
            enter = fadeIn(SwapFade) + scaleIn(SwapMorph, initialScale = 0.6f) + expandHorizontally(SwapSize),
            exit = fadeOut(SwapFade) + scaleOut(SwapMorph, targetScale = 0.6f) + shrinkHorizontally(SwapSize),
        ) {
            Row {
                Spacer(Modifier.width(8.dp))
                DeleteButton(name, canDelete = true, deleteArmed, onDeleteTap, onDeletePlaced)
            }
        }
        Spacer(Modifier.width(8.dp))
        val enabled = alarm != null && switchEnabled
        // Dimmed by its group's switch, it fades there: the switch's own disabled colours cut.
        val dim by animateFloatAsState(if (enabled) 0f else 1f, Motion.move(), label = "switchDim")
        Switch(
            checked = ringing,
            onCheckedChange = onSetOn,
            enabled = enabled,
            colors = dimmingSwitchColours(dim),
            modifier = Modifier.semantics { contentDescription = switchLabel },
        )
        Spacer(Modifier.width(4.dp))
    }
}

/** A switch's colours [dim] of the way to its disabled ones, enabled or not, so the dimming can move. */
@Composable
private fun dimmingSwitchColours(dim: Float): SwitchColors {
    val c = SwitchDefaults.colors()
    val checkedThumb = lerp(c.checkedThumbColor, c.disabledCheckedThumbColor, dim)
    val checkedTrack = lerp(c.checkedTrackColor, c.disabledCheckedTrackColor, dim)
    val checkedBorder = lerp(c.checkedBorderColor, c.disabledCheckedBorderColor, dim)
    val checkedIcon = lerp(c.checkedIconColor, c.disabledCheckedIconColor, dim)
    val uncheckedThumb = lerp(c.uncheckedThumbColor, c.disabledUncheckedThumbColor, dim)
    val uncheckedTrack = lerp(c.uncheckedTrackColor, c.disabledUncheckedTrackColor, dim)
    val uncheckedBorder = lerp(c.uncheckedBorderColor, c.disabledUncheckedBorderColor, dim)
    val uncheckedIcon = lerp(c.uncheckedIconColor, c.disabledUncheckedIconColor, dim)
    return c.copy(
        checkedThumbColor = checkedThumb, checkedTrackColor = checkedTrack,
        checkedBorderColor = checkedBorder, checkedIconColor = checkedIcon,
        uncheckedThumbColor = uncheckedThumb, uncheckedTrackColor = uncheckedTrack,
        uncheckedBorderColor = uncheckedBorder, uncheckedIconColor = uncheckedIcon,
        disabledCheckedThumbColor = checkedThumb, disabledCheckedTrackColor = checkedTrack,
        disabledCheckedBorderColor = checkedBorder, disabledCheckedIconColor = checkedIcon,
        disabledUncheckedThumbColor = uncheckedThumb, disabledUncheckedTrackColor = uncheckedTrack,
        disabledUncheckedBorderColor = uncheckedBorder, disabledUncheckedIconColor = uncheckedIcon,
    )
}

/** Where a row stands in an alarm group's outline (PLAN §22): the folder's alone, or a slice of it. */
internal enum class FolderSlice { Only, Top, Middle, Bottom }

/** What the list shows for a group's rows: plain rows, and each alarm group as its folder then members. */
internal sealed interface FolderEntry {
    /** [members] the group's rows as shown; [shownMembers] how many of them follow it, unrolled. */
    class Header(val folder: AlarmGroup, val members: List<OverviewRow>, val open: Boolean, val shownMembers: Int) : FolderEntry {
        val key = folderKey(folder.id)
    }

    /** [slice] null outside any alarm group. */
    class Member(val row: OverviewRow, val slice: FolderSlice?) : FolderEntry
}

/** A join made in this edit mode (PLAN §22): the group, and the joiner's time before it. */
internal class Draft(val group: String, val former: Pair<Int, Int>?)

/** This row in [folder] instead, as a drag or a drop not yet in the registry has it. */
internal fun OverviewRow.inFolder(folder: String?) =
    if (folder == this.folder) this else OverviewRow(id, icon, name, colour, time, on, swapped, folder, visiting = folder != null)

/** The folder's own key, apart from every timer's: it is no timer. */
internal fun folderKey(folder: String) = TimerId("folder:$folder")

/**
 * A group's rows, each alarm group gathered at its first member as its folder, its members after it
 * only while [isOpen]: folded, they are left out as rows switched off are outside edit mode.
 */
internal fun folderEntries(group: OverviewGroup, isOpen: (String) -> Boolean): List<FolderEntry> {
    val done = mutableSetOf<String>()
    return buildList {
        for (row in group.rows) {
            val id = row.folder?.takeIf { it in group.folders }
            if (id == null) {
                add(FolderEntry.Member(row, null))
                continue
            }
            if (!done.add(id)) continue
            val members = group.rows.filter { it.folder == id }
            val open = isOpen(id)
            add(FolderEntry.Header(group.folders.getValue(id), members, open, if (open) members.size else 0))
            if (open) {
                members.forEachIndexed { i, member ->
                    add(FolderEntry.Member(member, if (i == members.lastIndex) FolderSlice.Bottom else FolderSlice.Middle))
                }
            }
        }
    }
}

internal class FolderColours(val line: Color, val fill: Color, val doomLine: Color, val doomFill: Color)

/**
 * The dotted outline and faint fill round each unrolled alarm group (PLAN §22), drawn behind the list
 * as one shape from its folder to its last member: it grows down from the folder and fades in as the
 * group unrolls, and shrinks back up into it as it folds. Folded, there is none — the folder is the
 * whole group then. Read in the draw phase, so its growing redraws and recomposes nothing.
 */
private fun DrawScope.drawFolderOutlines(
    listState: LazyListState,
    groups: List<OverviewGroup>,
    unrolls: Map<String, State<Float>>,
    dooms: Map<String, State<Float>>,
    extents: MutableMap<String, Float>,
    isOpen: (String) -> Boolean,
    pinnedRow: TimerId?,
    pinShift: Float,
    colours: FolderColours,
) {
    val items = listState.layoutInfo.visibleItemsInfo
    val reach = FolderReach.toPx()
    val radius = (RowRadius + FolderSide).toPx()
    val side = (16.dp - FolderSide).toPx()
    val dash = 3.dp.toPx()
    val gap = RowGap.toPx()
    for (group in groups) {
        for ((id, _) in group.folders) {
            val key = folderKey(id)
            val header = items.firstOrNull { it.key == key.value }
            val memberKeys = group.rows.filter { it.folder == id }.map { it.id.value }
            // Scrolled off the top, the folder's row is gone from the list's items, and its unrolling
            // with it: the outline then runs on from above the edge while any member is in view.
            val firstMember = items.firstOrNull { it.key in memberKeys }
            val unroll = when {
                header != null -> unrolls[id]?.value ?: continue
                firstMember != null && isOpen(id) -> 1f
                else -> continue
            }
            val headerBottom = header?.let { it.offset + it.size.toFloat() } ?: (firstMember!!.offset - gap)
            val shift = if (header != null && key == pinnedRow) pinShift else 0f
            val headerTop = (header?.offset?.toFloat() ?: (headerBottom - 2f * radius)) + shift
            // How far below the folder its last member ends, kept for folding once the members are gone.
            // With neither end in view there is nothing to measure it from: the outline runs past both.
            val last = items.firstOrNull { it.key == memberKeys.lastOrNull() }
            if (last != null) extents[id] = (last.offset + last.size) - headerBottom else if (header == null) extents.remove(id)
            // A last member below the screen: the outline runs on past the edge.
            val extent = extents[id] ?: (size.height - headerBottom).coerceAtLeast(0f)
            if (unroll <= 0f) continue
            val doom = dooms[id]?.value ?: 0f
            val top = headerTop - reach
            val bottom = headerBottom + shift + reach + extent * unroll
            val outline = Path().apply {
                addRoundRect(RoundRect(side, top, size.width - side, bottom, CornerRadius(radius)))
            }
            val alpha = unroll.coerceIn(0f, 1f)
            drawPath(outline, lerp(colours.fill, colours.doomFill, doom), alpha = alpha)
            drawPath(
                outline,
                lerp(colours.line, colours.doomLine, doom),
                alpha = alpha,
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
            )
        }
    }
}

/**
 * An alarm group's folder (PLAN §22): its name and time, its own switch, an arrow that turns as it
 * unrolls, and while folded a dot per member in its colour — grey for one switched off, and as many
 * as the row has room for, the last place an ellipsis if there are more. Neutral: it holds several colours, and wearing one would claim it. Its tap
 * unrolls it, in edit mode too, so it means one thing in either.
 */
@Composable
private fun FolderPill(
    members: List<OverviewRow>,
    group: AlarmGroup,
    open: Boolean,
    /** In an order of its own, a group is moved as one, by its folder; sorted, the time places it. */
    draggable: Boolean,
    lifted: Boolean,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    editing: Boolean,
    timeSource: TimeSource,
    pureBackground: Boolean,
    armed: Boolean,
    onToggle: () -> Unit,
    onSetOn: (Boolean) -> Unit,
    onLongPress: () -> Unit,
    onDeleteTap: (buttonBounds: Rect?) -> Unit,
    onDeletePlaced: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The group's own time, name and switch come from its stored members: a row on its way in still
    // shows its own, until the join arrives.
    val settled = members.filter { !it.visiting }.ifEmpty { members }
    val first = settled.firstOrNull() ?: return
    MaterialTheme(colorScheme = neutralColorScheme(pureBackground)) {
        val ringing = settled.map { member ->
            key(member.id) { rememberArmed((member.time as? RowTime.Alarm)?.alarm, timeSource).ringAt != null }
        }
        val anyRinging = ringing.any { it }
        val shownTime = settled.getOrNull(ringing.indexOf(true)) ?: first
        // The roles a row's card takes (OverviewPill), so the folder sits level with the rows: a row fills
        // with its container colour, and under pure black with its surface before black flattens it.
        val resting = if (pureBackground) {
            neutralColorScheme(pureBackground = false).surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        }
        val baseContent = if (pureBackground) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer
        val turn by animateFloatAsState(if (open) 180f else 0f, Motion.move(), label = "folderArrow")
        val spread by animateFloatAsState(if (armed) 1f else 0f, Motion.move(), label = "folderDelete")
        val currentOnLongPress by rememberUpdatedState(onLongPress)
        val currentOnDragStart by rememberUpdatedState(onDragStart)
        val currentOnDragEnd by rememberUpdatedState(onDragEnd)
        val deleteButton = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val name = first.name
        // Picked up off the stack, as a row is.
        val elevation by animateDpAsState(if (lifted) 8.dp else 0.dp, label = "folderLift")
        val lift by animateFloatAsState(if (lifted) 1f else 0f, label = "folderLift")
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(RowRadius),
            color = lerp(lerp(resting, baseContent, LiftedShade * lift), MaterialTheme.colorScheme.errorContainer, spread),
            contentColor = lerp(baseContent, MaterialTheme.colorScheme.onErrorContainer, spread),
            shadowElevation = elevation,
            modifier = modifier
                .fillMaxWidth()
                .longPressDrag(onStart = { currentOnLongPress() }, onEnd = { currentOnDragEnd() }),
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = RowHeight)
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // In edit mode its leading edge is the handle, as a row's is.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 56.dp, height = RowHeight)
                        .then(
                            if (!editing || !draggable) {
                                Modifier
                            } else {
                                Modifier.pointerInput(group.id) {
                                    detectDragGestures(
                                        onDragStart = { currentOnDragStart() },
                                        onDragEnd = { currentOnDragEnd() },
                                        onDragCancel = { currentOnDragEnd() },
                                        onDrag = { change, _ -> change.consume() },
                                    )
                                }
                            },
                        ),
                ) {
                    SwapIn(editing && draggable) { handle ->
                        if (handle) {
                            Icon(Icons.Filled.DragHandle, contentDescription = null, modifier = Modifier.size(24.dp))
                        } else {
                            HookedLoops(tint = LocalContentColor.current, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelLarge,
                        color = lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.onErrorContainer, spread),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Under the folder's own key: the member's time flies to the member's row, and two rows
                    // claiming one flight took the digits off both.
                    RowTimeText(shownTime.time, folderKey(group.id), timeSource)
                    // The members are what the dots stand for: once they are shown, the dots give way.
                    AnimatedVisibility(
                        visible = !open,
                        // Gone before their room is: shrinking with them, the dots were cut off half-way.
                        enter = expandVertically(Motion.move(), clip = false) + fadeIn(Motion.move()),
                        exit = fadeOut(Motion.small()) + shrinkVertically(Motion.move(), clip = false),
                    ) {
                        FolderDots(members, pureBackground, Modifier.padding(top = 6.dp))
                    }
                }
                AnimatedVisibility(
                    visible = editing,
                    enter = fadeIn(SwapFade) + scaleIn(SwapMorph, initialScale = 0.6f) + expandHorizontally(SwapSize),
                    exit = fadeOut(SwapFade) + scaleOut(SwapMorph, targetScale = 0.6f) + shrinkHorizontally(SwapSize),
                ) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        DeleteButton(
                            name = name,
                            canDelete = true,
                            armed = armed,
                            onDeleteTap = { onDeleteTap(deleteButton[0]?.takeIf { it.isAttached }?.boundsInRoot()) },
                            onDeletePlaced = { coordinates ->
                                deleteButton[0] = coordinates
                                onDeletePlaced(coordinates.boundsInRoot())
                            },
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                val switchLabel = stringResource(if (anyRinging) R.string.overview_turn_off else R.string.overview_turn_on, name)
                Switch(
                    checked = anyRinging,
                    onCheckedChange = onSetOn,
                    modifier = Modifier.semantics { contentDescription = switchLabel },
                )
                IconButton(onClick = onToggle) {
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = stringResource(if (open) R.string.overview_folder_close else R.string.overview_folder_open, name),
                        modifier = Modifier.rotate(turn),
                    )
                }
            }
        }
    }
}

/** A dot per member in its colour, grey and smaller for one switched off, as §21's set row draws them. */
@Composable
private fun FolderDots(members: List<OverviewRow>, pureBackground: Boolean, modifier: Modifier = Modifier) {
    val grey = MaterialTheme.colorScheme.outline
    Layout(
        modifier = modifier,
        content = {
            members.forEach { member ->
                val on = (member.time as? RowTime.Alarm)?.alarm?.ownOn != false
                val colour = if (on) timerColorSchemeTarget(member.colour, pureBackground).primary else grey
                Box(Modifier.size(if (on) 8.dp else 6.dp).drawBehind { drawCircle(colour) })
            }
            Text("…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val dots = placeables.dropLast(1)
        val more = placeables.last()
        val gap = DotGap.roundToPx()
        // As many as the row has room for: all of them, or as many as leave room for the ellipsis.
        fun widthOf(count: Int) = dots.take(count).sumOf { it.width } + gap * (count - 1).coerceAtLeast(0)
        val all = widthOf(dots.size) <= constraints.maxWidth
        val shown = if (all) {
            dots.size
        } else {
            (dots.size - 1 downTo 0).first { widthOf(it) + (if (it > 0) gap else 0) + more.width <= constraints.maxWidth }
        }
        val placed = dots.take(shown) + if (all) emptyList() else listOf(more)
        // The ellipsis's height whether or not it is shown, so the pill does not change height with it.
        val height = placeables.maxOf { it.height }
        val width = placed.sumOf { it.width } + gap * (placed.size - 1).coerceAtLeast(0)
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
            var x = 0
            placed.forEach {
                it.place(x, (height - it.height) / 2)
                x += it.width + gap
            }
        }
    }
}

/** How long a drop into or out of a group is shown before the registry has said so. */
private const val FolderMoveWaitMs = 3_000L

private val DotGap = 5.dp
private const val FolderFillAlpha = 0.05f
/** How far a group's outline stands out from its rows, above and below and at the sides. */
private val FolderReach = 6.dp
private val FolderSide = 8.dp

/** Delete takes two taps; armed, it turns the error colour and its glyph says the next tap is final. */
@Composable
private fun DeleteButton(
    name: String,
    canDelete: Boolean,
    armed: Boolean,
    onDeleteTap: () -> Unit,
    onDeletePlaced: (LayoutCoordinates) -> Unit,
) {
    val container by animateColorAsState(
        if (armed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
        label = "deleteFill",
    )
    val content by animateColorAsState(
        if (armed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
        label = "deleteGlyph",
    )
    FilledTonalIconButton(
        onClick = onDeleteTap,
        enabled = canDelete,
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = container, contentColor = content),
        modifier = Modifier.size(48.dp).onGloballyPositioned(onDeletePlaced),
    ) {
        SwapIn(armed) { on ->
            Icon(
                imageVector = if (on) Icons.Filled.DeleteForever else Icons.Filled.Delete,
                contentDescription = stringResource(if (on) R.string.overview_delete_confirm else R.string.overview_delete, name),
            )
        }
    }
}

/**
 * The button a kind declares: play and pause for what the user drives, a reset for a countdown that
 * has finished — as its own page's play button turns into one — the swap for a pair, its one gesture
 * (§12.1), and nothing for the tracker, which the phone drives, or the clock.
 */
@Composable
private fun quickControl(time: RowTime, timeSource: TimeSource): QuickAction? = when (time) {
    is RowTime.Count -> if (time.state.isRunning) QuickAction.PAUSE else QuickAction.START
    is RowTime.Countdown -> when {
        rememberFinished(time.state, time.plan, timeSource).value -> QuickAction.RESET
        time.state.isRunning -> QuickAction.PAUSE
        else -> QuickAction.START
    }
    is RowTime.Dual -> if (time.controlled) QuickAction.SWAP else null
    RowTime.TimeOfDay -> null
    is RowTime.Alarm -> null // its switch, drawn by AlarmRowControls
    RowTime.Face -> null
}

/** What a row's days' place shows of a draft join (PLAN §22), and where its move is. Plain fields: each
 *  change is made in the composition that shows it, and [step] starts a new move there. */
private class FormerSlot {
    var shown: Pair<Int, Int>? = null
    var built = false
    /** A join undone: the old time running back to the big place, or there and waiting to hand over. */
    var back = false
    /** A join settled: the draft fading. */
    var settling = false
    var finished = 0
    var steps = 0
    var placeFrom = 1f
    var placeTo = 1f
    var shownFrom = 1f
    var shownTo = 1f
    fun step(placeFrom: Float, placeTo: Float, shownFrom: Float, shownTo: Float) {
        this.placeFrom = placeFrom
        this.placeTo = placeTo
        this.shownFrom = shownFrom
        this.shownTo = shownTo
        steps++
    }
}

/**
 * Where a draft join's old time goes: from its own place to the big time's. Measured between the two
 * as they are drawn, not each on screen as last laid out: the row moves while it is dragged and as it
 * settles, and two screen positions taken at different moments differed by how far it had gone.
 */
private class MoveGeometry {
    var big: LayoutCoordinates? = null
    var own: LayoutCoordinates? = null
    var ready by mutableStateOf(false)

    /**
     * The way from its own start to the big time's digits, in its own untransformed space. [big] is
     * those digits' own text and the old time's stand at its start, both the same text at the same
     * size, so no baseline or box is compared: the big time's am/pm moves its box's lines.
     */
    fun away(): Offset {
        val b = big ?: return Offset.Zero
        val o = own ?: return Offset.Zero
        if (!b.isAttached || !o.isAttached) return Offset.Zero
        return o.localPositionOf(b, Offset.Zero)
    }
}

/** An alarm time's am/pm, as [FlyingDigits] draws it beside digits in this style. */
private fun TextStyle.markerOf() = copy(fontSize = fontSize * MarkerScale)

/** How far the days' line sits above the foot of an alarm's time. */
private val SmallTimeLift = 4.dp

/** Between a draft join's time and the one it had (PLAN §22). */
private const val Arrow = "← "

private val RowDigitSize @Composable get() = MaterialTheme.typography.headlineSmall.fontSize

@Composable
private fun RowTimeText(
    time: RowTime,
    timer: TimerId,
    timeSource: TimeSource,
    former: Pair<Int, Int>? = null,
    outOfGroup: Boolean = true,
) {
    // The colour the page draws its time in, not the card's: in flight only one end is drawn, and two
    // colours had the digits change at the moment the zoom began.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        RowTimeTextIn(time, timer, timeSource, former, outOfGroup)
    }
}

@Composable
private fun RowTimeTextIn(time: RowTime, timer: TimerId, timeSource: TimeSource, former: Pair<Int, Int>?, outOfGroup: Boolean) {
    when (time) {
        is RowTime.Count -> {
            val read = remember(time.state) { { now: Long -> time.state.elapsedMsAt(now) } }
            TickingTime(time.state.isRunning, countsDown = false, hidden = time.hidden, timer, timeSource, read)
        }
        is RowTime.Countdown -> {
            val read = remember(time.state, time.plan) {
                { now: Long -> time.plan.remainingMs(time.state.elapsedMsAt(now)).coerceAtLeast(0L) }
            }
            TickingTime(time.state.isRunning, countsDown = true, hidden = time.hidden, timer, timeSource, read)
        }
        is RowTime.Dual -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // The page shows the member holding the baton, or the one a swap would start: that one flies.
            val shown = time.held ?: time.first.id
            for (member in listOf(time.first, time.second)) {
                val read = remember(member, time.display) { { now: Long -> member.dualDisplayMs(time.display, now) } }
                // The member holding the baton is the one being timed; the other is only where it stopped.
                val bright = time.held == null || time.held == member.id
                Box(modifier = Modifier.graphicsLayer { alpha = if (bright) 1f else 0.5f }) {
                    TickingTime(
                        member.isRunning,
                        countsDown = false,
                        hidden = time.hidden,
                        timer = if (member.id == shown) timer else null,
                        timeSource,
                        read,
                    )
                }
            }
        }
        RowTime.TimeOfDay -> TimeOfDay(timer, timeSource)
        is RowTime.Alarm -> AlarmTime(time.alarm, timer, timeSource, former, outOfGroup)
        RowTime.Face -> {
            val end = rememberFlightEnd(timer)
            Text(
                Face,
                style = MaterialTheme.typography.headlineSmall,
                modifier = if (end != null) Modifier.flying(end) else Modifier,
            )
        }
    }
}

/**
 * An alarm's time, which flies to its page as the clock's does, with its days and how long until it
 * rings beside. Off, the time steps back as on the page. With [former], a join not settled yet (PLAN
 * §22): the time it had stands beside the group's in the days' place, `7:00 ← 6:30`.
 */
@Composable
private fun AlarmTime(
    alarm: Alarm?,
    timer: TimerId,
    timeSource: TimeSource,
    former: Pair<Int, Int>? = null,
    /** Out of any group: a [former] that goes is a join undone, which runs back; in one, it settled. */
    outOfGroup: Boolean = true,
) {
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalLocale.current.platformLocale
    val armed = rememberArmed(alarm, timeSource)
    val target = if (armed.ringAt != null) 1f else 0.45f
    val end = rememberFlightEnd(timer)
    // Changed out of sight — the list holds its rows while the pages are over it, and catches up as the
    // levels move — it arrives changed, rather than dimming on the way in from the page's dim time.
    val animate = LocalPageShown.current && end?.moving != true
    val dim = remember { Animatable(target) }
    LaunchedEffect(target) { if (animate) dim.animateTo(target) else dim.snapTo(target) }
    val alpha = { if (animate) dim.value else target }
    val (head, marker) = alarmTimeText(alarm, twentyFour, locale)
    // A join not settled (PLAN §22), as two numbers: [place] where the old time is, 0 the big place and 1
    // the small one, and [shown] how far the draft shows at all. Landing, the old time goes from the
    // big place to the small one as the group's time fades in where it was and the days fade out;
    // undone, it runs back as the days fade in; settled, it fades. Each step is decided in the frame it
    // shows in, not an effect later: a frame of the end and then a jump back to the start showed.
    val slot = remember { FormerSlot() }
    var finished by remember { mutableIntStateOf(0) }
    if (finished != slot.finished) slot.finished = finished
    when {
        former != null -> {
            if ((slot.shown == null && slot.built) || slot.back || slot.settling) slot.step(placeFrom = 0f, placeTo = 1f, shownFrom = 1f, shownTo = 1f)
            slot.back = false
            slot.settling = false
            slot.shown = former
        }
        slot.shown != null && !slot.back && !slot.settling -> if (outOfGroup) {
            slot.back = true
            slot.step(placeFrom = 1f, placeTo = 0f, shownFrom = 1f, shownTo = 1f)
        } else {
            slot.settling = true
            slot.step(placeFrom = 1f, placeTo = 1f, shownFrom = 1f, shownTo = 0f)
        }
    }
    SideEffect { slot.built = true }
    val place = remember(slot.steps) { Animatable(slot.placeFrom) }
    val shown = remember(slot.steps) { Animatable(slot.shownFrom) }
    val latestAlarm by rememberUpdatedState(alarm)
    LaunchedEffect(slot.steps) {
        coroutineScope {
            launch { place.animateTo(slot.placeTo, Motion.layout()) }
            launch { shown.animateTo(slot.shownTo, Motion.layout()) }
        }
        if (!slot.back && !slot.settling) return@LaunchedEffect
        if (slot.back) {
            // In the big place, the very picture of the big time: it hands over once that is the old one.
            val back = slot.shown
            withTimeoutOrNull(FolderMoveWaitMs) {
                snapshotFlow { latestAlarm?.let { it.hour to it.minute } }.first { it == back }
            }
        }
        slot.back = false
        slot.settling = false
        slot.shown = null
        slot.step(placeFrom = 1f, placeTo = 1f, shownFrom = 1f, shownTo = 1f)
        finished++
    }
    val was = slot.shown
    // Running back, the big place keeps the group's time fading under it, though the row's own may
    // already have come back: that is the one the old time is about to cover.
    val face = remember { arrayOfNulls<Pair<String, String?>>(1) }
    if (was != null && !slot.back) face[0] = head to marker
    val (bigHead, bigMarker) = face[0]?.takeIf { slot.back } ?: (head to marker)
    // Where the big time stands on screen, which the old time leaves from and comes back to.
    val geometry = remember { MoveGeometry() }
    // How much of the big place's own time shows, the days, and the arrow beside the old time.
    // Until the old time knows where it is, a frame, the big time stands for it: the same picture.
    val bigShown = { if (was == null || !geometry.ready) 1f else 1f - shown.value * (1f - place.value) }
    val daysShown = { if (was == null) 1f else 1f - shown.value * place.value }
    val captionStyle = MaterialTheme.typography.bodySmall
    // How wide the old time is in the big place, measured as the big place draws it.
    val measurer = rememberTextMeasurer()
    val bigStyle = flyingStyle(RowDigitSize)
    val formerWidth = was?.let {
        val (wasHead, wasMarker) = alarmTimeText(Alarm(TimerId("former"), it.first, it.second, setAtWallMs = 0L), twentyFour, locale)
        measurer.measure(wasHead, bigStyle, maxLines = 1, softWrap = false).size.width +
            (wasMarker?.let { m -> measurer.measure(" $m", bigStyle.markerOf(), maxLines = 1, softWrap = false).size.width } ?: 0)
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Box(
            Modifier
                // As wide as the old time where it is, so what is beside it moves with it: the days
                // fade where they are rather than jumping a digit's width as the time is changed.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val width = if (formerWidth == null) {
                        placeable.width
                    } else {
                        (formerWidth + (placeable.width - formerWidth) * place.value).roundToInt()
                    }
                    layout(width, placeable.height) { placeable.place(0, 0) }
                }
                .graphicsLayer { this.alpha = bigShown() },
        ) {
            FlyingDigits(
                head = bigHead,
                tail = "",
                fontSize = RowDigitSize,
                tailShown = false,
                marker = bigMarker,
                markerScale = MarkerScale,
                alpha = alpha,
                end = end,
                onHeadPlaced = { geometry.big = it },
            )
        }
        Box(modifier = Modifier.padding(start = 12.dp, bottom = SmallTimeLift)) {
            Text(
                text = listOfNotNull(
                    alarm?.let { daysLabel(it.days, locale) },
                    armed.ringAt?.let { formatUntil(it - armed.now) },
                ).joinToString(" · "),
                style = captionStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { this.alpha = daysShown() },
            )
            if (was != null) {
                val formerAlarm = Alarm(TimerId("former"), was.first, was.second, setAtWallMs = 0L)
                val (wasHead, wasMarker) = alarmTimeText(formerAlarm, twentyFour, locale)
                Row {
                    Text(
                        text = Arrow,
                        style = captionStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { this.alpha = shown.value * place.value },
                    )
                    MovingTime(
                        head = wasHead,
                        marker = wasMarker,
                        smallSize = captionStyle.fontSize,
                        place = { place.value },
                        geometry = geometry,
                        alpha = { alpha() * shown.value },
                    )
                }
            }
        }
    }
}

/**
 * A time as the big place draws it, one picture all the way between it and the days' place: its
 * digits shrink to [smallSize], and its am/pm, a smaller part of the big time, grows to the same size.
 * [place] 0 is the big place, whose foot's start on screen is [bigAt]; 1 is here. Takes the room it
 * has here. Measured on screen at both ends, so at 0 it stands exactly on the big time.
 */
@Composable
private fun MovingTime(
    head: String,
    marker: String?,
    smallSize: TextUnit,
    place: () -> Float,
    geometry: MoveGeometry,
    alpha: () -> Float,
) {
    DisposableEffect(geometry) {
        onDispose {
            geometry.ready = false
            geometry.own = null
        }
    }
    val shownAlpha = { if (geometry.ready) alpha() else 0f }
    val bigSize = RowDigitSize
    val markerStyle = flyingStyle(bigSize).markerOf().let { it.copy(lineHeight = it.lineHeight * MarkerScale) }
    val markerSize = markerStyle.fontSize
    // How much smaller each part ends than it starts.
    val digitsEnd = smallSize.value / bigSize.value
    val markerEnd = smallSize.value / markerSize.value
    // Measured by the layout, read by the drawing: the digits' width, and each part's depth below its
    // baseline, which the am/pm is lifted by so the two stand on one baseline as the big time's do.
    val digitsWidth = remember { floatArrayOf(0f) }
    val depths = remember { floatArrayOf(0f, 0f) }
    Layout(
        content = {
            Box(
                Modifier
                    .onPlaced {
                        geometry.own = it
                        geometry.ready = true
                    }
                    .graphicsLayer {
                        val t = place()
                        val scale = 1f + (digitsEnd - 1f) * t
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 1f)
                        val away = geometry.away()
                        translationX = away.x * (1f - t)
                        translationY = away.y * (1f - t)
                    },
            ) {
                FlyingDigits(head = head, tail = "", fontSize = bigSize, tailShown = false, end = null, alpha = shownAlpha)
            }
            if (marker != null) {
                Box(
                    Modifier.graphicsLayer {
                        this.alpha = shownAlpha()
                        val t = place()
                        val scale = 1f + (markerEnd - 1f) * t
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 1f)
                        // Beside the digits as they are drawn, whatever size they have come to.
                        val digitsScale = 1f + (digitsEnd - 1f) * t
                        val away = geometry.away()
                        translationX = away.x * (1f - t) + digitsWidth[0] * digitsScale
                        translationY = away.y * (1f - t) - (depths[0] * digitsScale - depths[1] * scale)
                    },
                ) {
                    // The big time's own am/pm, at its very size: drawn at a size of its own it was a
                    // little wider, and what stood beside it was off by that.
                    Text(" $marker", style = markerStyle, maxLines = 1, softWrap = false)
                }
            }
        },
    ) { measurables, _ ->
        val digits = measurables[0].measure(Constraints())
        val am = measurables.getOrNull(1)?.measure(Constraints())
        digitsWidth[0] = digits.width.toFloat()
        fun depth(p: androidx.compose.ui.layout.Placeable): Float {
            val baseline = p[FirstBaseline]
            return if (baseline == AlignmentLine.Unspecified) 0f else (p.height - baseline).toFloat()
        }
        depths[0] = depth(digits)
        depths[1] = am?.let(::depth) ?: 0f
        // The room it ends in, at its small size.
        val width = (digits.width * digitsEnd + (am?.width ?: 0) * markerEnd).roundToInt()
        val height = maxOf(digits.height * digitsEnd, (am?.height ?: 0) * markerEnd).roundToInt()
        layout(width, height) {
            // Each foot on the line's: their own bottoms, the line's bottom, at every size.
            digits.place(0, height - digits.height)
            am?.place(0, height - am.height)
        }
    }
}

/**
 * The time without hundredths, recomposing only when its second turns over. [read] is in ms; a
 * countdown's is what is left, cut to the second as its page cuts it, so the two agree in flight.
 */
@Composable
private fun TickingTime(
    running: Boolean,
    countsDown: Boolean,
    hidden: Boolean,
    timer: TimerId?,
    timeSource: TimeSource,
    read: (now: Long) -> Long,
) {
    // The static form the tile and the shade use: the moving glyphs are the page's, and a list of them
    // would be a list of per-frame leaves. It does not fly: the page's symbols are another picture.
    if (hidden && running) {
        Text(
            text = "??:??",
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
        )
        return
    }
    // The reading itself rather than whole seconds, and **every frame while this time is in flight**:
    // then its hundredths are on show, and a pinch can hold them there indefinitely. Otherwise, the
    // second — every other row stays as it is while the levels move.
    val end = rememberFlightEnd(timer)
    val moving = end != null && end.moving && end.matched
    val ms by rememberReading(read, running, moving, take = { read(timeSource.elapsedRealtimeMs()) }) {
        while (true) {
            val now = update()
            if (!running || (countsDown && now == 0L)) break
            if (moving) {
                withFrameMillis { }
            } else {
                val rem = now % 1_000L
                delay(if (countsDown) rem + 1L else 1_000L - rem)
            }
        }
    }
    val head = formatElapsedCoarse(ms)
    FlyingDigits(
        head = head,
        tail = formatElapsed(ms).removePrefix(head),
        fontSize = RowDigitSize,
        tailShown = false,
        end = end,
    )
}

/** Whether a countdown has reached zero, which passes without any state change to say so. */
@Composable
private fun rememberFinished(state: StopwatchState, plan: CountdownPlan, timeSource: TimeSource): State<Boolean> =
    produceState(initialValue = plan.isFinished(state.elapsedMsAt(timeSource.elapsedRealtimeMs())), state, plan) {
        val left = plan.remainingMs(state.elapsedMsAt(timeSource.elapsedRealtimeMs()))
        value = left <= 0L
        if (left > 0L && state.isRunning) {
            delay(left)
            value = true
        }
    }

/**
 * The clock's row: hours and minutes, turning over on the minute, with the page's seconds kept out of
 * sight as a timer's hundredths are.
 */
@Composable
private fun TimeOfDay(timer: TimerId, timeSource: TimeSource) {
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalLocale.current.platformLocale
    val head = remember(twentyFour, locale) { DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm", locale) }
    val seconds = remember(locale) { DateTimeFormatter.ofPattern(":ss", locale) }
    val marker = remember(locale) { DateTimeFormatter.ofPattern("a", locale) }
    // Every second while in flight, when its seconds are on show; otherwise, the minute.
    val end = rememberFlightEnd(timer)
    val moving = end != null && end.moving && end.matched
    val ms by rememberReading(moving, take = { timeSource.wallClockMs() }) {
        while (true) {
            val unit = if (moving) 1_000L else 60_000L
            delay(unit - timeSource.wallClockMs() % unit)
            update()
        }
    }
    val time = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    FlyingDigits(
        head = time.format(head),
        tail = time.format(seconds),
        fontSize = RowDigitSize,
        tailShown = false,
        end = end,
        marker = if (twentyFour) null else time.format(marker),
        markerScale = MarkerScale,
    )
}

/**
 * What a row's button outline shows: how far [state] is, as [fraction] of its elapsed time reads it,
 * and how many of its [total] targets [reached] counts as met — each one a celebration.
 */
private class RowProgress(
    val state: StopwatchState,
    val hidden: Boolean,
    val total: Int,
    val reached: (elapsedMs: Long) -> Int,
    val fraction: (elapsedMs: Long) -> Float,
    /** A countdown's ringing at zero, which its page's ring breathes through: whether it is at [elapsedMs]. */
    val ringing: (elapsedMs: Long) -> Boolean = { false },
) {
    val started: Boolean get() = state.isRunning || state.accumulatedMs > 0L
}

/**
 * A stopwatch's way to its next goal, as the page's ring fills it, or a countdown's run, filling as
 * time runs out as its page's does, with zero its one target. Null for a row with neither.
 */
private fun rowProgress(time: RowTime): RowProgress? = when (time) {
    is RowTime.Count -> if (time.goals.isEmpty) null else RowProgress(
        time.state,
        time.hidden,
        total = time.goals.targetsMs.size,
        reached = time.goals::reachedCountAt,
        fraction = { time.goals.progressAt(it)?.filled ?: 0f },
    )
    is RowTime.Countdown -> if (time.plan.targetMs <= 0L) null else RowProgress(
        time.state,
        time.hidden,
        total = 1,
        reached = { if (time.plan.isFinished(it)) 1 else 0 },
        fraction = { (it.toFloat() / time.plan.targetMs).coerceIn(0f, 1f) },
        ringing = time.plan::isRinging,
    )
    else -> null
}

/**
 * The hollow button's outline. It waves while the timer runs and lies smooth while it is paused.
 *
 * A reach goes as the page's ring's does: the outline completes in the celebration colour and holds,
 * and only then is pulled back to the way to the next goal — sweeping down rather than jumping, the
 * live fill carrying on under it. Past the last goal it stays full, in the celebration colour. Under a hidden clock only the
 * track, as the ring keeps only its track: the fill would say the number. A reach still flashes it
 * full, which says nothing a number could.
 */
@Composable
private fun ProgressOutline(
    progress: RowProgress,
    timeSource: TimeSource,
    modifier: Modifier,
    /** How far the button is into turning into its switch (drawSwitchMorph): its track takes its colour. */
    morph: () -> Float = { 0f },
    /** Whether its wave should be calm now ([SwapMotion.calming]). */
    calm: () -> Boolean = { false },
) {
    val state = progress.state
    val running = state.isRunning
    // Read here, so the ring recomposes each frame of the morph only: the track's colour is a parameter.
    val morphed = FastOutSlowInEasing.transform(morph())
    val morphing = calm()
    // Read in the draw, so a running row redraws its outline each frame without recomposing. [fresh]
    // is the reading at the last state change, for a paused row whose frames have stopped.
    val fresh = remember(state) { timeSource.elapsedRealtimeMs() }
    var now by remember { mutableLongStateOf(fresh) }
    fun elapsed() = state.elapsedMsAt(maxOf(now, fresh))

    // Changes only at a reach or a reset, so the row recomposes once per goal rather than per frame.
    var reached by remember { mutableIntStateOf(progress.reached(elapsed())) }
    var ringing by remember { mutableStateOf(progress.ringing(elapsed())) }
    FrameLoop(active = running) {
        now = timeSource.elapsedRealtimeMs()
        val count = progress.reached(elapsed())
        if (count != reached) reached = count
        val rings = progress.ringing(elapsed())
        if (rings != ringing) ringing = rings
    }
    LaunchedEffect(state) {
        reached = progress.reached(elapsed())
        ringing = progress.ringing(elapsed())
    }

    // Decided in composition, as the page's ring decides it, so the reach and its celebration are the
    // same frame and the outline never twitches back first.
    var seen by remember { mutableIntStateOf(reached) }
    var celebrating by remember { mutableStateOf(false) }
    if (reached > seen) {
        seen = reached
        celebrating = true
    } else if (reached < seen) {
        seen = reached
        celebrating = false
    }
    // How far the outline stands above the live fill while it is pulled back.
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(celebrating) {
        if (!celebrating) return@LaunchedEffect
        delay(OutlineCelebrationMs)
        val after = if (progress.hidden && running) 0f else progress.fraction(elapsed())
        pull.snapTo(1f - after)
        // Outside this effect: ending the celebration restarts it, which would cancel the sweep on
        // its first frame and leave the outline standing full.
        scope.launch { pull.animateTo(0f, Motion.layout()) }
        celebrating = false
    }

    val allReached = reached >= progress.total
    // As the page's ring: after the reach's hold, a ringing countdown breathes until it is reset or
    // gives up.
    val breathing = ringing && !celebrating && !morphing
    val breathFrom = remember(breathing) { timeSource.elapsedRealtimeMs() }
    var breathNow by remember { mutableLongStateOf(breathFrom) }
    FrameLoop(active = breathing) { breathNow = timeSource.elapsedRealtimeMs() }
    val colour by animateColorAsState(
        if (celebrating || allReached) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        Motion.move(),
        label = "outlineColour",
    )
    val wave = WavyProgressIndicatorDefaults.indicatorAmplitude
    // Material ignores an amplitude change that arrives while its own amplitude animation runs, and
    // reads it again only when something redraws. Running, every frame does; paused, nothing does, so
    // a quick resume and pause left it waving. Read by the amplitude, this makes it look again once
    // its animation has had time to end.
    var settled by remember { mutableIntStateOf(0) }
    LaunchedEffect(running, morphing) {
        delay(AmplitudeAnimationMs)
        settled++
    }
    val fill = {
        val live = when {
            progress.hidden && running -> if (allReached) 1f else 0f
            else -> progress.fraction(elapsed())
        }
        if (celebrating) 1f else (live + pull.value).coerceIn(0f, 1f)
    }
    val ring = rememberRingFill()
    val drawn = { ring.material(fill()) }
    CircularWavyProgressIndicator(
        progress = drawn,
        color = colour,
        trackColor = Color.Transparent,
        // Material flattens the wave near full, which made a finished run read as stopped. Past the
        // last goal, and while a reach is held, the whole ring waves instead.
        // Through the pull-back too: the default flattens it at the top of the sweep and waves it again
        // below, a pause with no meaning. It flattens on landing, as a run's start is flat.
        amplitude = {
            settled
            when {
                // Settling as it morphs, so the fill can cover it (Material takes its own half second).
                morphing || !running -> 0f
                celebrating || allReached || pull.isRunning -> 1f
                else -> wave(it)
            }
        },
        // Never 0, even paused: Material snaps the wave's phase home when the speed drops to 0. It stops
        // the motion itself once the amplitude has flattened, leaving the phase where it was.
        waveSpeed = WavyProgressIndicatorDefaults.CircularWavelength,
        // Morphing, the grey part takes the wave's colour: one ring turning into the thumb.
        modifier = modifier
            .graphicsLayer { alpha = if (breathing) ringingBreathAlpha(breathNow - breathFrom) else 1f }
            .ringTrack(drawn, lerp(LocalContentColor.current.copy(alpha = 0.16f), colour, morphed))
            .ringFillStart(ring, fill) { colour },
    )
}

/** As long as the page's ring holds a reach. */
private const val OutlineCelebrationMs = 1_400L

private val RowTime.Dual.started: Boolean
    get() = first.isRunning || second.isRunning || first.accumulatedMs > 0L || second.accumulatedMs > 0L

/**
 * A pair's hollow button: its page's ring, the first's share clockwise from the top and the second's
 * the rest. The holder's share is the live one, in its colour and waving while it runs; the other's is
 * the grey track. Drawn twice, once each way round — the second's copy mirrored, so its share also
 * starts at the top and meets the first's at the same split — and a swap fades one into the other:
 * the grey takes the colour and starts to wave, the waving one greys.
 *
 * Each member keeps its own colour, as on the page: the timer's own scheme, not the row's, which
 * trades them while the second holds. Under a hidden clock, only the track: the split says the ratio.
 */
@Composable
private fun PairOutline(
    pair: RowTime.Dual,
    seed: Int?,
    timeSource: TimeSource,
    modifier: Modifier,
    /** As [ProgressOutline]'s: each track taking its ring's colour, and calming on the way in. */
    morph: () -> Float = { 0f },
    calm: () -> Boolean = { false },
) {
    val morphed = FastOutSlowInEasing.transform(morph())
    val morphing = calm()
    val firstHolds = pair.held != pair.second.id
    val running = pair.first.isRunning || pair.second.isRunning
    val own = timerColorSchemeTarget(seed, pureBackground = false)
    val fresh = remember(pair) { timeSource.elapsedRealtimeMs() }
    var now by remember { mutableLongStateOf(fresh) }
    FrameLoop(active = running) { now = timeSource.elapsedRealtimeMs() }
    fun firstShare(): Float {
        val at = maxOf(now, fresh)
        val first = pair.first.elapsedMsAt(at)
        val total = first + pair.second.elapsedMsAt(at)
        return if (total > 0L) first.toFloat() / total else 1f
    }
    // 1 with the first's copy showing, 0 with the second's.
    val swap = animateFloatAsState(if (firstHolds) 1f else 0f, Motion.move(), label = "pairOutlineSwap")
    val firstShown by swap
    // Changing only as a copy starts or stops showing, not every frame of the fade.
    val firstVisible by remember { derivedStateOf { swap.value > 0f } }
    val secondVisible by remember { derivedStateOf { swap.value < 1f } }
    // As ProgressOutline: Material drops an amplitude change that lands mid-animation until it redraws.
    var settled by remember { mutableIntStateOf(0) }
    LaunchedEffect(running, morphing) {
        delay(AmplitudeAnimationMs)
        settled++
    }
    val wave = WavyProgressIndicatorDefaults.indicatorAmplitude
    val track = LocalContentColor.current.copy(alpha = 0.16f)
    val hideFill = pair.hidden && running
    // The copy faded out stays composed, since Material keeps the wave's phase in it and a copy made
    // afresh at the next swap would start from the default; but it stops following the clock, so its
    // shape is not rebuilt every frame. It keeps waving: flattened, Material took half a second to
    // grow the wave back, and a quick swap showed it flat. Its last share is kept for the frame it
    // starts to come back on.
    val lastShare = remember { floatArrayOf(1f) }
    Box(modifier) {
        for (firstCopy in listOf(true, false)) {
            val shown = if (firstCopy) firstHolds || firstVisible else !firstHolds || secondVisible
            val share = {
                if (shown) lastShare[0] = firstShare()
                when {
                    hideFill -> 0f
                    firstCopy -> lastShare[0]
                    else -> 1f - lastShare[0]
                }
            }
            val ring = rememberRingFill()
            val drawn = { ring.material(share()) }
            val colour = if (firstCopy) own.primary else own.tertiary
            CircularWavyProgressIndicator(
                progress = drawn,
                color = colour,
                trackColor = Color.Transparent,
                amplitude = {
                    settled
                    if (running && !morphing) wave(it) else 0f
                },
                // Never 0: Material snaps the wave's phase home when the speed drops to 0.
                waveSpeed = WavyProgressIndicatorDefaults.CircularWavelength,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    alpha = if (firstCopy) firstShown else 1f - firstShown
                    if (!firstCopy) scaleX = -1f
                }.ringTrack(drawn, lerp(track, colour, morphed)).ringFillStart(ring, share) { colour },
            )
        }
    }
}

/** Material's amplitude animation (MotionTokens.DurationLong2), and a frame to be sure. */
private const val AmplitudeAnimationMs = 520L

/** The faint wave after a group's title: a seam rather than a rule, so the list still reads as one. */
@Composable
private fun Squiggle(modifier: Modifier = Modifier) {
    val colour = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier.height(16.dp)) {
        // Stretched to a whole number of waves, so it ends level at the button rather than mid-swing.
        val waves = (size.width / 24.dp.toPx()).roundToInt().coerceAtLeast(1)
        val wave = size.width / waves
        val swing = 4.dp.toPx()
        val mid = size.height / 2
        val path = Path().apply {
            moveTo(0f, mid)
            repeat(waves) { i ->
                val x = i * wave
                quadraticTo(x + wave / 4, mid - swing, x + wave / 2, mid)
                quadraticTo(x + wave * 3 / 4, mid + swing, x + wave, mid)
            }
        }
        drawPath(path, colour, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Whether the item with [key] was wholly inside the viewport at the last layout. */
private fun LazyListState.wholly(key: Any): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
    return item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
}

/**
 * Where to scroll to bring [timer]'s row into view: its group's title, so the row is seen among its
 * own — or, deep in a long group, the row just above it. In the list's own item order: a spacer, then
 * each group's title and rows.
 */
private fun focusIndex(groups: List<OverviewGroup>, timer: TimerId, isOpen: (String) -> Boolean): Int? {
    var index = 1
    groups.forEachIndexed { g, group ->
        val entries = folderEntries(group, isOpen)
        // A member is found at its group's own row, unrolled or not.
        val at = entries.indexOfFirst { entry ->
            when (entry) {
                is FolderEntry.Member -> entry.row.id == timer
                is FolderEntry.Header -> entry.members.any { it.id == timer }
            }
        }
        if (at >= 0) {
            return when {
                at >= FocusDepth -> index + at // the title's index + 1 + at, less one
                g == 0 -> 0
                else -> index
            }
        }
        index += 1 + entries.size
    }
    return null
}

/** How far into a group its title can stay on screen above the row being brought into view. */
private const val FocusDepth = 4

/**
 * A hold that turns into a drag: still for the long-press time, it calls [onStart] and then keeps the
 * finger until it lifts. Before that it takes nothing, so a tap still opens the card and a swipe still
 * scrolls the list. After, it takes every event in the initial pass, ahead of the card's click and the
 * list's scroll, so letting go is not also a tap and moving is not also a scroll. How far the finger
 * moves is measured by the screen, where the row's own movement is not mistaken for it.
 */
private fun Modifier.longPressDrag(onStart: () -> Unit, onEnd: () -> Unit) =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Null only if the time ran out with the finger still down and still: a hold.
            val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var still = true
                while (still) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    val strayed = change != null &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    still = change != null && change.pressed && !change.isConsumed && !strayed
                }
                false
            } == null
            if (!held) return@awaitEachGesture
            onStart()
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                    .firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) break
            }
            onEnd()
        }
    }

/** How near the list's edge a held row starts it scrolling, and how fast at the very edge. */
private val ScrollEdge = 64.dp
private val ScrollSpeed = 600.dp // per second

/** How long an armed delete waits for its second tap. */
private const val DisarmMs = 3_000L

/** How long a pin waits for edit mode's rows to push the held one: a layout or two, and a margin. */
private const val PinWaitMs = 150L
private const val EndKey = "end"
/** The gap above every group's title but the first. */
private val TitleLead = 16.dp

/**
 * A pin's scroll, which a touch does not stop: the touch is usually the next hold or tap, and a list
 * already moving takes it as a scroll at once — stopping the scroll, then refusing the next pin's while
 * the finger stays down.
 */
private suspend fun LazyListState.pinScroll(by: Float, scrolled: MutableFloatState, onProgress: (Float) -> Unit) {
    scrolled.floatValue = 0f
    scroll(MutatePriority.PreventUserInput) {
        animate(0f, by, animationSpec = Motion.layout()) { value, _ ->
            scrolled.floatValue += scrollBy(value - scrolled.floatValue)
            onProgress(value / by)
        }
    }
}
