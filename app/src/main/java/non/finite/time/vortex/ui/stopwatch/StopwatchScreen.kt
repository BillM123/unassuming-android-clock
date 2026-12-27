package non.finite.time.vortex.ui.stopwatch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import non.finite.time.vortex.ui.layout.BoxWithAnswer // [perf]
import non.finite.time.vortex.ui.layout.rememberReading
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Notifications // [flip2]
import androidx.compose.material.icons.filled.NotificationsOff // [flip2]
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.layout.rememberStoredSwitch
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import non.finite.time.vortex.core.model.GoalProgress
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.Lap
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.core.model.progressAt
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.back.rememberBackStrips // [strip] [name]
import non.finite.time.vortex.ui.layout.TimerCorner
import non.finite.time.vortex.ui.overview.FlyingDigits
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.layout.fadingEdges // [flip3]
import non.finite.time.vortex.ui.layout.takesNoHeight
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.StopwatchTheme
import kotlin.math.roundToInt

// [ui] Lap rows are a fixed height so the cap below can be expressed in rows rather than in a
// guessed dp value. The half row is deliberate: the cap lands mid-row so an overflowing list is
// always cut through a row rather than ending cleanly at one, which is what signals "there is more"
// even before the fade is noticed.
// Internal: the tracker's panel is laid out in the same rows.
internal val LapRowHeight = 44.dp
internal val LapDividerHeight = 1.dp
private const val VisibleLapRows = 4.5f
private val LapListMaxHeight = (LapRowHeight + LapDividerHeight) * VisibleLapRows
private val LapFadeHeight = 32.dp

// [ui] Three buttons and a 12dp gap come to 224dp, which a 360dp phone spaces generously. The sizes
// are the pair's sizes (`DualStopwatchScreen`) because the two rows have to sit at the same height —
// swapping between the two kinds should not move the thing the thumb is resting on.
internal val PrimaryControlSize = 72.dp
internal val SecondaryControlSize = 64.dp
internal val SecondaryIconSize = 28.dp
internal val ControlGap = 12.dp

// [ui] How long the panel takes to hand over: as long as the layout moves, so the list being eaten and
// the panel eating it finish together. A dissolve that outlasts the resize would leave a ghost lying
// under a settled clock.
private const val PanelSwapMs = Motion.LayoutMs


// [ui] Monospace glyphs advance at roughly 0.6em; the fraction is how much of the circle's diameter
// the digits are allowed to span, leaving the rest as margin inside the tap area. Both are eyeballed
// constants — adjust if the digits sit too tight or too loose in the circle.
internal const val MonospaceAdvance = 0.62f // [clock] shared with the clock page
internal const val ClockTextWidthFraction = 0.78f // [clock]

// [ui] The clock is always sized as though it held "00:00.00", however many characters are actually
// in it. Sizing to the real length would rescale the digits every time the user hid or revealed the
// time — five glyphs where there were eight — and stage 7 asks for the opposite: the glyphs keep the
// size the digits had, so the change is movement rather than a resize.
private val ClockReferenceChars = "00:00.00".length

// [ui] How far the symbols travel, as a fraction of their own width. Centring eight characters puts
// the first five 1.5 character-widths left of where centring five characters puts them, and 1.5 of 5
// is 0.3 — so the symbols enter from exactly where the mm:ss digits were standing. Expressed as a
// fraction so it needs no density maths and stays right at any clock size.
private const val SymbolSlideFraction = 0.3f

// [ui] How far below the centre the subtitle sits, as a fraction of the digits' font size. Clear of
// the descenders without drifting toward the ring, and it scales with the clock rather than being a
// dp that only looks right at one diameter.
internal const val SubtitleDropFraction = 0.8f // [clock]

@Composable
fun StopwatchScreen(
    viewModel: StopwatchViewModel,
    /** Stage 7: show symbols instead of the time. Hoisted because it is a stored per-timer setting. */
    symbols: Boolean,
    onSetSymbols: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Stage 5's targets. Hoisted for the same reason [symbols] is — a stored per-timer setting. */
    goals: Goals = Goals.EMPTY,
    onAddGoal: (Long) -> Unit = {},
    /** Moves a goal from the first target to the second. One call, because it is one write (§13e.2). */
    onReplaceGoal: (Long, Long) -> Unit = { _, _ -> },
    onRemoveGoal: (Long) -> Unit = {},
    /** Hold the screen on while this stopwatch runs. A stored per-timer setting, like [symbols]. [awake] */
    keepAwake: Boolean = false,
    onSetKeepAwake: (Boolean) -> Unit = {},
    /** The laps or goals folded away. Stored per timer, so it outlasts the app; a lap still opens it. */
    panelCollapsed: Boolean = false,
    onSetPanelCollapsed: (Boolean) -> Unit = {},
    /** [flip2] This stopwatch's own notification toggle, on its corner's back (PLAN §18.1). */
    notification: Boolean = true,
    onSetNotification: (Boolean) -> Unit = {},
    /** [flip2] The app-wide switch. Off, there is no toggle to show. */
    notificationsAllowed: Boolean = true,
    /** [lastgoal] Where a new goal's picker starts, and how it learns the next one. A stored setting. */
    lastGoalTarget: Long? = null,
    onSetLastGoalTarget: (Long) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    StopwatchContent(
        state = state,
        timeSource = viewModel.timeSource,
        symbols = symbols,
        keepAwake = keepAwake, // [awake]
        onSetKeepAwake = onSetKeepAwake, // [awake]
        panelCollapsed = panelCollapsed,
        onSetPanelCollapsed = onSetPanelCollapsed,
        notification = notification, // [flip2]
        onSetNotification = onSetNotification, // [flip2]
        notificationsAllowed = notificationsAllowed, // [flip2]
        lastGoalTarget = lastGoalTarget, // [lastgoal]
        onSetLastGoalTarget = onSetLastGoalTarget, // [lastgoal]
        goals = goals,
        onAddGoal = onAddGoal,
        onReplaceGoal = onReplaceGoal,
        onRemoveGoal = onRemoveGoal,
        onToggle = viewModel::onToggle,
        onReset = viewModel::onReset,
        onLap = viewModel::onLap,
        onSetSymbols = onSetSymbols,
        modifier = modifier,
    )
}

// ModalBottomSheet is still an experimental Material 3 API. Opted in here rather than avoided: the
// alternative is hand-rolling a scrim, a drag-to-dismiss and a back handler, which is more surface to
// get wrong than an annotation is to update when the API settles.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopwatchContent(
    state: StopwatchState,
    timeSource: TimeSource,
    symbols: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onLap: () -> Unit,
    onSetSymbols: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    goals: Goals = Goals.EMPTY,
    onAddGoal: (Long) -> Unit = {},
    onReplaceGoal: (Long, Long) -> Unit = { _, _ -> },
    onRemoveGoal: (Long) -> Unit = {},
    keepAwake: Boolean = false, // [awake]
    onSetKeepAwake: (Boolean) -> Unit = {}, // [awake]
    panelCollapsed: Boolean = false,
    onSetPanelCollapsed: (Boolean) -> Unit = {},
    notification: Boolean = true, // [flip2]
    onSetNotification: (Boolean) -> Unit = {}, // [flip2]
    notificationsAllowed: Boolean = true, // [flip2]
    lastGoalTarget: Long? = null, // [lastgoal]
    onSetLastGoalTarget: (Long) -> Unit = {}, // [lastgoal]
) {
    // [strip] [name] What the corner's back unrolls — the colours, the name — with its tiles and the room
    // it takes, as one object shared by every kind. The colour and the name themselves come from the
    // pager, not from here.
    val back = rememberBackStrips()

    // [awake] **Only while running**: a paused stopwatch has nothing to watch, so the screen sleeps on
    // its usual timeout. `isRunning` changes on start and pause only, never per frame.
    KeepScreenOn(hold = keepAwake && state.isRunning)

    // [ui] Which contents the panel under the clock is showing, and whether it is open at all.
    // Deliberately *not* stored settings: they are where you are looking, not how the timer is
    // configured, and should not survive being away from the app. Saveable so a rotation does not
    // throw them away mid-edit — and, since MainActivity gives each timer screen its own saved-state
    // slot, so a trip to the pair and back does not either. [polish]
    var goalsShown by rememberSaveable { mutableStateOf(false) }
    val panel = rememberStoredSwitch(!panelCollapsed) { onSetPanelCollapsed(!it) }
    val panelShown = panel.value
    var showPicker by rememberSaveable { mutableStateOf(false) }

    // [ui] Which goal the picker is open *on*, or null for a new one (PLAN §13e.2). Two states rather
    // than a nullable one carrying both facts: "no goal" and "not showing" are different things, and
    // folding them together would have made a target of 0 mean "closed".
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }

    // [lastgoal] The last target confirmed in the picker, added or edited, is where the next new goal
    // starts rather than five minutes (the user's call, 2026-10-13): set 30:00, and 35:00 is five flicks
    // away instead of thirty. A stored setting ([lastGoalTarget]), so it outlives closing the app. PLAN
    // §15c notes the alternative considered — the highest existing goal — as a possible upgrade.

    // [ui] The panel has something to show, whether or not it is open. Drives the panel button's
    // enabled state, so the one case with nothing behind it — no laps, laps selected — is a dead
    // button rather than a live one that does nothing.
    val hasPanel = goalsShown || state.laps.isNotEmpty()

    // **Goals are only "open" if they are also visible** (PLAN §13d.2). Everything that follows from
    // the goal list being up — the control slot becoming a plus — asks this rather than `goalsShown`,
    // so hiding the panel puts all of it back at once instead of leaving a plus button pointing at a
    // list that is not there.
    //
    // [polish] The corner toggle is the one exception, and deliberately asks `goalsShown`: it says
    // which list is *chosen*, closed or not, because that is what the panel button will open.
    val goalsOpen = goalsShown && panelShown

    // Only while running: pause is the reveal (PLAN §11.1), which is why there is no separate peek
    // gesture — tapping the clock pauses it, so the gesture is a tap on the thing being revealed.
    // Hoisted to here because the lap list has to agree with the clock: laps left legible under a
    // hidden clock would give the elapsed time away one split at a time.
    val obscured = symbols && state.isRunning

    // [colour] Transparent: the pager behind paints the background, blended across a swipe between two
    // timers' tints, so pages do not meet at a hard edge (the user's call, 2026-10-13). Painted here,
    // each page carried its own tint to the very edge of the swipe. The content colour has to be said
    // outright: Scaffold derives it from the container, and from Transparent it derives nothing, so the
    // digits and the lap times went black.
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        // [ui] An overlay layer over the laid-out column, carrying only the window insets. The gear
        // cannot live inside the Column: that holds the 24dp margin the clock and lap list want, so
        // the gear would sit a margin's width in from the right while its top sat flush against the
        // status bar — visibly not in the corner. Out here it takes its distance from the screen
        // edge, equally on both sides.
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            TimerLayout(
                // Laps take the leading half and goals the trailing one, so the clock crosses to the
                // other side when the panel swaps (PLAN §13c.3). Which side each takes is not a fresh
                // choice: goals sit on the side the button that summons them is on.
                panelVisible = panelShown && hasPanel,
                panelSide = if (goalsShown) PanelSide.End else PanelSide.Start,
                cornerReserve = back.reserve, // [strip]
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                clock = {
                    ElapsedDisplay(
                        state = state,
                        timeSource = timeSource,
                        obscured = obscured,
                        onToggle = onToggle,
                        goals = goals,
                    )
                },
                panel = {
                    // The two contents, each written once and placed by whichever arrangement is in
                    // force. Taking a modifier rather than reading one, because how tall a list may
                    // be is the one thing the two arrangements genuinely disagree about.
                    val lapPanel: @Composable (Modifier) -> Unit = { listModifier ->
                        if (state.laps.isNotEmpty()) {
                            LapList(
                                laps = state.laps,
                                obscured = obscured,
                                modifier = listModifier,
                            )
                        }
                    }
                    val goalPanel: @Composable (Modifier) -> Unit = { listModifier ->
                        GoalList(
                            goals = goals,
                            state = state,
                            timeSource = timeSource,
                            onAdd = {
                                editing = null
                                showPicker = true
                            },
                            onEdit = { target ->
                                editing = target
                                showPicker = true
                            },
                            onRemove = onRemoveGoal,
                            modifier = listModifier,
                        )
                    }

                    if (sideBySide) {
                        // [ui] **Both lists simply exist, and each stands in its own slot** (PLAN
                        // §13e.8). Beside the clock there is nothing for them to take turns over:
                        // laps live on the left and goals on the right, so the one that is not wanted
                        // is parked outside its own edge rather than absent, and `panelSide` moving
                        // is the whole swap — one list travels home as the other travels off, with no
                        // arriving and leaving to arrange.
                        //
                        // This replaces an `AnimatedContent` that had to be *persuaded* to keep the
                        // leaving list composed long enough to be carried away (§13e.5), and which
                        // dropped the goal list anyway. A list that is never removed cannot be
                        // removed too early: the bug class is gone rather than fixed.
                        //
                        // Height is free here, so both take all of it.
                        Box(modifier = Modifier.atPanelSide(PanelSide.Start)) {
                            lapPanel(Modifier.fillMaxHeight())
                        }
                        Box(modifier = Modifier.atPanelSide(PanelSide.End)) {
                            goalPanel(Modifier.fillMaxHeight())
                        }
                    } else {
                        StackedPanel(
                            goalsShown = goalsShown,
                            lapPanel = lapPanel,
                            goalPanel = goalPanel,
                            capReduction = capReduction, // [strip] the layout's animated reserve
                        )
                    }
                },
                controls = {
                    Spacer(Modifier.height(24.dp))

                    Controls(
                        isRunning = state.isRunning,
                        canReset = state.accumulatedMs > 0L || state.isRunning,
                        panelShown = panelShown,
                        canShowPanel = hasPanel,
                        goalsOpen = goalsOpen,
                        onToggle = onToggle,
                        onReset = onReset,
                        // A new lap brings **the lap list** back whatever the user did with it, and
                        // whatever the panel was last showing — the lap they just took is the thing
                        // they pressed the button to see, and reopening onto the goals they had left
                        // there earlier answers a question nobody asked.
                        onLap = {
                            onLap()
                            goalsShown = false
                            panel.set(true)
                        },
                        onAddGoal = {
                            editing = null
                            showPicker = true
                        },
                        onShowPanel = panel::set,
                    )

                    Spacer(Modifier.height(32.dp))
                },
            )

            // [ui] Overlaid rather than given a row of its own: a circle inscribed in a square leaves
            // its corners permanently empty, so this costs no height and the clock keeps the exact
            // diameter it would have had at any lap count.
            //
            // **Everything that is not play, pause, lap or reset is up here** (PLAN §13d.2), which
            // reverses §13b.2's row of five: six controls across the bottom read as clutter, and the
            // ones the row was carrying are not things you do *during* a run. The gear is still
            // squatting (§13b.3): it belongs to the overview (§9c.3), which does not exist yet.
            //
            // [corner] Where the exit and the gear go is TimerCorner's to decide, per arrangement —
            // only the toggles are this screen's. [dock] And neither is handed over now: the gear is in
            // the dock, and the exit waits for the overview (PLAN §18.2).
            //
            // [swap] **Keep-awake leads and goals comes last** (2026-10-04, the user's call from the
            // phone), so goals sits next to the gear. [dock] Next to the edge, now the gear has gone.
            // [flip2] The back's notification toggle shows only while the app-wide switch allows
            // notifications at all. [colour] The colour tile always does, so there is always a back.
            // [name] And the name, last.
            TimerCorner(
                back = {
                    if (notificationsAllowed) {
                        NotificationButton(enabled = notification, onClick = { onSetNotification(!notification) })
                    }
                    back.ColourTile()
                    back.NameTile()
                },
                // [strip] The colours and the name come out of the corner rather than rising in a sheet.
                strips = back,
                onBackClosed = back::close,
            ) {
                KeepAwakeButton(keepAwake = keepAwake, onClick = { onSetKeepAwake(!keepAwake) }) // [awake] [swap] was third

                SymbolsButton(symbols = symbols, onClick = { onSetSymbols(!symbols) })

                // [swap] was first.
                // A toggle rather than an action: it swaps what the panel is showing (§13b.4) and
                // stays pressed while it is doing so, which is the only thing telling the user that
                // the list under the clock is not the lap list.
                //
                // [polish] **It chooses the list; the panel button shows and hides it.** So it stays
                // pressed while goals are chosen *and the panel is closed* — otherwise nothing on
                // screen says what the panel button is about to open. And a press opens the panel in
                // both directions, the same rule the lap button already follows: anything that picks
                // a list also shows it, and only the panel button hides. A press that only chose
                // would change nothing on screen but this button's shade.
                val listLabel = stringResource(if (goalsShown) R.string.stopwatch_show_laps else R.string.stopwatch_show_goals)
                ToggleTile(
                    label = listLabel,
                    checked = goalsShown,
                    onClick = {
                        goalsShown = !goalsShown
                        panel.set(true)
                    },
                ) {
                    // Says what pressing it does, as its neighbours do.
                    Icon(imageVector = Icons.Filled.Adjust, contentDescription = listLabel)
                }
            }

            // [ui] Rises from the bottom edge, which is where the button that summoned it lives, and
            // leaves the same way. A dialog in the middle of the screen would have no such origin —
            // §13b.5 chose a cylinder precisely because a value should have a *place*, and the thing
            // holding it earns the same treatment. A sheet also brings the scrim, the drag-to-dismiss
            // and the back gesture, none of which is worth hand-rolling for a container.
            //
            // **The same sheet edits a goal** (PLAN §13e.2), opened on that goal's own value rather
            // than on the default five minutes. Nothing else about it changes: the wheels already
            // holding the number are what say which goal this is, so only the confirm button has to
            // read differently.
            if (showPicker) {
                val edited = editing
                val sheetState = rememberPickerSheetState()
                val scope = rememberCoroutineScope()

                // [ui] **A button has to close the sheet the way a drag does** (PLAN §13e.3): run
                // `hide()`, then stop composing it. Dropping `showPicker` on its own takes the sheet
                // out of the tree, and a thing that is no longer there cannot animate — the panel
                // vanished from the middle of the screen instead of going back down to the edge it
                // came from, which is the same "a layout that switches cannot animate" fact the
                // convention in CLAUDE.md states about layouts.
                //
                // Only the scrim, the drag and the back gesture reach `onDismissRequest`, and they
                // arrive *after* the sheet has already played that animation itself — which is why
                // three of the five ways out of here were right and the two buttons were not.
                //
                // `invokeOnCompletion` rather than a second statement in the coroutine: a `hide()`
                // cancelled part-way — by a rotation, or by the user grabbing the sheet — must still
                // end with the sheet gone, and the completion handler runs on a cancellation too.
                val close = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showPicker = false }
                    Unit
                }

                // [ui] **The sheet's speed is Material's and cannot currently be ours** (PLAN
                // §13e.6). Both directions read the same token — `DefaultSpatial`, a spring of
                // damping 0.9 and stiffness 700, so about 170ms — which is symmetric and quicker
                // than anything else the app moves at. Replacing it means providing a `MotionScheme`,
                // and in material3 1.4.0 that interface is `internal`: the JVM class is public but
                // the Kotlin declaration is not, so the substitution does not compile. Left alone
                // deliberately rather than worked around.
                ModalBottomSheet(
                    onDismissRequest = { showPicker = false },
                    sheetState = sheetState,
                ) {
                    GoalPicker(
                        onDismiss = close,
                        onConfirm = { target ->
                            // Written before the animation rather than after it, so the list behind
                            // the sheet already holds the new goal as it comes down.
                            if (edited == null) {
                                onAddGoal(target)
                            } else {
                                onReplaceGoal(edited, target)
                            }
                            onSetLastGoalTarget(target) // [lastgoal]
                            close()
                        },
                        // Defaulted when adding, which is what leaves §13b.5's five minutes in one
                        // place rather than restating it here. [lastgoal] Unless a goal has been set
                        // since the app opened: a new one then starts at that.
                        //
                        // Capped at the wheel's own top rather than wrapped: nothing in the UI can
                        // set a goal past 24 hours, but the debug seeder takes any number of seconds,
                        // and `mod 24` would quietly show such a goal as three hours.
                        initialHours = (edited ?: lastGoalTarget)
                            ?.let { (it / 3_600_000L).toInt().coerceAtMost(23) } ?: 0,
                        initialMinutes = (edited ?: lastGoalTarget)?.let { (it / 60_000L % 60L).toInt() } ?: 5,
                        initialSeconds = (edited ?: lastGoalTarget)?.let { (it / 1_000L % 60L).toInt() } ?: 0,
                        confirmLabel = stringResource(if (edited == null) R.string.action_set else R.string.action_save),
                    )
                }
            }
        }
    }
}

/**
 * The panel under a stacked clock: **one place, two contents** (PLAN §13b.4). The goal list is not a
 * second surface below the laps — it *is* the lap list, holding different rows, which is what keeps
 * the clock the same size whichever is showing.
 *
 * **The arriving list overshadows the leaving one** (PLAN §13d.3). It appears at full strength,
 * anchored to the same top edge, and the one it replaces is left where it was to be eaten from the
 * bottom — by the panel closing over it and by the clock coming down. The pair of horizontal slides
 * this replaced was two objects passing, which said the lists were side by side somewhere.
 *
 * **Which is exactly what they are beside a clock, and why this is only the stacked case** (§13e.8).
 * There the two lists are two places and both simply exist, each parked outside its own edge until
 * wanted — so there is no arriving and leaving to arrange, and none of the machinery below applies.
 */
@Composable
private fun StackedPanel(
    goalsShown: Boolean,
    lapPanel: @Composable (Modifier) -> Unit,
    goalPanel: @Composable (Modifier) -> Unit,
    /**
     * [strip] Taken off the list's cap while the corner's colour strip is out, so a list at its cap
     * gives up exactly the room the clock moves down into and the clock keeps its size. A shorter list
     * is under the cap anyway and loses nothing — the clock above it already has room to spare.
     */
    capReduction: Dp = 0.dp,
) {
    AnimatedContent(
        targetState = goalsShown,
        transitionSpec = {
            // No entrance: overshadowing *is* the entrance, and a list fading in over a list fading
            // out is a dissolve — both legible at once, which is the one thing this must not be. The
            // exit's duration is what keeps the leaving child composed long enough to be eaten.
            //
            // **Which of the two is in front is AnimatedContent's own ordering**: it appends the
            // incoming state to its visible list, so the arriving child is drawn last. That is the
            // default `targetContentZIndex` exists to override, and nothing here overrides it — if a
            // version ever flips it, the symptom is the old list lying on top of the new one.
            //
            // `using null` disables AnimatedContent's own size animation. The container in
            // `TimerLayout` already has animateContentSize, and two animators on one height is what
            // made the old swap judder; here it matters more than before, because that single
            // animator is the motion the whole effect rests on.
            EnterTransition.None togetherWith
                fadeOut(tween(PanelSwapMs, easing = LinearEasing)) using null
        },
        label = "lapsOrGoals",
    ) { showGoals ->
        // Which of the two children this is: the one that disagrees with the current target is on its
        // way out. Read off the state rather than from the child's transition, which is the same
        // answer without an experimental opt-in.
        val leaving = showGoals != goalsShown

        val vanish by animateFloatAsState(
            targetValue = if (leaving) 1f else 0f,
            animationSpec = tween(PanelSwapMs, easing = LinearEasing),
            label = "panelVanish",
        )

        // The list is capped so the clock above keeps a workable size; past the cap it scrolls
        // instead of pushing the clock further up.
        val panelHeight = Modifier.heightIn(max = (LapListMaxHeight - capReduction).coerceAtLeast(0.dp))

        Box(
            modifier = if (leaving) {
                Modifier.takesNoHeight().dissolveFromBottom(vanish)
            } else {
                Modifier
            },
        ) {
            if (showGoals) goalPanel(panelHeight) else lapPanel(panelHeight)
        }
    }
}

/**
 * The clock face, and the only place the running time is read.
 *
 * A value that changes every frame re-runs everything from wherever it is read down. So it is not read
 * in this body either: only what draws the hundredths and the goal ring reads it, and the rest reads
 * something derived from it that changes once a second or less.
 */
@Composable
internal fun ElapsedDisplay(
    state: StopwatchState,
    timeSource: TimeSource,
    obscured: Boolean,
    /**
     * What tapping the clock does, or null for a clock that is not a control. [s8] The screen tracker's
     * is not: it has no handover — the screen hands over — and its one control is a reset, which is
     * too much to leave lying on the largest target on the screen.
     */
    onToggle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /**
     * What tapping the clock is called, for a screen reader. Defaulted rather than derived inside
     * because a pair's clocks answer a tap differently: there is no pause there, so tapping a member
     * hands it the baton (PLAN §12.1).
     */
    clickLabel: String = stringResource(if (state.isRunning) R.string.action_pause else R.string.action_start),
    /**
     * Which number this clock shows. The pair reads only the current stretch in one of its two modes
     * (PLAN §12.2), and the choice belongs to the caller rather than to the clock.
     */
    read: (StopwatchState, Long) -> Long = StopwatchState::elapsedMsAt,
    /**
     * This stopwatch's goals, drawn as a ring around the face (stage 5, PLAN §13b.1). Defaulted to
     * none because the pair has none and cannot have any yet (§13.10).
     */
    goals: Goals = Goals.EMPTY,
    /**
     * A second, quieter line inside the circle, under the digits.
     *
     * Supplied by the caller for anything that does **not** need the per-frame elapsed value — the
     * pair's resting reading is the one caller today. When it is null the clock fills the slot itself
     * with the next goal, which *does* need the live value and so can only be worked out in here.
     *
     * Note the two obey different hidden-clock rules, and that is not an inconsistency. A goal is a
     * target the user chose and is safe to draw (PLAN §13.9f); a resting reading is a measurement,
     * and the caller is responsible for obscuring it like any other.
     */
    subtitle: String? = null,
    /**
     * [s8e] What the subtitle is *about*, beside what it says. A pair passes its resting member, so a
     * handover moves the line even when both members read the same second: the text being equal is
     * a coincidence, and a swap that animates only sometimes reads as one that sometimes failed.
     */
    subtitleKey: Any? = null,
    /**
     * The number the digits show, from the one [read] gives. A countdown shows what is left while its
     * ring is handed what has passed, since the ring always fills towards a target.
     */
    display: (Long) -> Long = { it },
    /** What holding the clock does, if anything: a countdown opens its picker. */
    onLongClick: (() -> Unit)? = null,
    /** A countdown at zero, so the ring calls for attention. See [GoalRing]. */
    ringing: Boolean = false,
    /**
     * A ring of the caller's own round the face, where the goal ring goes: the tracker's usage.
     * It must not need the per-frame value, which is what keeps it from being redrawn with the digits.
     */
    ring: (@Composable () -> Unit)? = null,
) {
    // Held, not read: read in this body, the per-frame value would re-run all of it every frame. Each
    // part below reads what it needs, most of them through something that changes far less often.
    val elapsed = rememberElapsedMs(state, timeSource, read)
    val currentDisplay by rememberUpdatedState(display)
    val currentGoals by rememberUpdatedState(goals)
    val shownMs = remember { derivedStateOf { currentDisplay(elapsed.value) } }
    val shownSeconds = remember { derivedStateOf { shownMs.value / 1_000L } }

    // [ui] The clock face. CircleShape only produces an actual circle on a square element — on a
    // wide one it degenerates into a pill — so the tap area is sized to the smaller of the two
    // available dimensions rather than filling the box. That also makes it shrink correctly as the
    // lap list grows and takes height away.
    //
    // The circle is the shape a goal-progress ring gets drawn around (roadmap stage 5); this Box is
    // where that arc will go.
    BoxWithAnswer(
        ask = { minOf(maxWidth, maxHeight) },
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) { diameter ->

        // Sized so the digits still fit when an hour appears and the string grows from "00:00.00" to
        // "1:00:00.00". Deliberately ignores the system font scale: the constraint here is
        // geometric, and honouring the scale would let the digits spill out of the circle.
        //
        // Not sized from what is on screen, though — see ClockReferenceChars. While hidden the
        // reference stays at eight characters *whatever the elapsed time is*, because sizing it to
        // the real string would quietly shrink the glyphs at the hour mark and give the hour away,
        // which is the whole thing §11.1 is arranged to avoid.
        val shownLength by remember { derivedStateOf { elapsedLength(shownMs.value) } }
        val referenceLength =
            if (obscured) ClockReferenceChars
            else maxOf(shownLength, ClockReferenceChars)

        // Animated over the *length* rather than the resulting size, so the only remaining resize —
        // an hour appearing while the time is shown — eases instead of jumping.
        val animatedLength by animateFloatAsState(
            targetValue = referenceLength.toFloat(),
            label = "clockLength",
        )
        val fontSize = with(LocalDensity.current) {
            (diameter * ClockTextWidthFraction / (animatedLength * MonospaceAdvance)).toSp()
        }

        Box(
            modifier = Modifier
                .size(diameter)
                .clip(CircleShape)
                .then( // [s8] no ripple and no announcement on a clock that does nothing
                    if (onToggle != null && onLongClick != null) {
                        Modifier.combinedClickable(
                            onClickLabel = clickLabel,
                            onClick = onToggle,
                            onLongClick = onLongClick,
                        )
                    } else if (onToggle != null) {
                        Modifier.clickable(onClickLabel = clickLabel, onClick = onToggle)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // [ui] The ring the circle was made a circle *for*.
            //
            // Stage 7 takes the *fill* rather than the ring — see GoalRing's `obscured`. This
            // visibility is only the goals themselves coming and going: there is a ring exactly
            // when there are goals, whatever the time.
            AnimatedVisibility(
                visible = !goals.isEmpty,
                // [ui] Grows into place from slightly inside itself rather than appearing: the ring
                // arrives *around* the clock, and a fade alone would give it no direction. Hiding the
                // clock deliberately does not use this — that fades the fill in place and leaves the
                // ring where it is, because the goals have not gone anywhere.
                enter = fadeIn() + scaleIn(initialScale = 0.92f),
                exit = fadeOut() + scaleOut(targetScale = 0.92f),
            ) {
                LiveGoalRing(elapsed = elapsed, goals = goals, obscured = obscured, ringing = ringing)
            }

            ring?.invoke()

            // [ui] The digits stay where they are and the symbols do the travelling. Both strings
            // share their first five characters, and the symbols enter from exactly where those
            // characters were standing before the hundredths went away, then slide to the middle —
            // so hiding reads as one clock losing its precision rather than as two clocks being
            // swapped. clip = false because the slide starts outside the container's own bounds.
            //
            // Keyed on `obscured` alone. Keying it on the text would play this on every glyph
            // change, once a second, forever.
            AnimatedContent(
                targetState = obscured,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    // `using` after an if binds to its last branch alone: hiding, the one sliding in
                    // from outside, was the one left clipped.
                    val content = if (targetState) {
                        (fadeIn() + slideInHorizontally { width ->
                            -(width * SymbolSlideFraction).roundToInt()
                        }) togetherWith fadeOut()
                    } else {
                        fadeIn() togetherWith (fadeOut() + slideOutHorizontally { width ->
                            -(width * SymbolSlideFraction).roundToInt()
                        })
                    }
                    content using SizeTransform(clip = false)
                },
                label = "clockReveal",
            ) { hidden ->
                if (hidden) {
                    // One clock per entry into this branch, which is how §11.1's "fresh glyphs on
                    // every reveal" happens: hiding the time again composes this branch afresh and
                    // the old arrangement is simply gone. It also leaves the *outgoing* copy holding
                    // its own instance, so the symbols slide away as they were rather than
                    // re-rolling on the way out.
                    val symbolClock = remember { SymbolClock() }
                    Text(
                        // By the second: no glyph changes more often than the digit under it.
                        text = symbolClock.render(shownSeconds.value * 1_000L),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = fontSize,
                            lineHeight = fontSize * 1.15f,
                            fontFamily = FontFamily.Monospace,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    // Split where the overview's row stops, so the time can fly to it (FlyingDigits).
                    // The digits alone, not the ring: the time is what the row shares.
                    val head by remember { derivedStateOf { formatElapsedCoarse(shownSeconds.value * 1_000L) } }
                    FlyingDigits(
                        head = { head },
                        tail = { formatHundredths(shownMs.value) },
                        fontSize = fontSize,
                        tailShown = true,
                    )
                }
            }

            // [ui] The second line, *inside* the circle rather than in a row beneath it. The circle's
            // lower half is empty by construction, so putting it there costs no layout, no height and
            // no new chrome — which is the whole reason for moving it in.
            //
            // Offset from the centre by a fraction of the digits' own size rather than given a
            // position: the digits stay exactly where they are whether or not there is a subtitle, so
            // setting the first goal does not nudge the clock. Sizing it off `fontSize` keeps it
            // glued under them at any diameter.
            val nextGoal by remember { derivedStateOf { currentGoals.nextUnreachedAt(elapsed.value) } }
            val line = subtitle ?: nextGoal?.let { stringResource(R.string.stopwatch_next_goal, formatElapsedCoarse(it)) }

            AnimatedContent(
                targetState = Subtitle(line, subtitleKey), // [s8e]
                // Rises into place. A goal being superseded by the next one is a small forward step,
                // not a substitution, so the new line comes from below where the old one was.
                transitionSpec = {
                    (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() using null
                },
                label = "clockSubtitle",
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = with(LocalDensity.current) { fontSize.toDp() * SubtitleDropFraction }),
            ) { (text, _) ->
                if (text != null) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** The goal ring, following the clock. On its own so that its per-frame read re-runs only this. */
@Composable
private fun LiveGoalRing(elapsed: State<Long>, goals: Goals, obscured: Boolean, ringing: Boolean) {
    val now = elapsed.value
    // Held so the ring still has a shape to draw while it fades out, its goals gone.
    val last = remember { arrayOfNulls<GoalProgress>(1) }
    goals.progressAt(now)?.let { last[0] = it }
    last[0]?.let { shape ->
        GoalRing(
            progress = shape,
            reachedCount = goals.reachedCountAt(now),
            goalCount = goals.size,
            obscured = obscured,
            modifier = Modifier.fillMaxSize(),
            ringing = ringing,
        )
    }
}

/** [s8e] The clock's second line and what it is about; equal only when both are. */
private data class Subtitle(val text: String?, val key: Any?)

/**
 * Recomputes elapsed time once per displayed frame while running, and exactly once when paused.
 *
 * [withFrameMillis] hands back the compositor's own frame clock, so this is naturally throttled to
 * the display refresh rate and stops entirely when the app is not being drawn — no timer to leak, no
 * coroutine left ticking in the background.
 */
@Composable
internal fun rememberElapsedMs(
    state: StopwatchState,
    timeSource: TimeSource,
    read: (StopwatchState, Long) -> Long = StopwatchState::elapsedMsAt,
): State<Long> = rememberReading(state, read, take = { read(state, timeSource.elapsedRealtimeMs()) }) {
    if (state.isRunning) while (true) withFrameMillis { update() }
}

/**
 * [flip2] This timer's own "show in the shade" (PLAN §18.1), on the back of its corner. In the corner's
 * toggle language — tonal, filled while on. Shared by the stopwatch and the pair, so the two cannot
 * disagree about what the bell means.
 *
 * Only composed while the app-wide switch allows notifications at all: a toggle under a kill switch
 * that is off would be a choice that changes nothing (the user's call, 2026-10-12).
 */
@Composable
internal fun NotificationButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (enabled) R.string.timer_hide_notification else R.string.timer_show_notification),
        checked = enabled,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (enabled) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
            // Says what pressing it does, as the corner's other toggles do.
            contentDescription = stringResource(
                if (enabled) R.string.timer_hide_notification_description else R.string.timer_show_notification_description,
            ),
        )
    }
}

// [ui] Stage 7's toggle, and deliberately *not* one of the stopwatch controls: hiding the time is a
// property of the timer rather than an action on it, which is why it sits with the gear instead of
// beside reset and lap. Tonal rather than filled so the corner reads as one primary button plus a
// modifier, not as two things of equal weight.
//
// **A toggle button, so that being on inverts it the way the goals button does** (PLAN §13e.7). It
// was a plain `FilledTonalIconButton` carrying a swapped glyph, which left the two toggles in the
// same corner saying their state in two different languages: one filled itself in, the other changed
// its picture. The glyph still swaps — it says which way the press goes — but the colour is what says
// the timer is currently hidden, and it says it the same way its neighbour does.
//
// The glyph swaps with a scale rather than a crossfade — nothing here travels anywhere, so the motion
// that means something is the icon replacing itself rather than dissolving into another.
// [s8d] Internal: the screen tracker's corner has it too.
@Composable
internal fun SymbolsButton(symbols: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (symbols) R.string.timer_show_time else R.string.timer_hide_time),
        checked = symbols,
        onClick = onClick,
        modifier = modifier,
    ) {
        AnimatedContent(
            targetState = symbols,
            transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
            label = "symbolsIcon",
        ) { hidden ->
            Icon(
                imageVector = if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                // Says what pressing it does, not what the state is: a screen reader user gets no
                // help from being told the current value of a button they are about to press.
                contentDescription = stringResource(
                    if (hidden) R.string.timer_show_time_description else R.string.timer_hide_time_description,
                ),
            )
        }
    }
}

// [awake] A toggle in the goals button's language: the fill says it is on, and the glyph stays put.
// Unlike the symbols button there is no "which way does the press go" to say — a cup does not have an
// opposite worth drawing. On while paused is still on; it simply has nothing to hold until the next
// start, which is the rule rather than a state worth a third look.
//
// Internal, like the zoom and gear buttons below, because the pair carries it too.
@Composable
internal fun KeepAwakeButton(keepAwake: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ToggleTile(
        label = stringResource(if (keepAwake) R.string.timer_let_sleep else R.string.timer_keep_awake),
        checked = keepAwake,
        onClick = onClick,
        modifier = modifier,
    ) {
        Icon(
            imageVector = Icons.Filled.Coffee,
            contentDescription = stringResource(
                if (keepAwake) R.string.timer_let_sleep_description else R.string.timer_keep_awake_description,
            ),
        )
    }
}

/**
 * [awake] Holds the screen on while [hold] is true and this is in the composition.
 *
 * Set on the View rather than as the window's FLAG_KEEP_SCREEN_ON because the View's flag only holds
 * while that View is on screen and this effect is composed — so leaving the page, or the app going to
 * the background, lets go without anything having to remember to clear it. One function for both
 * kinds, so "what holds the screen" cannot be answered two ways.
 */
@Composable
internal fun KeepScreenOn(hold: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, hold) {
        view.keepScreenOn = hold
        onDispose { view.keepScreenOn = false }
    }
}

/** What the slot beside play is currently offering. */
private enum class ControlSlot { Lap, Reset, AddGoal }

/**
 * Three buttons, centred (PLAN §13d.1):
 *
 * | | |
 * |---|---|
 * | 1 | show / hide the panel |
 * | 2 | play / pause |
 * | 3 | lap, reset, or add a goal |
 *
 * **Back to the shape it had before §13b.2's row of five**, which is also the shape the pair's row
 * still has, so the two screens' rows sit at the same height and answer to the same grammar. The row
 * is for what you do *during* a run; everything that configures the timer or leaves it went to the
 * corner (§13d.2). Six controls across the bottom was clutter, and clutter at the one place the eye
 * has to find play in a hurry.
 *
 * A fixed gap around a centred group, not `SpaceBetween`: three buttons spread to the margins read as
 * three separate things rather than one control. The thumb-reach argument that wanted them spread
 * went with the two slots it was spreading.
 */
@Composable
private fun Controls(
    isRunning: Boolean,
    canReset: Boolean,
    panelShown: Boolean,
    canShowPanel: Boolean,
    goalsOpen: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onLap: () -> Unit,
    onAddGoal: () -> Unit,
    onShowPanel: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // [ui] Adding a goal outranks both of the others while the goal list is up, *including while the
    // stopwatch is paused* — a goal is a perfectly reasonable thing to set on a stopwatch that is not
    // running, so this slot does not fall back to reset the way it otherwise would.
    val slot = when {
        goalsOpen -> ControlSlot.AddGoal
        isRunning -> ControlSlot.Lap
        else -> ControlSlot.Reset
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelButton(
            shown = panelShown,
            enabled = canShowPanel,
            onClick = { onShowPanel(!panelShown) },
            modifier = Modifier.size(SecondaryControlSize),
        )

        // [ui] Icon-only throughout: the glyphs are unambiguous on a stopwatch, and dropping the
        // labels lets the buttons be round and much larger. contentDescription stops being optional
        // here — with no visible text it is the only thing a screen reader can announce.
        FloatingActionButton(
            onClick = onToggle,
            shape = CircleShape,
            modifier = Modifier.size(PrimaryControlSize),
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (isRunning) R.string.action_pause else R.string.action_start),
                modifier = Modifier.size(32.dp),
            )
        }

        // [ui] One slot, three jobs. Note that lap-or-reset is a *layout* choice and not the "cannot
        // reset while running" rule, which stays not load-bearing: the notification keeps its own
        // reset button, and reset() still pauses first and closes the run (§1.3). The glyph swaps in
        // place rather than the button being replaced, because it is the same button doing the thing
        // the stopwatch currently needs.
        FilledTonalIconButton(
            onClick = when (slot) {
                ControlSlot.AddGoal -> onAddGoal
                ControlSlot.Lap -> onLap
                ControlSlot.Reset -> onReset
            },
            enabled = slot != ControlSlot.Reset || canReset,
            modifier = Modifier.size(SecondaryControlSize),
        ) {
            AnimatedContent(
                targetState = slot,
                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                label = "lapResetIcon",
            ) { current ->
                Icon(
                    imageVector = when (current) {
                        ControlSlot.AddGoal -> Icons.Filled.Add
                        ControlSlot.Lap -> Icons.Filled.Flag
                        ControlSlot.Reset -> Icons.Filled.Refresh
                    },
                    contentDescription = stringResource(
                        when (current) {
                            ControlSlot.AddGoal -> R.string.goal_add
                            ControlSlot.Lap -> R.string.stopwatch_lap
                            ControlSlot.Reset -> R.string.action_reset
                        },
                    ),
                    modifier = Modifier.size(SecondaryIconSize),
                )
            }
        }
    }
}

/**
 * Shows and hides the panel (PLAN §13d.2).
 *
 * An action with two faces rather than a toggle, because the state it would sit pressed in is the
 * default one — a button lit up almost all the time says nothing, and the glyph already says which
 * way it goes. Disabled when there is nothing behind it, which is the single case of an empty lap
 * list with goals not selected.
 */
@Composable
internal fun PanelButton(
    shown: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Int = R.string.stopwatch_show_list,
    hideLabel: Int = R.string.stopwatch_hide_list,
) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        AnimatedContent(
            targetState = shown,
            transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
            label = "panelIcon",
        ) { open ->
            Icon(
                imageVector = if (open) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                // Says what pressing it does, not what the state is.
                contentDescription = stringResource(if (open) hideLabel else showLabel),
                modifier = Modifier.size(SecondaryIconSize),
            )
        }
    }
}

// [ui] The empty check moved to the caller, which needs it anyway to decide whether to hand this a
// weight. Two places asking "are there laps" would be one too many.
@Composable
private fun LapList(laps: List<Lap>, obscured: Boolean, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()

    // [ui] Newest lap is at index 0. LazyColumn keeps the previously-anchored item stable when the
    // list changes, so prepending pushes the new lap above the viewport and it is never seen without
    // scrolling. Bringing index 0 back into view is the whole fix — no follow/detach mode, because
    // laps only ever appear as the direct result of the user pressing Lap.
    //
    // Snapped, not animated. The list is momentarily scrollable even below the height cap, because
    // the container's height animation lags the row that was just added, and an animated scroll then
    // spends 300ms visibly correcting a position the user never saw as correct. Snapping means the
    // position is never wrong; the motion that sells the new lap is animateItem on the row itself.
    LaunchedEffect(laps.size) {
        if (laps.isNotEmpty()) listState.scrollToItem(0)
    }

    // [ui] Fade whichever edge has content beyond it. Animated so the fade grows in rather than
    // popping when the list first becomes scrollable.
    val topFade by animateFloatAsState(
        targetValue = if (listState.canScrollBackward) 1f else 0f,
        label = "lapTopFade",
    )
    val bottomFade by animateFloatAsState(
        targetValue = if (listState.canScrollForward) 1f else 0f,
        label = "lapBottomFade",
    )

    LazyColumn(
        state = listState,
        modifier = modifier.fadingEdges(topFade, bottomFade),
    ) {
        // asReversed rather than reversed: a view over the same list instead of a fresh copy of every
        // lap on every recomposition. Safe because `laps` is replaced wholesale on each state change
        // and never mutated in place — a view over a mutable list would be a different story.
        items(laps.asReversed(), key = { it.index }) { lap ->
            val previous = laps.getOrNull(lap.index - 2)

            // [ui] Row and divider are wrapped so animateItem has a single node to animate — applied
            // to the Row alone it would slide the text out from under its own divider. The new lap
            // fades in where it belongs and the rows below it glide down to make room, instead of
            // every row jumping and a scroll chasing after them.
            Column(modifier = Modifier.animateItem()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(LapRowHeight),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.stopwatch_lap_number, lap.index),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // [ui] Static, where the clock above moves. A lap is a finished measurement and
                    // nothing about it is still running, so there is nothing for moving glyphs to
                    // stand for — the display moves only when the thing behind it does. Fixed at
                    // "??:??.??" rather than mirroring the real string, so a lap past the hour does
                    // not announce itself by growing (§11.1).
                    Text(
                        text = if (obscured) OBSCURED_LAP
                        else formatElapsed(lap.splitMs(previous)),
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = if (obscured) OBSCURED_LAP else formatElapsed(lap.atElapsedMs),
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = LapDividerHeight,
                )
            }
        }
    }
}

/**
 * Erases the content upward from its own bottom edge as [progress] runs 0 to 1.
 *
 * The same [BlendMode.DstIn] trick as [fadingEdges] — see there for why the offscreen layer is
 * required — but with the fade's front *travelling* rather than its opacity changing. At 0 the front
 * is one band below the bottom edge, so nothing is touched; at 1 it has passed the top. The gradient
 * clamps beyond both stops, which is what makes a band a few dp tall erase everything below it.
 */
private fun Modifier.dissolveFromBottom(progress: Float, band: Dp = LapFadeHeight): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val bandPx = band.toPx()
        val front = (size.height + bandPx) * (1f - progress)

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = front - bandPx,
                endY = front,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Preview(showBackground = true)
@Composable
private fun StopwatchPreview() {
    StopwatchTheme(dynamicColor = false) {
        PreviewContent()
    }
}

// [ui] A separate preview rather than a parameter on the one above, so both render at once and the
// backgrounds can be compared side by side. Dark is the only mode where the difference is the point:
// in light the tinted scheme is already nearly white.
@Preview(showBackground = true)
@Composable
private fun StopwatchPureBlackPreview() {
    StopwatchTheme(darkTheme = true, dynamicColor = false, pureBackground = true) {
        PreviewContent()
    }
}

@Composable
private fun PreviewContent() {
    StopwatchContent(
        state = StopwatchState(
            id = StopwatchId.DEFAULT,
            accumulatedMs = 92_430L,
            laps = listOf(Lap(1, 21_000), Lap(2, 55_500), Lap(3, 88_100)),
        ),
        timeSource = object : TimeSource {
            override fun elapsedRealtimeMs() = 0L
            override fun wallClockMs() = 0L
        },
        // The preview state is paused, and pause reveals the time — so this shows digits either way.
        // The symbol clock is worth looking at while it is running, which a preview cannot do.
        symbols = false,
        onToggle = {},
        onReset = {},
        onLap = {},
        onSetSymbols = {},
    )
}
