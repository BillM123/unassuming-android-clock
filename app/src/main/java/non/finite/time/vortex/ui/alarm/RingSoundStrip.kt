package non.finite.time.vortex.ui.alarm

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.colour.SwatchGap
import non.finite.time.vortex.ui.colour.SwatchSize
import non.finite.time.vortex.ui.colour.arrivingSpec
import non.finite.time.vortex.ui.colour.stripHeadroom
import non.finite.time.vortex.ui.colour.stripPadding
import non.finite.time.vortex.ui.layout.fadingEdges
import non.finite.time.vortex.ui.sound.AppIcon
import non.finite.time.vortex.ui.sound.SoundPicking
import non.finite.time.vortex.ui.sound.rememberSoundPicking

/** An alarm's sound and how to change it, as the sound tile on its page's back has it. */
class RingSoundChoice(
    /** The sound's URI, or null for the default alarm sound. */
    val ringtone: String?,
    val title: String?,
    val artist: String?,
    val soundSource: String?,
    val onPicked: (ringtone: String?, title: String?, artist: String?) -> Unit,
    val onSetSoundSource: (String?) -> Unit,
)

val LocalRingSound = compositionLocalOf<RingSoundChoice?> { null }

/**
 * The sound tile's menu laid out as a strip: what it rings with now, then the ways to change it. No
 * play button — the preview over it is already playing the sound, and plays a new one once picked.
 */
@Composable
internal fun AnimatedVisibilityScope.RingSoundStrip(modifier: Modifier = Modifier) {
    val choice = LocalRingSound.current ?: return
    val picking = rememberSoundPicking(choice.ringtone, choice.soundSource, choice.onPicked, choice.onSetSoundSource)
    picking.Drawer()

    val entries = soundEntries(choice, picking)
    val listState = rememberLazyListState()
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "soundsBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "soundsAfter")
    LazyRow(
        state = listState,
        modifier = modifier.stripHeadroom(vertical = false).fadingEdges({ beforeFade }, { afterFade }, vertical = false),
        horizontalArrangement = Arrangement.spacedBy(SwatchGap),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = stripPadding(vertical = false),
    ) {
        entries.forEachIndexed { index, entry ->
            val (enter, exit) = arrivingSpec(index, centre = 0, reach = entries.lastIndex, vertical = false, leftToRight = true)
            item(key = entry.key) { entry.Draw(Modifier.animateEnterExit(enter = enter, exit = exit)) }
        }
    }
}

private class SoundEntry(val key: String, val Draw: @Composable (Modifier) -> Unit)

@Composable
private fun soundEntries(choice: RingSoundChoice, picking: SoundPicking): List<SoundEntry> {
    val now = (if (choice.ringtone == null) picking.defaultName else choice.title) ?: stringResource(R.string.sound_untitled)
    val artist = choice.artist?.takeIf { choice.ringtone != null }
    val otherApps = stringResource(if (picking.starred == null) R.string.sound_from_an_app else R.string.sound_from_another_app)
    return listOfNotNull(
        // What it rings with now, filled as a chosen swatch is; not a button.
        SoundEntry("now") { modifier ->
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = modifier.height(SwatchSize)) {
                PillContent({ Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) }) {
                    Text(
                        text = if (artist == null) now else "$now · $artist",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        modifier = Modifier.widthIn(max = NowMaxWidth).basicMarquee(),
                    )
                }
            }
        },
        // Only while it has a sound of its own: on the default this would change nothing.
        choice.ringtone?.let {
            SoundEntry("default") { modifier ->
                SoundPill(stringResource(R.string.sound_use_default), picking.useDefault, modifier) {
                    Icon(Icons.Filled.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        },
        SoundEntry("system") { modifier ->
            SoundPill(stringResource(R.string.sound_system_picker), picking.pickSystem, modifier) {
                Icon(Icons.Filled.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        },
        picking.starred?.let { starred ->
            SoundEntry("starred") { modifier ->
                SoundPill(stringResource(R.string.sound_from_app, starred.label), { picking.pickFrom(starred) }, modifier) {
                    AppIcon(starred, size = 18.dp)
                }
            }
        },
        SoundEntry("apps") { modifier ->
            SoundPill(otherApps, picking.openDrawer, modifier) {
                Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        },
    )
}

@Composable
private fun SoundPill(label: String, onClick: () -> Unit, modifier: Modifier, icon: @Composable () -> Unit) {
    // surfaceVariant rather than a surface container, which pure black flattens away.
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.height(SwatchSize),
    ) {
        PillContent(icon) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
    }
}

@Composable
private fun PillContent(icon: @Composable () -> Unit, text: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 16.dp)) {
        icon()
        Spacer(Modifier.width(8.dp))
        text()
    }
}

/** A long title scrolls rather than pushing the ways to change it off the strip. */
private val NowMaxWidth = 160.dp
