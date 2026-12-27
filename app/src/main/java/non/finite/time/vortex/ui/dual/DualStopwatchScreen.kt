package non.finite.time.vortex.ui.dual

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.foundation.layout.Spacer
import non.finite.time.vortex.ui.stopwatch.ControlGap
import non.finite.time.vortex.ui.stopwatch.SecondaryControlSize
import non.finite.time.vortex.ui.stopwatch.PanelButton
import non.finite.time.vortex.ui.layout.rememberStoredSwitch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.PieChart
import non.finite.time.vortex.ui.stopwatch.PercentPicker
import androidx.compose.material.icons.filled.LightMode // [flip]
import androidx.compose.material.icons.filled.NotificationsActive // [flip]
import androidx.compose.material.icons.filled.NotificationsNone // [flip]
import androidx.compose.material.icons.outlined.LightMode as OutlinedLightMode // [flip]
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.engine.ScreenUsage
import non.finite.time.vortex.core.engine.UsageDays
import non.finite.time.vortex.core.engine.UsageRange
import non.finite.time.vortex.core.engine.flippedWeekStart
import non.finite.time.vortex.core.engine.goalOf
import non.finite.time.vortex.core.engine.movedBack
import non.finite.time.vortex.ui.stopwatch.GoalPicker
import non.finite.time.vortex.ui.stopwatch.rememberPickerSheetState
import non.finite.time.vortex.core.engine.UsageSpan
import non.finite.time.vortex.core.engine.UsageStretch
import non.finite.time.vortex.core.engine.dualDisplayMs
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.stopwatch.ElapsedDisplay
import non.finite.time.vortex.ui.stopwatch.KeepAwakeButton
import non.finite.time.vortex.ui.stopwatch.KeepScreenOn
import non.finite.time.vortex.ui.stopwatch.SymbolsButton
import non.finite.time.vortex.ui.stopwatch.NotificationButton // [flip2]
import non.finite.time.vortex.ui.back.rememberBackStrips // [strip] [name]
import androidx.compose.ui.graphics.Color // [colour]
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse
import non.finite.time.vortex.ui.layout.LocalPageShown
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerCorner
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.StopwatchTheme
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun DualStopwatchScreen(
    viewModel: DualStopwatchViewModel,
    modifier: Modifier = Modifier,
    /** Hold the screen on while the pair runs. Per pair, like [resetMode]. [awake] */
    keepAwake: Boolean = false,
    onSetKeepAwake: (Boolean) -> Unit = {},
    /** [s8] Which dual this is. A pair gets the full controls; the screen tracker gets §16's. */
    kind: TimerKind = TimerKind.PAIR,
    /** [s8] The screen tracker's one control. Off is a reset (§16); unused by a pair. */
    onSetTracking: (Boolean) -> Unit = {},
    /**
     * PLAN §12.2. A per-pair property, so it surfaces on the timer rather than in settings (§11.3).
     * [s8c] Unused by the tracker, which is always in reset mode (§16b.1).
     */
    resetMode: Boolean = false,
    onSetResetMode: (Boolean) -> Unit = {},
    /** The least share of a run, in percent, a pair's first should hold, and setting it. Unused by the tracker. */
    targetPercent: Int? = null,
    onSetTarget: (Int?) -> Unit = {},
    /**
     * [s8d] Stage 7, the tracker only for now (PLAN §16b.2): the running side is hidden, the resting
     * side is not. Whether the manual pair gets it too is open, so a pair ignores this.
     */
    symbols: Boolean = false,
    onSetSymbols: (Boolean) -> Unit = {},
    /**
     * [flip] The tracker's back side (PLAN §18.1): pop up on unlock (§16b.4) and count a lit screen,
     * moved here out of Settings. App-wide settings in storage — there is one tracker — but they are
     * about how *this* timer behaves, so they live on it. Unused by a pair.
     */
    popUp: Boolean = false,
    onSetPopUp: (Boolean) -> Unit = {},
    litCounts: Boolean = false,
    onSetLitCounts: (Boolean) -> Unit = {},
    /** [flip2] The pair's own notification toggle (PLAN §18.1). Unused by the tracker. */
    notification: Boolean = true,
    onSetNotification: (Boolean) -> Unit = {},
    /** [flip2] The app-wide switch; off, the pair's back has no notification toggle. */
    notificationsAllowed: Boolean = true,
    /** What the tracker's totals and ring are read with (PLAN §20). Null for a pair, which has neither. */
    trackerUsage: TrackerUsage? = null,
) {
    val first by viewModel.first.collectAsStateWithLifecycle()
    val second by viewModel.second.collectAsStateWithLifecycle()
    val controls = dualControlsOf(kind) // [s8]

    DualStopwatchContent(
        first = first,
        second = second,
        timeSource = viewModel.timeSource,
        firstStates = viewModel.first,
        secondStates = viewModel.second,
        display = when (controls) {
            DualControls.PAIR -> if (resetMode) DualDisplay.CURRENT_SEGMENT else DualDisplay.ACCUMULATED
            // [s8c] Fixed, not a default (PLAN §16b.1). The other reading is the tracker's total
            // since tracking began, which answers nothing anyone asks a screen tracker; today's total
            // comes from the log (§16 step 4). Its notification makes the same choice, by kind.
            DualControls.TRACKER -> DualDisplay.CURRENT_SEGMENT
        },
        resetMode = resetMode,
        onSetResetMode = onSetResetMode,
        targetPercent = targetPercent,
        onSetTarget = onSetTarget,
        keepAwake = keepAwake, // [awake]
        onSetKeepAwake = onSetKeepAwake, // [awake]
        onSwap = viewModel::onSwap,
        onPauseResume = viewModel::onPauseResume,
        // Read here rather than collected: it only ever moves alongside a state change, and the two
        // states above are already recomposing this on those.
        heldBy = viewModel.heldBy,
        onReset = viewModel::onReset,
        modifier = modifier,
        controls = controls, // [s8]
        onSetTracking = onSetTracking, // [s8]
        symbols = symbols, // [s8d]
        onSetSymbols = onSetSymbols, // [s8d]
        popUp = popUp, // [flip]
        onSetPopUp = onSetPopUp, // [flip]
        litCounts = litCounts, // [flip]
        onSetLitCounts = onSetLitCounts, // [flip]
        notification = notification, // [flip2]
        onSetNotification = onSetNotification, // [flip2]
        notificationsAllowed = notificationsAllowed, // [flip2]
        trackerUsage = trackerUsage,
    )
}

/**
 * The tracker's usage as its page is handed it: the log's measured stretches over a range, and the
 * choices about reading them with the way each is changed. All app-wide settings, there being one
 * tracker.
 */
class TrackerUsage(
    val stretches: (UsageRange) -> Flow<List<UsageStretch>>,
    /** The range read, or null for neither the totals nor the ring. */
    val span: UsageSpan?,
    val onSetSpan: (UsageSpan?) -> Unit,
    /** The days last picked on the calendar, and picking them, which also makes them the range. */
    val customDays: UsageDays?,
    val onSetCustomDays: (UsageDays) -> Unit,
    /** The week begins on the other of Sunday and Monday than the locale's. */
    val weekFlipped: Boolean,
    /** The screen-off goal for a day, or null for none. */
    val offGoalMs: Long?,
    val onSetOffGoal: (Long?) -> Unit,
    /** The ranges whose reach the ring has celebrated, with the highest goal each did, and marking one. */
    val celebrated: Map<UsageRange, Long> = emptyMap(),
    val onCelebrated: (UsageRange, goalMs: Long) -> Unit = { _, _ -> },
    /** The totals folded away by the user; the ring stays, as the range is still read. */
    val panelCollapsed: Boolean = false,
    val onSetPanelCollapsed: (Boolean) -> Unit = {},
)

/** [s8] What a dual page offers. Decided per kind in exactly one place, [dualControlsOf]. */
private enum class DualControls { PAIR, TRACKER }

/**
 * [s8] **The one place the page asks which dual it is**, and exhaustive on purpose: a new kind is a
 * compile error here until someone decides what its page offers.
 */
private fun dualControlsOf(kind: TimerKind): DualControls = when (kind) {
    TimerKind.PAIR -> DualControls.PAIR
    TimerKind.SCREEN -> DualControls.TRACKER
    TimerKind.STOPWATCH, TimerKind.CLOCK, TimerKind.COUNTDOWN, TimerKind.ALARM -> error("only a dual is drawn by the dual page") // [clock]
}

/**
 * One clock, not two (PLAN §12.11).
 *
 * The first cut drew both members as full tappable clocks, which was wrong: they were two identical
 * buttons doing the same job as each other and as the swap button. A pair has *one* thing running at
 * a time (§12.1), so the screen shows that one — and the resting member appears as a label rather
 * than as a second control, because nothing about it is actionable while it rests.
 *
 * Provisional. §9b's zoomed-out view is where both members are properly visible at once; graying the
 * resting one, or overlapping the two, are the other candidates and none of them has been tried yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DualStopwatchContent(
    first: StopwatchState,
    second: StopwatchState,
    timeSource: TimeSource,
    /** The engine's own flows of [first] and [second], for the tracker's totals; see [rememberUsage]. */
    firstStates: StateFlow<StopwatchState>? = null,
    secondStates: StateFlow<StopwatchState>? = null,
    display: DualDisplay,
    resetMode: Boolean,
    onSetResetMode: (Boolean) -> Unit,
    onSwap: () -> Unit,
    onPauseResume: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    /** Which member holds the baton, including across a pause. See [DualStopwatch.heldBy]. */
    heldBy: StopwatchId? = null,
    targetPercent: Int? = null,
    onSetTarget: (Int?) -> Unit = {},
    keepAwake: Boolean = false, // [awake]
    onSetKeepAwake: (Boolean) -> Unit = {}, // [awake]
    controls: DualControls = DualControls.PAIR, // [s8]
    onSetTracking: (Boolean) -> Unit = {}, // [s8]
    symbols: Boolean = false, // [s8d]
    onSetSymbols: (Boolean) -> Unit = {}, // [s8d]
    popUp: Boolean = false, // [flip]
    onSetPopUp: (Boolean) -> Unit = {}, // [flip]
    litCounts: Boolean = false, // [flip]
    onSetLitCounts: (Boolean) -> Unit = {}, // [flip]
    notification: Boolean = true, // [flip2]
    onSetNotification: (Boolean) -> Unit = {}, // [flip2]
    notificationsAllowed: Boolean = true, // [flip2]
    trackerUsage: TrackerUsage? = null,
) {
    val tracker = controls == DualControls.TRACKER // [s8]

    // The tracker's panel: the totals over a range (PLAN §16 step 4, §20). Its first member is the
    // side in use. Open while the range holds anything to total.
    // With none chosen the last range is kept, which the panel and the ring still draw on their way out.
    val usageSpan = trackerUsage?.span
    val usageShown = usageSpan != null
    var lastSpan by remember { mutableStateOf(usageSpan ?: UsageSpan.TODAY) }
    if (usageSpan != null) lastSpan = usageSpan
    val span = usageSpan ?: lastSpan
    val weekStart = localeWeekStart().let { if (trackerUsage?.weekFlipped == true) flippedWeekStart(it) else it }
    val usage = if (tracker && trackerUsage != null && firstStates != null && secondStates != null) {
        rememberUsage(
            span = span,
            inUse = firstStates,
            down = secondStates,
            timeSource = timeSource,
            stretches = trackerUsage.stretches,
            weekStart = weekStart,
            custom = trackerUsage.customDays,
            dailyGoalMs = trackerUsage.offGoalMs,
            active = usageShown,
        )
    } else {
        null
    }
    var pickingGoal by remember { mutableStateOf(false) }
    var pickingTarget by remember { mutableStateOf(false) }
    val panel = rememberStoredSwitch(!(trackerUsage?.panelCollapsed ?: false)) { trackerUsage?.onSetPanelCollapsed?.invoke(!it) }
    val hasUsage by remember(usage, usageShown) {
        derivedStateOf { usage != null && usageShown && usage.value.totals != ScreenUsage.NONE }
    }
    // A reach is celebrated once per current range: live, or at the first look after it. A goal no
    // higher than one already celebrated there is inside that celebration. Only once the range's own
    // rows are in, or the last range's standing in for them could look like a reach.
    val celebrated = trackerUsage?.celebrated.orEmpty()
    val reachUncelebrated by remember(usage, celebrated) {
        derivedStateOf {
            val reading = usage?.value
            val range = reading?.range
            val goal = reading?.offGoal
            reading != null && range != null && goal != null && reading.settled && reading.goalReached &&
                goal.setMs > (celebrated[range] ?: -1L) && timeSource.wallClockMs() < range.toWallMs
        }
    }
    // Resumed, not started: a page behind the lock screen is started, and nobody is looking at it.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val celebrate = reachUncelebrated && hasUsage && LocalPageShown.current &&
        lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    // [strip] [name] What the corner's back unrolls, as one object shared by every kind (see the
    // stopwatch's).
    val back = rememberBackStrips()
    val running = first.isRunning || second.isRunning

    // [awake] Either member running is the pair running; a paused pair has nothing to watch, the same
    // rule as the stopwatch's. [s8] Never for the tracker, which runs whenever tracking is on: it
    // would hold the screen on forever, and a screen that never sleeps is one the tracker would then
    // report as permanently in use.
    KeepScreenOn(hold = !tracker && keepAwake && running)

    // Running shows the member holding the baton; **paused shows the member that was holding it**
    // (§13c.2), which is what [heldBy] is for — falling back to `first` the way the idle case does
    // would swap the clock out from under the user at the instant they pressed pause, and quote a
    // member they had not stopped. Idle still shows the member a swap would start, so the clock is
    // the one about to run: §12.1's default, made visible.
    val active = when {
        second.isRunning -> second
        first.isRunning -> first
        heldBy == second.id -> second
        else -> first
    }
    val resting = if (active === first) second else first
    val hasTime = first.accumulatedMs > 0 || second.accumulatedMs > 0 ||
        first.isRunning || second.isRunning

    // [colour] Transparent, as the stopwatch's: the pager behind paints the background, blended across
    // a swipe between two timers' tints — and the content colour said outright, for the stopwatch's
    // reason (from Transparent, Scaffold derives black text).
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // The same container the stopwatch uses (PLAN §13c.3). The pair has no panel yet — it is
            // here so that the two screens cannot drift apart, and so that whatever gives the pair a
            // panel gets the landscape split for free, as the tracker's totals did.
            TimerLayout(
                panelVisible = hasUsage && panel.value,
                panelSide = PanelSide.End,
                cornerReserve = back.reserve, // [strip]
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                clock = {
                    ElapsedDisplay(
                        state = active,
                        timeSource = timeSource,
                        // Stage 7 is per-instance (§11.3). [s8d] The tracker has its own row, so it
                        // has its flag; the manual pair stays shown until §16b.2's open question is
                        // answered. "Hidden until stopped", per member: the clock is always the
                        // running side, and the resting line under it is a stretch that is over.
                        obscured = tracker && symbols && active.isRunning,
                        onToggle = if (tracker) null else onSwap, // [s8] the screen hands over
                        // Tapping the clock does what the swap button does, the same way tapping the
                        // stopwatch's clock does what its play/pause does. That is one gesture with
                        // two affordances, not two buttons.
                        clickLabel = stringResource(R.string.action_swap),
                        read = { s, now -> s.dualDisplayMs(display, now) },
                        // Inside the circle, under the digits, rather than as a row of its own below
                        // it. Two centred lines of time stacked down the screen read as two clocks of
                        // equal standing; one inside the other says which is the one running.
                        subtitle = if (tracker) {
                            trackerLabel(resting, restingIsFirst = resting === first, timeSource, display)
                        } else {
                            restingLabel(resting, timeSource, display)
                        },
                        subtitleKey = resting.id, // [s8e] every handover moves the line
                        ring = if (usage != null) {
                            {
                                UsageRing(
                                    visible = hasUsage,
                                    reading = { usage.value },
                                    obscured = symbols && active.isRunning,
                                    celebrate = celebrate,
                                    onCelebrate = {
                                        val reading = usage.value
                                        val range = reading.range
                                        val goal = reading.offGoal
                                        if (range != null && goal != null) trackerUsage?.onCelebrated?.invoke(range, goal.setMs)
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else if (!tracker) {
                            {
                                PairRing(
                                    first = first,
                                    second = second,
                                    firstHolds = active === first,
                                    timeSource = timeSource,
                                    hasTime = hasTime,
                                    modifier = Modifier.fillMaxSize(),
                                    targetShare = targetPercent?.let { it / 100f },
                                )
                            }
                        } else {
                            null
                        },
                    )
                },
                panel = {
                    if (usage != null) {
                        // Hidden with the clock, by the clock's own rule: the running side only.
                        val totals: @Composable (Modifier, Dp) -> Unit = { panelModifier, shortenBy ->
                            ScreenUsagePanel(
                                heading = usageHeading(span, trackerUsage?.customDays),
                                usage = { usage.value },
                                onHidden = symbols && first.isRunning,
                                offHidden = symbols && second.isRunning,
                                onSetGoal = { pickingGoal = true },
                                modifier = panelModifier,
                                shortenBy = shortenBy,
                            )
                        }
                        if (sideBySide) {
                            Box(modifier = Modifier.atPanelSide(PanelSide.End)) { totals(Modifier.fillMaxHeight(), 0.dp) }
                        } else {
                            totals(Modifier, capReduction) // [strip] the layout's animated reserve
                        }
                    }
                },
                controls = {
                    if (tracker) { // [s8]
                        TrackingControl(
                            tracking = running,
                            onSetTracking = onSetTracking,
                            panelShown = panel.value,
                            canShowPanel = hasUsage,
                            onShowPanel = panel::set,
                            modifier = Modifier.padding(bottom = 32.dp, top = 8.dp),
                        )
                    } else {
                        Controls(
                            canReset = hasTime,
                            activeIsFirst = active === first,
                            isRunning = running,
                            onSwap = onSwap,
                            onPauseResume = onPauseResume,
                            onReset = onReset,
                            modifier = Modifier.padding(bottom = 32.dp, top = 8.dp),
                        )
                    }
                },
            )

            // The same corner the stopwatch has, through the same container (PLAN §13d.2), so the two
            // kinds cannot disagree about where a per-timer toggle lives or which way the group turns
            // when the window does. [corner] The exit and the gear are handed over rather than placed,
            // so they land wherever the stopwatch's do. [dock] Neither is handed over now: the gear is
            // in the dock, and the exit waits for the overview (PLAN §18.2).
            //
            // [flip] The tracker's back is its two behaviours. [flip2] The pair's is the stopwatch's —
            // its notification toggle, while the app-wide switch allows any. [colour] Both end with the
            // colour tile, every timer having a colour (§18.1). [name] The pair then has its name; the
            // tracker has none — there is only ever one, and §18.1 gives it no name tile.
            val spanChoice = if (usage != null && trackerUsage != null) {
                UsageSpanChoice(
                    span = usageSpan,
                    onSet = trackerUsage.onSetSpan,
                    custom = trackerUsage.customDays,
                    onSetCustom = trackerUsage.onSetCustomDays,
                    weekStart = weekStart,
                    today = {
                        Instant.ofEpochMilli(timeSource.wallClockMs()).atZone(ZoneId.systemDefault()).toLocalDate()
                    },
                )
            } else {
                null
            }
            CompositionLocalProvider(LocalUsageSpan provides spanChoice) {
                TimerCorner(
                    back = {
                        if (tracker) {
                            PopUpButton(popUp = popUp, onClick = { onSetPopUp(!popUp) })
                            LitScreenButton(litCounts = litCounts, onClick = { onSetLitCounts(!litCounts) })
                        } else if (notificationsAllowed) {
                            NotificationButton(enabled = notification, onClick = { onSetNotification(!notification) })
                        }
                        back.ColourTile()
                        if (!tracker) back.NameTile()
                    },
                    // [strip] The colours and the name come out of the corner rather than rising in a sheet.
                    strips = back,
                    onBackClosed = back::close,
                ) {
                    // [awake] Leads, as it does on the stopwatch. [s8] Not on the tracker — see KeepScreenOn.
                    // [s8c] Nor reset mode, which the tracker is always in (PLAN §16b.1).
                    if (!tracker) {
                        KeepAwakeButton(keepAwake = keepAwake, onClick = { onSetKeepAwake(!keepAwake) })
                        ResetModeButton(enabled = resetMode, onClick = { onSetResetMode(!resetMode) })
                        TargetButton(set = targetPercent != null, onClick = { pickingTarget = true })
                    } else {
                        // [s8d] The stopwatch's own button, so the two hide toggles cannot drift apart.
                        SymbolsButton(symbols = symbols, onClick = { onSetSymbols(!symbols) })
                        // Last, against the edge, as a countdown's add-time is: the one that unrolls.
                        if (usage != null) back.RangeTile()
                    }
                }
            }

            // The pair's target sheet, closed the way the off goal's is.
            if (pickingTarget) {
                val sheetState = rememberPickerSheetState()
                val scope = rememberCoroutineScope()
                val close = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { pickingTarget = false }
                    Unit
                }
                ModalBottomSheet(onDismissRequest = { pickingTarget = false }, sheetState = sheetState) {
                    val resources = LocalResources.current
                    PercentPicker(
                        initial = targetPercent ?: DefaultTargetPercent,
                        title = stringResource(R.string.pair_target_title),
                        // In work and break terms, which is how the pair is used.
                        subtitle = { percent -> resources.getString(R.string.pair_target_per_hour, percent * 60 / 100) },
                        onConfirm = { percent ->
                            onSetTarget(percent)
                            close()
                        },
                        onDismiss = close,
                        onClear = if (targetPercent != null) {
                            {
                                onSetTarget(null)
                                close()
                            }
                        } else {
                            null
                        },
                    )
                }
            }

            // The off goal's sheet: the countdown's picker, closed the way that one is.
            if (pickingGoal && trackerUsage != null) {
                val sheetState = rememberPickerSheetState()
                val scope = rememberCoroutineScope()
                val close = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { pickingGoal = false }
                    Unit
                }
                ModalBottomSheet(onDismissRequest = { pickingGoal = false }, sheetState = sheetState) {
                    val start = trackerUsage.offGoalMs ?: DefaultOffGoalMs
                    // Only the range and its untracked time, so the reading's tick does not redraw the wheels.
                    val gap by remember(usage) {
                        derivedStateOf {
                            val reading = usage?.value
                            val untracked = reading?.offGoal?.takeIf { it.adjusted }?.untrackedMs
                            if (reading?.range != null && untracked != null) reading.range to untracked else null
                        }
                    }
                    val resources = LocalResources.current
                    GoalPicker(
                        onDismiss = close,
                        onConfirm = { picked ->
                            trackerUsage.onSetOffGoal(picked)
                            close()
                        },
                        initialHours = (start / 3_600_000L).toInt().coerceAtMost(23),
                        initialMinutes = (start / 60_000L % 60L).toInt(),
                        title = stringResource(R.string.tracker_off_goal_title),
                        // What the panel's ≈ stands for, following the wheels.
                        subtitle = gap?.let { (range, untracked) ->
                            { target ->
                                val moved = range.movedBack(range.goalOf(target), untracked)
                                resources.getString(
                                    R.string.tracker_off_goal_adjusted,
                                    formatElapsedCoarse(moved),
                                    formatElapsedCoarse(untracked),
                                )
                            }
                        },
                        withSeconds = false,
                        onClear = if (trackerUsage.offGoalMs != null) {
                            {
                                trackerUsage.onSetOffGoal(null)
                                close()
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

// Where the wheels stand before any goal: sixteen hours off is eight of use.
private const val DefaultOffGoalMs = 16 * 3_600_000L

// Where the target's wheel stands before any: 45 minutes of work to 15 of break.
private const val DefaultTargetPercent = 75

/**
 * The member that is not running, as text.
 *
 * **Read under the same mode as the clock above it**, which it was not: it always showed the
 * accumulated total, so in reset mode the screen printed a stretch and a running total side by side
 * with nothing to say which was which. That was the resting number reporting a mode the user had
 * switched off, and it is the reason [StopwatchState.heldMs] now exists — a resting member's
 * stretch is the one it has just finished, and the engine keeps it (PLAN §12.2).
 *
 * Both readings are still true statements about the same member; only one of them answers the
 * question the mode is asking.
 */
@Composable
private fun restingLabel(
    state: StopwatchState,
    timeSource: TimeSource,
    display: DualDisplay,
): String {
    // A plain read, not a per-frame one: a resting member is by definition not running, so this value
    // is frozen until the next handover — which is a state change the caller recomposes on anyway.
    val shown = state.dualDisplayMs(display, timeSource.elapsedRealtimeMs())

    // **The tense is the difference**, and it is the same distinction the two notification strings
    // make (PLAN §12.15). Accumulated is where the member stands *now*, so it is still resting;
    // reset mode is the stretch it has already finished, so it rested. Saying "resting" over a
    // finished stretch reads as a running total and quietly reports the mode the user switched off —
    // which is the fault §12.15 was opened for, found on the shade and missed here.
    return stringResource(
        if (display == DualDisplay.CURRENT_SEGMENT) R.string.pair_rested else R.string.pair_resting,
        formatElapsedCoarse(shown),
    )
}

/**
 * [s8] The screen tracker's resting reading: what the screen did *before* the stretch on the clock.
 *
 * Worded as the screen rather than as a member, because the user knows what a screen is and the
 * members have no names of their own. Null until the resting side has anything to report, so a
 * tracker that has just started does not announce that the screen was off for 0:00.
 */
@Composable
private fun trackerLabel(
    state: StopwatchState,
    restingIsFirst: Boolean,
    timeSource: TimeSource,
    display: DualDisplay,
): String? {
    if (state.accumulatedMs == 0L && !state.isRunning) return null
    val shown = formatElapsedCoarse(state.dualDisplayMs(display, timeSource.elapsedRealtimeMs()))
    // The same tense rule as restingLabel (§12.15): reset mode is a finished stretch, the other mode a
    // standing total. The notification's own strings, so the page and the shade say it in one way.
    return stringResource(
        when {
            display == DualDisplay.CURRENT_SEGMENT && restingIsFirst -> R.string.notification_screen_was_on
            display == DualDisplay.CURRENT_SEGMENT -> R.string.notification_screen_was_off
            restingIsFirst -> R.string.notification_screen_on_total
            else -> R.string.notification_screen_off_total
        },
        shown,
    )
}

/**
 * [s8] The screen tracker's whole control row: one button, tracking on or off (PLAN §16).
 *
 * **Stop, not pause** — the glyph says it. Stopping tracking ends the run, because a screen-on stretch
 * frozen at 4:00 and resumed hours later says nothing true; a pause icon would promise a resume that
 * does not exist. Sized as the stopwatch's play button, so the row sits at the same height as every
 * other timer's.
 */
@Composable
private fun TrackingControl(
    tracking: Boolean,
    onSetTracking: (Boolean) -> Unit,
    panelShown: Boolean,
    canShowPanel: Boolean,
    onShowPanel: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The stopwatch's own button, so the two cannot drift apart.
        PanelButton(
            shown = panelShown,
            enabled = canShowPanel,
            onClick = { onShowPanel(!panelShown) },
            modifier = Modifier.size(SecondaryControlSize),
            showLabel = R.string.tracker_show_totals,
            hideLabel = R.string.tracker_hide_totals,
        )
        Surface(
            shape = RoundedCornerShape(PillCorner),
            color = FloatingActionButtonDefaults.containerColor,
            contentColor = contentColorFor(FloatingActionButtonDefaults.containerColor),
            modifier = Modifier
                .size(PillHeight)
                .clip(RoundedCornerShape(PillCorner))
                .clickable(
                    onClickLabel = stringResource(if (tracking) R.string.action_stop_tracking else R.string.action_start_tracking),
                    onClick = { onSetTracking(!tracking) },
                ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = tracking,
                    transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                    label = "trackingIcon",
                ) { on ->
                    Icon(
                        imageVector = if (on) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        // As wide as the panel button, so the pill stays centred where the dock expects it.
        Spacer(Modifier.size(SecondaryControlSize))
    }
}

@Composable
private fun Controls(
    canReset: Boolean,
    activeIsFirst: Boolean,
    isRunning: Boolean,
    onSwap: () -> Unit,
    onPauseResume: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Three buttons now. The old comment here said a pair needs no play/pause because swap *is*
        // the play/pause of an alternating kind — true of starting and handing over, and wrong about
        // stopping, which §13c.2 reverses. Reset keeps the single stopwatch's 64/28 and the two
        // primaries its 76/34, so the two screens' rows still sit at the same height.
        FilledTonalIconButton(
            onClick = onReset,
            enabled = canReset,
            modifier = Modifier.size(64.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.pair_reset_both),
                modifier = Modifier.size(28.dp),
            )
        }

        // [ui] **One pill, split in two**, rather than two circles side by side. Handing over and
        // stopping are the pair's two primary actions and they are peers — neither is the one you
        // press more often — so two equal circles would leave the eye no way to tell which is the
        // primary and no reason to look for one. Joining them says it outright: this is the control
        // for the pair, and it has two halves.
        //
        // It takes the FAB's container colour rather than being one, so it still reads as the same
        // accent the single stopwatch's play button has, at the same 72dp height the row is built
        // around.
        Surface(
            shape = RoundedCornerShape(PillCorner),
            color = FloatingActionButtonDefaults.containerColor,
            contentColor = contentColorFor(FloatingActionButtonDefaults.containerColor),
            modifier = Modifier.height(PillHeight),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = PillHalfWidth, height = PillHeight)
                        .clickable(onClickLabel = stringResource(R.string.action_swap), onClick = onSwap),
                    contentAlignment = Alignment.Center,
                ) {
                    SwapGlyph(activeIsFirst = activeIsFirst, modifier = Modifier.size(32.dp))
                }

                // The seam. Inset from both ends so the pill still reads as one object with a join
                // rather than as two buttons that happen to touch.
                VerticalDivider(
                    modifier = Modifier.height(PillSeamHeight),
                    color = LocalContentColor.current.copy(alpha = 0.25f),
                )

                Box(
                    modifier = Modifier
                        .size(width = PillHalfWidth, height = PillHeight)
                        .clickable(
                            onClickLabel = stringResource(if (isRunning) R.string.pair_pause_both else R.string.action_resume),
                            onClick = onPauseResume,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // The glyph swaps in place rather than the half changing identity — one control
                    // with two faces, borrowing both icons from the single stopwatch's play/pause.
                    AnimatedContent(
                        targetState = isRunning,
                        transitionSpec = {
                            (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut())
                        },
                        label = "pairPauseIcon",
                    ) { running ->
                        Icon(
                            imageVector = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
        }
    }
}

// [ui] 72dp to match the single stopwatch's play button, so the two screens' rows sit at the same
// height. Fully rounded ends; the halves are wide enough that neither is a cramped target.
private val PillHeight = 72.dp
private val PillHalfWidth = 76.dp
private val PillCorner = 36.dp
private val PillSeamHeight = 40.dp

/**
 * Two arrows chasing each other's tails, which turn half a circle every time the baton changes hands.
 *
 * The turn is what makes the button say *what happened* rather than only what it does: a pair's two
 * members look alike, and without it a swap on an idle-looking clock is invisible. Half a turn rather
 * than a whole one because the glyph is two-fold symmetric — half brings it back to looking identical,
 * so the motion reads as a rotation rather than as a spin that overshoots and snaps back.
 *
 * The fade is derived from the rotation instead of being animated beside it, so the two cannot drift
 * apart: [alpha] dips to its minimum at exactly the quarter-turn and is back to full whenever the
 * glyph is at rest, whatever interrupted it on the way.
 */
@Composable
private fun SwapGlyph(activeIsFirst: Boolean, modifier: Modifier = Modifier) {
    var turns by remember { mutableFloatStateOf(0f) }
    var seen by remember { mutableStateOf<Boolean?>(null) }

    // Skips the first composition: arriving on the screen is not a handover, and spinning the glyph
    // on the way in would say one happened.
    LaunchedEffect(activeIsFirst) {
        if (seen != null && seen != activeIsFirst) turns += 0.5f
        seen = activeIsFirst
    }

    val turned by animateFloatAsState(
        targetValue = turns,
        animationSpec = Motion.layout(),
        label = "swapTurn",
    )

    Icon(
        imageVector = Icons.Filled.Autorenew,
        contentDescription = stringResource(R.string.action_swap),
        modifier = modifier
            .rotate(turned * 360f)
            .alpha(1f - 0.7f * abs(sin(2.0 * PI * turned).toFloat())),
    )
}

/**
 * [flip] Pop up on unlock (PLAN §16b.4), on the tracker's back. A toggle in the corner's own
 * language — tonal, filled while on — like the hide toggle on its front. The bell rings while on.
 */
@Composable
private fun PopUpButton(popUp: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (popUp) R.string.tracker_pop_up_stop else R.string.tracker_pop_up),
        checked = popUp,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (popUp) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
            // Says what pressing it does, as the corner's other toggles do.
            contentDescription = stringResource(if (popUp) R.string.tracker_pop_up_stop_description else R.string.tracker_pop_up),
        )
    }
}

/**
 * [flip] Count a lit screen as use (PLAN §3 stage 8), on the tracker's back. A sun because what it
 * decides is whether the screen being *lit*, rather than unlocked, is enough.
 */
@Composable
private fun LitScreenButton(litCounts: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (litCounts) R.string.tracker_count_unlocks else R.string.tracker_count_lit),
        checked = litCounts,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (litCounts) Icons.Filled.LightMode else Icons.Outlined.OutlinedLightMode,
            contentDescription = stringResource(
                if (litCounts) R.string.tracker_count_unlocks_description else R.string.tracker_count_lit_description,
            ),
        )
    }
}

/** The pair's target, set on a sheet. In the corner's toggle language: filled while there is one. */
@Composable
private fun TargetButton(set: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (set) R.string.pair_target_change else R.string.pair_target_set),
        checked = set,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = Icons.Filled.PieChart,
            contentDescription = stringResource(
                if (set) R.string.pair_target_change_description else R.string.pair_target_set_description,
            ),
        )
    }
}

/**
 * PLAN §12.2's two modes. A property of this pair, so it lives here and not in settings (§11.3). In
 * the corner's toggle language: filled while showing this stretch only.
 */
@Composable
private fun ResetModeButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (enabled) R.string.pair_show_total else R.string.pair_show_stretch),
        checked = enabled,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (enabled) Icons.Filled.RestartAlt else Icons.Filled.Timelapse,
            contentDescription = stringResource(
                if (enabled) R.string.pair_showing_stretch else R.string.pair_showing_total,
            ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DualStopwatchPreview() {
    StopwatchTheme(dynamicColor = false) {
        DualStopwatchContent(
            first = StopwatchState(id = StopwatchId.PAIR_FIRST, accumulatedMs = 92_430L),
            second = StopwatchState(id = StopwatchId.PAIR_SECOND, accumulatedMs = 41_100L),
            timeSource = object : TimeSource {
                override fun elapsedRealtimeMs() = 0L
                override fun wallClockMs() = 0L
            },
            display = DualDisplay.ACCUMULATED,
            resetMode = false,
            onSetResetMode = {},
            onSwap = {},
            onPauseResume = {},
            onReset = {},
        )
    }
}
