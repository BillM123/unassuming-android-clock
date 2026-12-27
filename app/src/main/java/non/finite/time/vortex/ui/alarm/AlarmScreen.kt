package non.finite.time.vortex.ui.alarm

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.collectAsState
import non.finite.time.vortex.data.AlarmPhotos
import androidx.compose.foundation.layout.width
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import non.finite.time.vortex.ui.colour.LocalTimerColour
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import non.finite.time.vortex.ui.layout.BoxWithAnswer // [perf]
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import android.content.res.Resources
import non.finite.time.vortex.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.DefaultAlarmNoticeMs
import non.finite.time.vortex.core.model.ShortAlarmNoticeMs
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.core.model.nextRingWallMs
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.back.rememberBackStrips
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerCorner
import non.finite.time.vortex.ui.layout.TileLabel
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.layout.LocalPageShown
import non.finite.time.vortex.ui.layout.cornerBadge
import non.finite.time.vortex.core.model.alarmSetOf
import non.finite.time.vortex.core.model.clamped
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import non.finite.time.vortex.ui.sound.SoundButton
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.overview.FlyingDigits
import non.finite.time.vortex.ui.stopwatch.ClockTextWidthFraction
import non.finite.time.vortex.ui.stopwatch.ControlGap
import non.finite.time.vortex.ui.stopwatch.GoalPicker
import non.finite.time.vortex.ui.stopwatch.rememberPickerSheetState
import non.finite.time.vortex.ui.stopwatch.MonospaceAdvance
import non.finite.time.vortex.ui.stopwatch.PrimaryControlSize
import non.finite.time.vortex.ui.stopwatch.SecondaryControlSize
import non.finite.time.vortex.ui.stopwatch.SecondaryIconSize
import non.finite.time.vortex.ui.stopwatch.SubtitleDropFraction
import non.finite.time.vortex.ui.clock.MarkerScale
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * One alarm (PLAN §18.4.D): its time where every page's clock is, how long until it rings under it,
 * and the days it repeats on. Tapping the time sets it. With no alarm yet, the same face with nothing
 * in it, and the primary button makes one.
 */
@Composable
fun AlarmScreen(
    alarm: Alarm?,
    timeSource: TimeSource,
    onSetTime: (hour: Int, minute: Int) -> Unit,
    onSetDays: (Set<DayOfWeek>) -> Unit,
    onSetOn: (Boolean) -> Unit,
    onAdd: (hour: Int, minute: Int) -> Unit,
    onSetVibrate: (Boolean) -> Unit,
    onSetNotice: (Long) -> Unit,
    /** A sound's URI, or null for the default alarm sound, with its title and artist as read now. */
    onSetRingtone: (ringtone: String?, title: String?, artist: String?) -> Unit,
    /** The app starred for fetching sounds in one tap, app-wide; null for none. */
    soundSource: String?,
    onSetSoundSource: (String?) -> Unit,
    /** The other alarms, for those sharing this one's time (PLAN §21). */
    setSource: AlarmSetSource,
    /** Another of this one, in a group with it (PLAN §22); null where alarms have no list. */
    onDuplicate: (() -> Unit)? = null,
    /**
     * As pages, Duplicate slides to "the other": this page leaving and itself arriving, the two being
     * the same, and the copy is made once it has landed — out of view, before this one. Drawn only, so
     * the slide never waits on the copy's page or on everything else catching up with a new alarm.
     */
    slidesOnDuplicate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val back = rememberBackStrips()
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(false) }
    // Duplicate's slide (PLAN §22): 1 at rest. Read only while drawing, so it recomposes nothing.
    val duplicateSlide = remember { Animatable(1f) }
    val slideScope = rememberCoroutineScope()
    val slideLayer = rememberGraphicsLayer()
    val duplicateSlideModifier = Modifier.drawWithContent {
        val t = duplicateSlide.value
        if (t >= 1f) {
            drawContent()
            return@drawWithContent
        }
        slideLayer.record { this@drawWithContent.drawContent() }
        translate(left = -t * size.width) { drawLayer(slideLayer) }
        translate(left = (1f - t) * size.width) { drawLayer(slideLayer) }
    }
    val armed = rememberArmed(alarm, timeSource)
    val photo = rememberAlarmPhoto(alarm?.id)

    val set = remember(alarm, setSource.alarms, armed.now) {
        alarm?.let { alarmSetOf(it, setSource.alarms, armed.now, ZoneId.systemDefault()) }
    }
    val setOpen = rememberSaveable { mutableStateOf(false) }
    val canOpen = (set?.members?.size ?: 0) > 1
    val pageShown = LocalPageShown.current
    LaunchedEffect(canOpen, pageShown) { if (!canOpen || !pageShown) setOpen.value = false }
    BackHandler(enabled = setOpen.value && pageShown) { setOpen.value = false }
    // What decides whether you wake, where the set disagrees on it: said by a badge, not merged away.
    val inSet = set?.members?.mapNotNull { id -> setSource.alarms.firstOrNull { it.id == id } }.orEmpty()
    fun differs(of: (Alarm) -> Any?) = inSet.size > 1 && inSet.map(of).distinct().size > 1
    val vibrateDiffers = differs { it.vibrate }
    val noticeDiffers = differs { it.noticeMs }
    val mathDiffers = setSource.annoyingAlarms && differs { a -> a.math.takeIf { it.on }?.clamped() }
    // Where the set row is, so a tap anywhere else that nothing took puts the chips away.
    val setRowBounds = remember { mutableStateOf<Rect?>(null) }
    val pageOrigin = remember { mutableStateOf(Offset.Zero) }

    Scaffold(
        modifier = modifier.fillMaxSize().then(duplicateSlideModifier),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onGloballyPositioned { pageOrigin.value = it.positionInRoot() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!setOpen.value || setRowBounds.value?.contains(down.position + pageOrigin.value) == true) return@awaitEachGesture
                        // In the main pass and consumed: the dock reads the same lift after the page,
                        // and one tap closes one thing, the set before the dock.
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                            if (!change.pressed) {
                                setOpen.value = false
                                change.consume()
                                break
                            }
                        }
                    }
                },
        ) {
            TimerLayout(
                panelVisible = false,
                panelSide = PanelSide.Start,
                cornerReserve = back.reserve,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                clock = {
                    AlarmFace(
                        alarm = alarm,
                        armed = armed.ringAt != null,
                        untilMs = armed.ringAt?.let { it - armed.now },
                        pick = set?.winner?.takeIf { armed.ringAt != null && set.members.size > 1 }
                            ?.let { if (it == alarm?.id) SetPick.SELECTED else SetPick.SKIPPED },
                        onPick = { picking = true },
                        onSetDays = onSetDays,
                        setRow = {
                            AnimatedVisibility(
                                visible = alarm != null && set != null && (canOpen || set.elsewhere.isNotEmpty()),
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                if (alarm != null && set != null) {
                                    AlarmSetRow(
                                        alarm = alarm,
                                        set = set,
                                        source = setSource,
                                        open = setOpen.value,
                                        onOpenChange = { setOpen.value = it },
                                        modifier = Modifier
                                            .padding(top = 12.dp)
                                            .onGloballyPositioned { setRowBounds.value = it.boundsInRoot() },
                                    )
                                }
                            }
                        },
                    )
                },
                panel = {},
                controls = {
                    Spacer(Modifier.height(24.dp))
                    AlarmControls(
                        exists = alarm != null,
                        armed = armed.ringAt != null,
                        canDuplicate = onDuplicate != null,
                        onPrimary = { if (alarm == null) picking = true else onSetOn(armed.ringAt == null) },
                        onPick = { picking = true },
                        onDuplicate = {
                            if (!slidesOnDuplicate) {
                                onDuplicate?.invoke()
                            } else if (!duplicateSlide.isRunning) {
                                slideScope.launch {
                                    duplicateSlide.snapTo(0f)
                                    duplicateSlide.animateTo(1f, Motion.move())
                                    onDuplicate?.invoke()
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(32.dp))
                },
            )

            CompositionLocalProvider(LocalTimerColour provides LocalTimerColour.current?.withPhoto(photo?.seed)) {
                TimerCorner(
                    back = if (alarm == null) null else {
                        {
                            VibrateButton(vibrate = alarm.vibrate, badge = vibrateDiffers, onClick = { onSetVibrate(!alarm.vibrate) })
                            NoticeButton(noticeMs = alarm.noticeMs, badge = noticeDiffers, onSet = onSetNotice)
                            SoundButton(
                                ringtone = alarm.ringtone,
                                title = alarm.ringtoneTitle,
                                artist = alarm.ringtoneArtist,
                                soundSource = soundSource,
                                onPicked = onSetRingtone,
                                onSetSoundSource = onSetSoundSource,
                                back = back,
                            )
                            back.ColourTile()
                            back.NameTile()
                        }
                    },
                    strips = back,
                    onBackClosed = back::close,
                    backBadge = vibrateDiffers || noticeDiffers,
                    toggles = {
                        if (alarm != null) PreviewTile(badge = mathDiffers, onClick = { RingPreviewActivity.open(context, alarm.id) })
                    },
                )
            }

            if (picking) {
                AlarmTimeSheet(
                    timeSource = timeSource,
                    initialHour = alarm?.hour ?: NewAlarmHour,
                    initialMinute = alarm?.minute ?: 0,
                    days = alarm?.days.orEmpty(),
                    onClosed = { picking = false },
                    onSet = { hour, minute -> if (alarm == null) onAdd(hour, minute) else onSetTime(hour, minute) },
                )
            }
        }
    }
}

/**
 * The wheel, in a sheet, setting a time of day. Also the overview's way to make an alarm: an alarm is
 * made with its time, never as a placeholder to be set afterwards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmTimeSheet(
    onClosed: () -> Unit,
    onSet: (hour: Int, minute: Int) -> Unit,
    timeSource: TimeSource,
    initialHour: Int = NewAlarmHour,
    initialMinute: Int = 0,
    /** The alarm's days, so "rings in" counts to the next one; none for a new alarm, which rings once. */
    days: Set<DayOfWeek> = emptySet(),
) {
    // Closed as the countdown's sheet is: hide, then stop composing.
    val sheetState = rememberPickerSheetState()
    val scope = rememberCoroutineScope()
    // On the minute's turn too, not only as the wheels move: 7:30 is a minute nearer every minute.
    val now by produceState(timeSource.wallClockMs()) {
        while (true) {
            delay(60_000L - timeSource.wallClockMs() % 60_000L)
            value = timeSource.wallClockMs()
        }
    }
    val close = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onClosed() }
        Unit
    }
    val resources = LocalResources.current
    ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheetState) {
        GoalPicker(
            onDismiss = close,
            onConfirm = { picked ->
                onSet((picked / 3_600_000L).toInt(), (picked / 60_000L % 60L).toInt())
                close()
            },
            initialHours = initialHour,
            initialMinutes = initialMinute,
            confirmLabel = stringResource(R.string.action_set),
            title = stringResource(R.string.alarm_picker_title),
            timeOfDay = true,
            // As the alarm will work it out once set: setting a time counts from now.
            subtitle = { picked ->
                val hour = (picked / 3_600_000L).toInt()
                val minute = (picked / 60_000L % 60L).toInt()
                val at = Alarm(NoAlarm, hour, minute, days, setAtWallMs = now).nextRingWallMs(now, ZoneId.systemDefault())
                at?.let { resources.getString(R.string.alarm_rings_until, resources.untilText(it - now)) }.orEmpty()
            },
        )
    }
}

/** The ring screen, brought down over the page. An action rather than a toggle, so never filled. */
@Composable
private fun PreviewTile(badge: Boolean, onClick: () -> Unit) {
    TileLabel(stringResource(R.string.alarm_preview), Modifier.cornerBadge(badge)) {
        FilledTonalIconButton(onClick = onClick) {
            Icon(imageVector = Icons.Filled.Preview, contentDescription = stringResource(R.string.alarm_preview_description))
        }
    }
}

/** Shaking with the sound, or the sound alone. In the corner's toggle language: filled while on. */
@Composable
private fun VibrateButton(vibrate: Boolean, badge: Boolean, onClick: () -> Unit) {
    ToggleTile(
        label = stringResource(if (vibrate) R.string.alarm_vibrate_off else R.string.alarm_vibrate_on),
        checked = vibrate,
        onClick = onClick,
        modifier = Modifier.cornerBadge(badge),
    ) {
        Icon(
            imageVector = Icons.Filled.Vibration,
            contentDescription = stringResource(if (vibrate) R.string.alarm_vibrate_off_description else R.string.alarm_vibrate_on_description),
        )
    }
}

/**
 * How long before the ring the next-alarm notice shows: a day (filled, the default) or two hours. Its
 * length written out rather than an icon, since the two choices are lengths and not on and off.
 */
@Composable
private fun NoticeButton(noticeMs: Long, badge: Boolean, onSet: (Long) -> Unit) {
    val day = noticeMs >= DefaultAlarmNoticeMs
    val description = stringResource(if (day) R.string.alarm_notice_day_description else R.string.alarm_notice_short_description)
    ToggleTile(
        label = stringResource(if (day) R.string.alarm_notice_to_short else R.string.alarm_notice_to_day),
        checked = day,
        onClick = { onSet(if (day) ShortAlarmNoticeMs else DefaultAlarmNoticeMs) },
        modifier = Modifier.cornerBadge(badge),
    ) {
        Text(
            text = stringResource(if (day) R.string.alarm_notice_day else R.string.alarm_notice_short),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { contentDescription = description },
        )
    }
}

/** What a new alarm's wheel opens at. */
private const val NewAlarmHour = 7

/**
 * The alarms' page, and their overview row, while there are none. No registry row, so the default
 * scheme and no name, as the egg's page.
 */
internal val NoAlarm = TimerId("no-alarm")

internal class Armed(val now: Long, val ringAt: Long?)

/**
 * The next ring, worked out again on every minute's turn: that is when "in 15 min" becomes "in 14", and
 * when a one-time alarm whose minute has come is spent. Wall time, as the alarm is.
 */
@Composable
internal fun rememberArmed(alarm: Alarm?, timeSource: TimeSource): Armed {
    fun read(now: Long) = Armed(now, alarm?.nextRingWallMs(now, ZoneId.systemDefault()))
    // Worked out in the frame the alarm changes, the first included, not by the loop a frame on: an alarm
    // that is on would arrive dimmed and brighten, and one just switched off flashed bright on its way.
    val state = remember(alarm) { mutableStateOf(read(timeSource.wallClockMs())) }
    LaunchedEffect(state) {
        while (true) {
            val now = timeSource.wallClockMs()
            state.value = read(now)
            delay(60_000L - now % 60_000L)
        }
    }
    return state.value
}

@Composable
private fun AlarmFace(
    alarm: Alarm?,
    armed: Boolean,
    untilMs: Long?,
    pick: SetPick?,
    onPick: () -> Unit,
    onSetDays: (Set<DayOfWeek>) -> Unit,
    setRow: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val twentyFour = DateFormat.is24HourFormat(context)
    // Off, the time steps back rather than going: it is still the alarm's. Skipped (§21), a little.
    val alpha by animateFloatAsState(
        when {
            !armed -> OffAlpha
            pick == SetPick.SKIPPED -> SkippedAlpha
            else -> 1f
        },
        label = "alarmDim",
    )

    BoxWithAnswer(
        ask = { minOf(maxWidth, maxHeight) },
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) { diameter ->
        // The clock page's reference, so the alarm's digits are the size every page's are.
        val referenceLength = ClockReferenceChars + if (twentyFour) 0f else MarkerChars * MarkerScale
        val fontSize = with(LocalDensity.current) {
            (diameter * ClockTextWidthFraction / (referenceLength * MonospaceAdvance)).toSp()
        }

        val (head, marker) = alarmTimeText(alarm, twentyFour, locale)
        val digits = @Composable {
            FlyingDigits(
                head = head,
                tail = "",
                fontSize = fontSize,
                tailShown = false,
                marker = marker,
                markerScale = MarkerScale,
                alpha = { alpha },
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(if (alarm == null) R.string.overview_make_alarm else R.string.alarm_change_time),
                        onClick = onPick,
                    ),
            )
        }
        val subtitle = @Composable { AlarmSubtitle(alarm, untilMs, pick, onSetDays) }
        val drop = with(LocalDensity.current) { fontSize.toPx() * SubtitleDropFraction }
        // One layout for the three, so each is placed knowing the others: the time centred, the
        // subtitle where it always sat under it, the set row below that. A stack taller than the room
        // left under the time — landscape — moves up as one until it fits, the time with it.
        Layout(contents = listOf(digits, subtitle, setRow), modifier = Modifier.fillMaxSize()) { (digitsM, subtitleM, rowM), constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val time = digitsM.map { it.measure(loose) }
            val sub = subtitleM.map { it.measure(loose) }
            val row = rowM.map { it.measure(loose) }
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val timeHeight = time.maxOfOrNull { it.height } ?: 0
            val subHeight = sub.maxOfOrNull { it.height } ?: 0
            val timeTop = (height - timeHeight) / 2
            val subTop = ((height - subHeight) / 2 + drop).toInt()
            val rowTop = subTop + subHeight
            val bottom = rowTop + (row.maxOfOrNull { it.height } ?: 0)
            val lift = (bottom - height).coerceIn(0, timeTop.coerceAtLeast(0))
            layout(width, height) {
                time.forEach { it.place((width - it.width) / 2, timeTop - lift) }
                sub.forEach { it.place((width - it.width) / 2, subTop - lift) }
                row.forEach { it.place((width - it.width) / 2, rowTop - lift) }
            }
        }
    }
}

/** "In 9 h" or why there is no ring, over the days the alarm repeats on. */
/** What a chosen winner (PLAN §21) makes of this alarm's next ring: this one rings, or another does. */
internal enum class SetPick { SELECTED, SKIPPED }

@Composable
private fun AlarmSubtitle(alarm: Alarm?, untilMs: Long?, pick: SetPick?, onSetDays: (Set<DayOfWeek>) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 28.dp),
    ) {
        // A skipped ring steps back less than an alarm that is off: it is on, only not this time.
        val timeAlpha = animateFloatAsState(if (pick == SetPick.SKIPPED) SkippedAlpha else 1f, label = "alarmSkipped")
        Row(verticalAlignment = Alignment.CenterVertically) {
            // In a group (PLAN §22), said before anything else: this one moves with others. Not a button.
            val linked = stringResource(R.string.alarm_group_mark)
            AnimatedVisibility(
                visible = alarm?.group != null,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                HookedLoops(
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(width = 22.dp, height = 22.dp)
                        .semantics { contentDescription = linked },
                )
            }
            // The word rises in as the time does, and its width opens up rather than shoving the time.
            AnimatedContent(
                targetState = pick,
                transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() using SizeTransform(clip = false) },
                contentAlignment = Alignment.CenterEnd,
                label = "alarmPick",
            ) { shown ->
                if (shown != null) {
                    Text(
                        text = stringResource(if (shown == SetPick.SELECTED) R.string.alarm_set_selected else R.string.alarm_set_skipped) + " · ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            // Rises into place when it changes, as the clock's date does at midnight.
            AnimatedContent(
                targetState = when {
                    alarm == null -> stringResource(R.string.alarm_none_yet)
                    untilMs == null -> stringResource(R.string.alarm_off)
                    else -> formatUntil(untilMs)
                },
                // Its width moves too, so the mark before it (PLAN §22) slides along rather than waiting
                // for the swap to end and jumping.
                transitionSpec = {
                    (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() using
                        SizeTransform(clip = false) { _, _ -> Motion.move() }
                },
                // Centred while the two differ in width, or the shorter sat at the left until the swap
                // ended and then jumped across.
                contentAlignment = Alignment.TopCenter,
                label = "alarmUntil",
                modifier = Modifier.graphicsLayer { alpha = timeAlpha.value },
            ) { shown ->
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                )
            }
        }
        AnimatedVisibility(visible = alarm != null, enter = fadeIn(), exit = fadeOut()) {
            DaysRow(
                days = alarm?.days.orEmpty(),
                onSetDays = onSetDays,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/**
 * Seven round toggles from the week's first day in this locale, filled while the alarm repeats on it.
 * None filled is "once".
 */
@Composable
private fun DaysRow(days: Set<DayOfWeek>, onSetDays: (Set<DayOfWeek>) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalLocale.current.platformLocale
    val first = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        for (offset in 0L until 7L) {
            val day = first.plus(offset)
            val on = day in days
            // surfaceVariant rather than a surface container, which pure black flattens away.
            val container by animateColorAsState(
                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                label = "dayFill",
            )
            val content by animateColorAsState(
                if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "dayText",
            )
            val name = day.getDisplayName(TextStyle.FULL, locale)
            val state = stringResource(if (on) R.string.alarm_day_repeats else R.string.alarm_day_once)
            Surface(
                onClick = { onSetDays(if (on) days - day else days + day) },
                shape = CircleShape,
                color = container,
                contentColor = content,
                modifier = Modifier
                    .size(DaySize)
                    .semantics {
                        contentDescription = name
                        stateDescription = state
                        toggleableState = ToggleableState(on)
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(day.getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun AlarmControls(
    exists: Boolean,
    armed: Boolean,
    canDuplicate: Boolean,
    onPrimary: () -> Unit,
    onPick: () -> Unit,
    onDuplicate: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The countdown's three places, so the primary button sits where every page's does. Duplicate
        // takes the first (PLAN §22) only where alarms have a list, which is where a group is undone.
        Box(Modifier.size(SecondaryControlSize), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(visible = canDuplicate && exists, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                FilledTonalIconButton(onClick = onDuplicate, modifier = Modifier.size(SecondaryControlSize)) {
                    val label = stringResource(R.string.alarm_duplicate)
                    HookedLoops(
                        tint = LocalContentColor.current,
                        modifier = Modifier
                            .size(SecondaryIconSize)
                            .semantics { contentDescription = label },
                    )
                }
            }
        }

        val container by animateColorAsState(
            if (armed || !exists) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            label = "alarmOnFill",
        )
        FloatingActionButton(
            onClick = onPrimary,
            shape = CircleShape,
            containerColor = container,
            modifier = Modifier
                .size(PrimaryControlSize)
                .semantics { if (exists) role = Role.Switch },
        ) {
            AnimatedContent(
                targetState = when {
                    !exists -> Icons.Filled.AlarmAdd
                    armed -> Icons.Filled.Alarm
                    else -> Icons.Filled.AlarmOff
                },
                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                label = "alarmOnIcon",
            ) { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(
                        when {
                            !exists -> R.string.overview_make_alarm
                            armed -> R.string.alarm_turn_off
                            else -> R.string.alarm_turn_on
                        },
                    ),
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        FilledTonalIconButton(onClick = onPick, enabled = exists, modifier = Modifier.size(SecondaryControlSize)) {
            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.alarm_change_time), modifier = Modifier.size(SecondaryIconSize))
        }
    }
}

/** The time as the clock reads it, and its AM/PM marker under a 12-hour clock. Dashes for no alarm. */
internal fun alarmTimeText(alarm: Alarm?, twentyFour: Boolean, locale: Locale): Pair<String, String?> {
    if (alarm == null) return (if (twentyFour) "--:--" else "-:--") to null
    val time = LocalTime.of(alarm.hour, alarm.minute)
    // The clock page's patterns, so an alarm reads as the clock will when it rings.
    return if (twentyFour) {
        time.format(DateTimeFormatter.ofPattern("HH:mm", locale)) to null
    } else {
        time.format(DateTimeFormatter.ofPattern("h:mm", locale)) to time.format(DateTimeFormatter.ofPattern("a", locale))
    }
}

/** The days an alarm repeats on, as a row reads them: "Once", "Every day", or the days in week order. */
@Composable
internal fun daysLabel(days: Set<DayOfWeek>, locale: Locale): String {
    val first = WeekFields.of(locale).firstDayOfWeek
    return when (days.size) {
        0 -> stringResource(R.string.alarm_once)
        7 -> stringResource(R.string.alarm_every_day)
        else -> (0L until 7L).map { first.plus(it) }.filter { it in days }
            .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, locale) }
    }
}

/**
 * How far off a ring is, in the parts [untilText] words: rounded up to the minute, since the ring is on
 * the minute and now is not; under a minute it is its own, rather than rounding up to one. Past a day
 * the minutes are dropped. Apart from the words so the rounding is testable without resources.
 */
internal sealed interface Until {
    data object UnderAMinute : Until
    data class Minutes(val minutes: Int) : Until
    data class Hours(val hours: Int, val minutes: Int) : Until
    data class Days(val days: Int, val hours: Int) : Until
}

internal fun untilOf(ms: Long): Until {
    val minutes = ((ms + 59_999L) / 60_000L).toInt()
    val days = minutes / (24 * 60)
    val hours = minutes / 60 % 24
    val rest = minutes % 60
    return when {
        ms < 60_000L -> Until.UnderAMinute
        days > 0 -> Until.Days(days, hours)
        hours > 0 -> Until.Hours(hours, rest)
        else -> Until.Minutes(rest)
    }
}

/** "in 7 h 15 min". Not composable, for the wheel's subtitle, which is worked out outside composition. */
internal fun Resources.untilText(ms: Long): String = when (val until = untilOf(ms)) {
    Until.UnderAMinute -> getString(R.string.alarm_until_under_a_minute)
    is Until.Minutes -> getQuantityString(R.plurals.alarm_until_minutes, until.minutes, until.minutes)
    is Until.Hours ->
        if (until.minutes == 0) getString(R.string.alarm_until_hours, until.hours)
        else getString(R.string.alarm_until_hours_minutes, until.hours, until.minutes)
    is Until.Days ->
        if (until.hours == 0) getQuantityString(R.plurals.alarm_until_days, until.days, until.days)
        else getQuantityString(R.plurals.alarm_until_days_hours, until.days, until.days, until.hours)
}

@Composable
internal fun formatUntil(ms: Long): String = LocalResources.current.untilText(ms)

private const val ClockReferenceChars = 8 // the clock page's "00:00:00"
private const val MarkerChars = 3
private const val OffAlpha = 0.45f
private const val SkippedAlpha = 0.85f
private val DaySize = 36.dp

/** An alarm's own photo, small, for the background chip, and the colour it gives. */
internal class AlarmPhoto(val picture: ImageBitmap, val seed: Int?)

/** Opens the photo picker for a background; [onPicked] gets the photo and the background that asked. */
@Composable
internal fun rememberPhotoPicker(onPicked: (photo: Uri, background: String) -> Unit): (background: String) -> Unit {
    // Which background asked, kept across the picker in case the screen is made again.
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    // Any image rather than the photo picker's own request: only this one offers Browse, to other apps.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val background = photoFor
        if (uri != null && background != null) onPicked(uri, background)
        photoFor = null
    }
    return { background ->
        photoFor = background
        launcher.launch("image/*")
    }
}

/** [id]'s photo, loaded again whenever one is copied in; null while it has none. */
@Composable
internal fun rememberAlarmPhoto(id: TimerId?): AlarmPhoto? {
    val context = LocalContext.current
    val version by AlarmPhotos.version.collectAsState()
    val photo by produceState<AlarmPhoto?>(null, id, version) {
        value = id?.let { AlarmPhotos.load(context, it, PhotoChipSide) }
            ?.let { AlarmPhoto(it.asImageBitmap(), AlarmPhotos.seedOf(context, id)) }
    }
    return photo
}

// Plenty for a chip, and small enough for every alarm page the pager holds.
private const val PhotoChipSide = 256
