package non.finite.time.vortex.ui.countdown

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import kotlin.math.abs
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import non.finite.time.vortex.ui.stopwatch.formatAddStep
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import non.finite.time.vortex.core.model.CountdownPlan
import non.finite.time.vortex.core.model.Goals
import non.finite.time.vortex.core.model.StopwatchState
import non.finite.time.vortex.data.TimerSound
import non.finite.time.vortex.ui.back.rememberBackStrips
import non.finite.time.vortex.ui.sound.SoundButton
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerCorner
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.stopwatch.ControlGap
import non.finite.time.vortex.ui.stopwatch.ElapsedDisplay
import non.finite.time.vortex.ui.stopwatch.GoalPicker
import non.finite.time.vortex.ui.stopwatch.rememberPickerSheetState
import non.finite.time.vortex.ui.stopwatch.KeepAwakeButton
import non.finite.time.vortex.ui.stopwatch.KeepScreenOn
import non.finite.time.vortex.ui.stopwatch.NotificationButton
import non.finite.time.vortex.ui.stopwatch.SymbolsButton
import non.finite.time.vortex.ui.stopwatch.PrimaryControlSize
import non.finite.time.vortex.ui.stopwatch.SecondaryControlSize
import non.finite.time.vortex.ui.stopwatch.SecondaryIconSize
import non.finite.time.vortex.ui.stopwatch.rememberReachedCount
import non.finite.time.vortex.ui.theme.Motion

/**
 * Stage 9's page. **The ring is the goal ring with one goal, at the duration**: it fills as time runs
 * out rather than draining, because in this app a ring filling is progress towards a target, and a
 * draining one reads as progress lost. So reaching zero is a goal being reached, celebration included.
 *
 * At zero it holds at 0:00 — no overtime, which is what a stopwatch with a goal is for. The counter
 * underneath keeps running until reset; only what is drawn stops.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountdownScreen(
    viewModel: CountdownViewModel,
    /** What this run is set to do: its length, time added, and whether and how long it rings. */
    plan: CountdownPlan,
    onSetDuration: (Long) -> Unit,
    onSetRingUntilStopped: (Boolean) -> Unit,
    /** What it rings with, null for the default alarm sound, and choosing it. A stored per-timer setting. */
    sound: TimerSound?,
    onSetSound: (ringtone: String?, title: String?, artist: String?) -> Unit,
    /** The app the sound menu offers in one tap, shared with the alarms. App-wide. */
    soundSource: String?,
    onSetSoundSource: (String?) -> Unit,
    /** Its ongoing notification, under the app-wide switch. The alarm at zero comes either way. */
    notification: Boolean,
    onSetNotification: (Boolean) -> Unit,
    notificationsAllowed: Boolean,
    /** Stage 7: symbols while it runs. Pausing reveals, and so does reaching zero. */
    symbols: Boolean,
    onSetSymbols: (Boolean) -> Unit,
    keepAwake: Boolean,
    onSetKeepAwake: (Boolean) -> Unit,
    /** Choosing what the add-time button adds. */
    onSetAddStep: (Long) -> Unit,
    /** The last step made on the picker, and making one: it is then used and remembered. */
    customAddStepMs: Long?,
    onSetCustomAddStep: (Long) -> Unit,
    onAddTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val duration = plan.targetMs
    val addStepMs = plan.addStepMs
    val ringUntilStopped = plan.ringsUntilStopped
    // What the digits count down from, rolling to a new target rather than jumping to it: time added,
    // a new length, a reset dropping what was added. A State rather than a value, so only the clock's
    // per-frame leaf reads it and this page does not recompose for the roll.
    val rolling = animateFloatAsState(
        targetValue = duration.toFloat(),
        animationSpec = tween(RollMs, easing = FastOutSlowInEasing),
        label = "countdownTarget",
    )
    // The ring's one goal, at zero.
    val goal = remember(duration) { Goals.of(duration) }
    // Zero, and the instant the ringing gives up, if it does. Only counted, never drawn: given to the
    // ring, the second had it start filling again towards the give-up as if it were a goal.
    val instants = remember(plan) { plan.instants }
    // Recomposes once at each, rather than per frame: the read is in its producer.
    val reached = rememberReachedCount(instants, state, viewModel.timeSource).value
    val finished = reached > 0
    val givenUp = reached > 1
    val idle = state.isIdle
    val obscured = symbols && state.isRunning && !finished

    KeepScreenOn(hold = keepAwake && state.isRunning)

    val back = rememberBackStrips()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    // The same sheet, picking the custom add-time step instead of the length.
    var pickingStep by rememberSaveable { mutableStateOf(false) }

    // Finished, the one thing left to do is put it back, so play and the clock both reset.
    val onPrimary = { if (finished) viewModel.onReset() else viewModel.onToggle() }
    val onPick = {
        pickingStep = false
        showPicker = true
    }

    // Clamped, so the ring is never handed time past the target and the digits never go below zero.
    val read = remember(duration) {
        { s: StopwatchState, now: Long -> s.elapsedMsAt(now).coerceAtMost(duration) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            TimerLayout(
                panelVisible = false,
                panelSide = PanelSide.Start,
                cornerReserve = back.reserve,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                clock = {
                    ElapsedDisplay(
                        state = state,
                        timeSource = viewModel.timeSource,
                        obscured = obscured,
                        onToggle = onPrimary,
                        clickLabel = stringResource(
                            when {
                                finished -> R.string.action_reset
                                state.isRunning -> R.string.action_pause
                                else -> R.string.action_start
                            },
                        ),
                        read = read,
                        // Exact once settled: a float carries a long countdown's milliseconds only roughly.
                        display = { elapsed ->
                            val from = if (abs(rolling.value - duration) < 1f) duration else rolling.value.toLong()
                            (from - elapsed).coerceAtLeast(0L)
                        },
                        goals = goal,
                        // None: the ring already says how far along it is, and the digits what is left.
                        subtitle = "",
                        onLongClick = if (idle) onPick else null,
                        // Only when it is also ringing in the shade: the ring is the alarm's twin.
                        ringing = finished && ringUntilStopped && !givenUp,
                    )
                },
                panel = {},
                controls = {
                    Spacer(Modifier.height(24.dp))
                    CountdownControls(
                        isRunning = state.isRunning,
                        finished = finished,
                        idle = idle,
                        addStepMs = addStepMs,
                        onAddTime = onAddTime,
                        onPrimary = onPrimary,
                        onPick = onPick,
                        onReset = viewModel::onReset,
                    )
                    Spacer(Modifier.height(32.dp))
                },
            )

            val step = AddTimeStep(
                stepMs = addStepMs,
                onSet = onSetAddStep,
                custom = customAddStepMs,
                onMakeCustom = {
                    pickingStep = true
                    showPicker = true
                },
            )
            CompositionLocalProvider(LocalAddTimeStep provides step) {
                TimerCorner(
                    back = {
                        if (notificationsAllowed) {
                            NotificationButton(enabled = notification, onClick = { onSetNotification(!notification) })
                        }
                        RingButton(ring = ringUntilStopped, onClick = { onSetRingUntilStopped(!ringUntilStopped) })
                        SoundButton(
                            ringtone = sound?.ringtone,
                            title = sound?.title,
                            artist = sound?.artist,
                            soundSource = soundSource,
                            onPicked = onSetSound,
                            onSetSoundSource = onSetSoundSource,
                            back = back,
                            enabled = ringUntilStopped,
                        )
                        back.ColourTile()
                        back.NameTile()
                    },
                    strips = back,
                    onBackClosed = back::close,
                ) {
                    KeepAwakeButton(keepAwake = keepAwake, onClick = { onSetKeepAwake(!keepAwake) })
                    SymbolsButton(symbols = symbols, onClick = { onSetSymbols(!symbols) })
                    // Last, against the edge, as the stopwatch's goals are: the one that unrolls.
                    back.AddTimeTile()
                }
            }

            // The goal picker's sheet, closed the way StopwatchScreen's is: hide, then stop composing.
            if (showPicker) {
                val sheetState = rememberPickerSheetState()
                val scope = rememberCoroutineScope()
                val close = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showPicker = false }
                    Unit
                }
                ModalBottomSheet(
                    onDismissRequest = { showPicker = false },
                    sheetState = sheetState,
                ) {
                    val start = if (pickingStep) customAddStepMs ?: addStepMs else plan.lengthMs
                    GoalPicker(
                        onDismiss = close,
                        onConfirm = { picked ->
                            if (pickingStep) onSetCustomAddStep(picked) else onSetDuration(picked)
                            close()
                        },
                        initialHours = (start / 3_600_000L).toInt().coerceAtMost(23),
                        initialMinutes = (start / 60_000L % 60L).toInt(),
                        initialSeconds = (start / 1_000L % 60L).toInt(),
                        title = stringResource(
                            if (pickingStep) R.string.countdown_custom_step_title else R.string.countdown_picker_title,
                        ),
                        withHours = !pickingStep,
                    )
                }
            }
        }
    }
}

/** Ring until stopped, or alert once. In the corner's toggle language: filled while on. */
@Composable
private fun RingButton(ring: Boolean, onClick: () -> Unit) {
    ToggleTile(
        label = stringResource(if (ring) R.string.countdown_alert_once else R.string.countdown_ring_until_stopped),
        checked = ring,
        onClick = onClick,
    ) {
        Icon(
            imageVector = Icons.Filled.Alarm,
            contentDescription = stringResource(
                if (ring) R.string.countdown_alert_once_description else R.string.countdown_ring_until_stopped,
            ),
        )
    }
}

/**
 * The stopwatch's three slots, so play sits where it does on every page. The left one adds time,
 * greyed out while idle since there is no run to add to; the amount is chosen on the corner's back.
 * The right one sets the time while idle and resets once started.
 */
@Composable
private fun CountdownControls(
    isRunning: Boolean,
    finished: Boolean,
    idle: Boolean,
    addStepMs: Long,
    onAddTime: () -> Unit,
    onPrimary: () -> Unit,
    onPick: () -> Unit,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val step = formatAddStep(addStepMs)
        val addLabel = stringResource(R.string.countdown_add, step.removePrefix("+"))
        FilledTonalButton(
            onClick = onAddTime,
            enabled = !idle,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .size(SecondaryControlSize)
                .semantics { contentDescription = addLabel },
        ) {
            // Swaps in place when the amount changes, as the right slot's glyph does.
            AnimatedContent(
                targetState = step,
                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                label = "addStep",
            ) { Text(it, style = MaterialTheme.typography.titleMedium) }
        }

        FloatingActionButton(
            onClick = onPrimary,
            shape = CircleShape,
            modifier = Modifier.size(PrimaryControlSize),
        ) {
            Icon(
                imageVector = when {
                    finished -> Icons.Filled.Stop
                    isRunning -> Icons.Filled.Pause
                    else -> Icons.Filled.PlayArrow
                },
                contentDescription = stringResource(
                    when {
                        finished -> R.string.action_reset
                        isRunning -> R.string.action_pause
                        else -> R.string.action_start
                    },
                ),
                modifier = Modifier.size(32.dp),
            )
        }

        FilledTonalIconButton(
            onClick = if (idle) onPick else onReset,
            modifier = Modifier.size(SecondaryControlSize),
        ) {
            AnimatedContent(
                targetState = idle,
                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                label = "pickResetIcon",
            ) { picking ->
                Icon(
                    imageVector = if (picking) Icons.Filled.Edit else Icons.Filled.Refresh,
                    contentDescription = stringResource(if (picking) R.string.countdown_set_time else R.string.action_reset),
                    modifier = Modifier.size(SecondaryIconSize),
                )
            }
        }
    }
}

// As long as the layout moves, so the digits and the ring settle together.
private const val RollMs = Motion.LayoutMs
