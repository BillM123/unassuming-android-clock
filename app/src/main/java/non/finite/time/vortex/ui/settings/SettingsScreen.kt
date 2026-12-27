package non.finite.time.vortex.ui.settings

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.core.engine.flippedWeekStart
import non.finite.time.vortex.core.model.TimerKind
import non.finite.time.vortex.ui.dual.localeWeekStart
import java.time.format.TextStyle
import androidx.compose.ui.platform.LocalLocale
import non.finite.time.vortex.data.Settings
import non.finite.time.vortex.data.PhotoColours
import non.finite.time.vortex.ui.theme.StopwatchTheme

/**
 * Takes the whole [Settings] value and a setter per field rather than a ViewModel, so it stays a
 * pure function of its arguments — previewable, and indifferent to where the values are stored.
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onSetPureBackground: (Boolean) -> Unit,
    onSetNotificationEnabled: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** The pages in the dock's order. The tracker's row is the screen-tracking switch. */
    pages: List<PageRow> = emptyList(),
    onSetPageOn: (TimerKind, Boolean) -> Unit = { _, _ -> },
    onReorderPages: (List<TimerKind>) -> Unit = {},
    /** The pages' segments' tint, kept under pure black: see [PagesList]. */
    pageSegment: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    pageSegmentLifted: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    /** [s8i] Whether Usage access is granted. The system's, so it is passed in rather than stored. */
    usageAccess: Boolean = false,
    /** [s8i] Opens the system page that grants or withdraws it; the app cannot do either itself. */
    onOpenUsageAccess: () -> Unit = {},
    onSetManyTimers: (Boolean) -> Unit = {},
    onSetManyTimersDock: (Boolean) -> Unit = {},
    onSetSeveralAlarms: (Boolean) -> Unit = {},
    onSetSortAlarms: (Boolean) -> Unit = {},
    onSetRingFor: (Long) -> Unit = {},
    onSetAlarmRingFor: (Long) -> Unit = {},
    onSetSnooze: (Long) -> Unit = {},
    onSetRisingVolume: (Boolean) -> Unit = {},
    onSetPreviewMuted: (Boolean) -> Unit = {},
    onSetAnnoyingAlarms: (Boolean) -> Unit = {},
    onSetPhotoColours: (PhotoColours) -> Unit = {},
    onSetFinishTrack: (Boolean) -> Unit = {},
    onSetWeekFlipped: (Boolean) -> Unit = {},
    // [flip] Count a lit screen [s8b] and pop up on unlock [s8j] were here; they are the tracker's
    // own behaviour, so they moved to its corner's back side (PLAN §18.1). Usage access stays: it is
    // about what the app may read, granted once on a system page.
) {
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            // [s8k] Scrolls: screen tracking's rows outgrew a phone in landscape, and soon in portrait.
            // The header scrolls with them — one word and an arrow, not worth pinning.
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        ) {
            // [ui] A hand-rolled header rather than TopAppBar: this needs a back arrow and a word,
            // and nothing an app bar adds on top of that (scroll behaviour, actions, the elevated
            // container that pure black would flatten anyway) is wanted here.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(text = stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge)
            }

            // First, since it is what the dock shows.
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(text = stringResource(R.string.settings_pages_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.settings_pages_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PagesList(
                pages = pages,
                onSetOn = onSetPageOn,
                onReorder = onReorderPages,
                segment = pageSegment,
                segmentLifted = pageSegmentLifted,
            )

            // [s8i] The tracker's app-wide options, unfolding under the list that holds its switch.
            AnimatedVisibility(
                visible = settings.screenTracking,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    // A system permission rather than a stored setting: the switch reports the system's
                    // answer and hands the question to the system page, both ways (PLAN §16b.3).
                    SwitchRow(
                        title = stringResource(R.string.settings_usage_access_title),
                        description = stringResource(R.string.settings_usage_access_description),
                        checked = usageAccess,
                        onCheckedChange = { onOpenUsageAccess() },
                        modifier = Modifier.padding(start = 16.dp),
                    )
                    // Offers the other of Sunday and Monday than the region's own, whichever that is.
                    val locale = LocalLocale.current.platformLocale
                    val regions = remember(locale) { localeWeekStart() }
                    val other = flippedWeekStart(regions)
                    SwitchRow(
                        title = stringResource(
                            R.string.settings_week_start_title,
                            other.getDisplayName(TextStyle.FULL, locale),
                        ),
                        description = stringResource(
                            R.string.settings_week_start_description,
                            regions.getDisplayName(TextStyle.FULL, locale),
                        ),
                        checked = settings.screenWeekFlipped,
                        onCheckedChange = onSetWeekFlipped,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }

            SwitchRow(
                title = stringResource(R.string.settings_many_timers_title),
                description = stringResource(R.string.settings_many_timers_description),
                checked = settings.manyTimers,
                onCheckedChange = onSetManyTimers,
            )
            AnimatedVisibility(
                visible = settings.manyTimers,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                SwitchRow(
                    title = stringResource(R.string.settings_many_timers_dock_title),
                    description = stringResource(R.string.settings_many_timers_dock_description),
                    checked = settings.manyTimersDock,
                    onCheckedChange = onSetManyTimersDock,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
            // With many timers on, every alarm is in the list already: then this would change nothing.
            AnimatedVisibility(
                visible = !settings.manyTimers,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                SwitchRow(
                    title = stringResource(R.string.settings_several_alarms_title),
                    description = stringResource(R.string.settings_several_alarms_description),
                    checked = settings.severalAlarms,
                    onCheckedChange = onSetSeveralAlarms,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
            // Only where there is a list of alarms to sort.
            AnimatedVisibility(
                visible = settings.manyTimers || settings.severalAlarms,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                SwitchRow(
                    title = stringResource(R.string.settings_sort_alarms_title),
                    description = stringResource(R.string.settings_sort_alarms_description),
                    checked = settings.sortAlarms,
                    onCheckedChange = onSetSortAlarms,
                )
            }

            SwitchRow(
                title = stringResource(R.string.settings_pure_background_title),
                description = stringResource(R.string.settings_pure_background_description),
                checked = settings.pureBackground,
                onCheckedChange = onSetPureBackground,
            )

            // [flip2] The kill switch now (PLAN §18.1): each timer has its own toggle on its corner's
            // back, and this can only take them away. The tracker is outside it, and says so.
            SwitchRow(
                title = stringResource(R.string.settings_notifications_title),
                description = stringResource(R.string.settings_notifications_description),
                checked = settings.notificationEnabled,
                onCheckedChange = onSetNotificationEnabled,
            )

            ChoiceRow(
                title = stringResource(R.string.settings_countdown_ring_for_title),
                description = stringResource(R.string.settings_countdown_ring_for_description),
                choices = CountdownRingForChoices,
                selected = settings.ringForMs,
                onSelect = onSetRingFor,
            )

            // The alarms' own, apart from the countdown's: one meant to get someone out of bed can
            // reasonably want to go on longer than one minding the oven.
            Text(
                text = stringResource(R.string.settings_alarms_heading),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp),
            )
            ChoiceRow(
                title = stringResource(R.string.settings_alarm_ring_for_title),
                description = stringResource(R.string.settings_alarm_ring_for_description),
                choices = AlarmRingForChoices,
                selected = settings.alarmRingForMs,
                onSelect = onSetAlarmRingFor,
            )
            ChoiceRow(
                title = stringResource(R.string.settings_snooze_title),
                description = stringResource(R.string.settings_snooze_description),
                choices = SnoozeChoices,
                selected = settings.snoozeMs,
                onSelect = onSetSnooze,
            )
            SwitchRow(
                title = stringResource(R.string.settings_rising_volume_title),
                description = stringResource(R.string.settings_rising_volume_description),
                checked = settings.risingVolume,
                onCheckedChange = onSetRisingVolume,
            )
            SwitchRow(
                title = stringResource(R.string.settings_finish_track_title),
                description = stringResource(R.string.settings_finish_track_description),
                checked = settings.finishTrack,
                onCheckedChange = onSetFinishTrack,
            )
            SwitchRow(
                title = stringResource(R.string.settings_preview_muted_title),
                description = stringResource(R.string.settings_preview_muted_description),
                checked = settings.previewMuted,
                onCheckedChange = onSetPreviewMuted,
            )
            SwitchRow(
                title = stringResource(R.string.settings_annoying_alarms_title),
                description = stringResource(R.string.settings_annoying_alarms_description),
                checked = settings.annoyingAlarms,
                onCheckedChange = onSetAnnoyingAlarms,
            )
            OptionRow(
                title = stringResource(R.string.settings_photo_colours_title),
                description = stringResource(R.string.settings_photo_colours_description),
                choices = PhotoColours.entries,
                selected = settings.photoColours,
                onSelect = onSetPhotoColours,
            ) {
                stringResource(
                    when (it) {
                        PhotoColours.Always -> R.string.settings_photo_colours_always
                        PhotoColours.RingOnly -> R.string.settings_photo_colours_ring_only
                        PhotoColours.Never -> R.string.settings_photo_colours_never
                    },
                )
            }
        }
    }
}

/**
 * One of a handful of lengths. Side by side rather than a field: these are the answers anyone would
 * give, and one tap picks one.
 */
@Composable
private fun ChoiceRow(
    title: String,
    description: String,
    /** Lengths in milliseconds; 0 is never. */
    choices: List<Long>,
    selected: Long,
    onSelect: (Long) -> Unit,
) = OptionRow(title, description, choices, selected, onSelect) { ms ->
    if (ms == 0L) stringResource(R.string.settings_never)
    else stringResource(R.string.settings_minutes, (ms / 60_000L).toInt())
}

/** One of a few [choices], side by side, each named by [label]. */
@Composable
private fun <T> OptionRow(
    title: String,
    description: String,
    choices: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        // Material's connected button group: the chosen one rounds into a pill, the rest stay joined.
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            choices.forEachIndexed { index, choice ->
                ToggleButton(
                    checked = selected == choice,
                    onCheckedChange = { onSelect(choice) },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    // surfaceVariant rather than a surface container, which pure black flattens away.
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                ) {
                    Text(label(choice), maxLines = 1)
                }
            }
        }
    }
}

private val CountdownRingForChoices = listOf(60_000L, 5 * 60_000L, 10 * 60_000L, 0L)

private val AlarmRingForChoices = listOf(5 * 60_000L, 10 * 60_000L, 20 * 60_000L, 0L)

private val SnoozeChoices = listOf(5 * 60_000L, 10 * 60_000L, 15 * 60_000L, 20 * 60_000L)

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        // [ui] The whole row is the target, not just the switch — a 48dp toggle at the far edge of a
        // phone is a poor thing to have to hit. `toggleable` on the row rather than `clickable` is
        // what tells a screen reader this is one switch reading "Pure black background, on", instead
        // of a button and a switch that happen to sit together.
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.width(16.dp))

        // Null handler on purpose: the row above owns the gesture, and a switch with its own would
        // be a second, separately-focusable control for the same setting.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsPreview() {
    StopwatchTheme(dynamicColor = false) {
        SettingsScreen(
            settings = Settings(pureBackground = true),
            onSetPureBackground = {},
            onSetNotificationEnabled = {},
            onBack = {},
        )
    }
}
