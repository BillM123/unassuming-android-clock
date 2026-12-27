package non.finite.time.vortex.ui.sound

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.VolumeShaper
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import non.finite.time.vortex.R
import non.finite.time.vortex.data.AlarmSounds
import non.finite.time.vortex.ui.back.BackStripsState
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.layout.TileLabel
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget

/**
 * What a timer rings with, from a menu that opens from the tile, headed by what it rings with now.
 * **Alarm sounds** is the system's picker, opened at this [ringtone]; its "Default" is stored as no
 * sound of its own, so the timer follows the phone's default if that changes. **From** the starred
 * app is one tap; **from another app** opens a drawer of every app that can hand over audio, listed
 * by the app itself since Android's chooser on MIUI offered only the system picker, each with a star
 * to make it the one-tap app. What comes back is copied in and named then ([AlarmSounds]), so it
 * plays whatever happens to it and is shown without being read again.
 */
@Composable
internal fun SoundButton(
    /** The sound's URI, or null for the default alarm sound. */
    ringtone: String?,
    /** [ringtone]'s title and artist as read when it was picked; null if not read yet, or untitled. */
    title: String?,
    artist: String?,
    soundSource: String?,
    onPicked: (ringtone: String?, title: String?, artist: String?) -> Unit,
    onSetSoundSource: (String?) -> Unit,
    back: BackStripsState,
    /** Greyed out where the sound is not used: a countdown alerting once keeps its short sound. */
    enabled: Boolean = true,
) {
    var menu by remember { mutableStateOf(false) }
    val picking = rememberSoundPicking(ringtone, soundSource, onPicked, onSetSoundSource)
    // The back stays turned while any of it is out: it took this tile with it when it turned over,
    // closing the menu or drawer under the finger, and dropping a sound picked meanwhile.
    back.HoldWhile(menu || picking.busy)
    Box {
        TileLabel(text = stringResource(R.string.sound_choose)) {
            FilledTonalIconButton(onClick = { menu = true }, enabled = enabled) {
                Icon(Icons.Filled.MusicNote, contentDescription = stringResource(R.string.sound_choose_description))
            }
        }
        // The colour picker's card: its grey, from the scheme before pure black flattens it, and its
        // corners, with rows rounded inside it to match.
        val card = timerColorSchemeTarget(LocalTimerColour.current?.colour, pureBackground = false)
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = card.surfaceContainerHigh,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            val row = Modifier.clip(RoundedCornerShape(20.dp))
            val colours = MenuDefaults.itemColors(textColor = card.onSurface)
            // What it rings with now: the title scrolling when too long, the artist fainter under it.
            // **The name is the play button**: a tap plays it as the timer will, on the alarm volume,
            // another stops it, and closing the menu does too.
            val preview = rememberSoundPreview(ringtone, playing = menu)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .width(SoundMenuWidth)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClickLabel = stringResource(if (preview.playing) R.string.sound_stop else R.string.sound_play)) { preview.toggle() }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = if (preview.playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = card.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text(
                        text = (if (ringtone == null) picking.defaultName else title) ?: " ",
                        style = MaterialTheme.typography.titleSmall,
                        color = card.onSurface,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                    artist?.takeIf { ringtone != null }?.let { artist ->
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = card.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                    }
                }
            }
            // Only while it has a sound of its own: on the default this would change nothing.
            if (ringtone != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sound_use_default)) },
                    onClick = {
                        menu = false
                        picking.useDefault()
                    },
                    colors = colours,
                    modifier = row,
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sound_system_picker)) },
                onClick = {
                    menu = false
                    picking.pickSystem()
                },
                colors = colours,
                modifier = row,
            )
            // The starred app, a tap away, before the drawer of all of them.
            picking.starred?.let { starred ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sound_from_app, starred.label), maxLines = 1) },
                    leadingIcon = { AppIcon(starred) },
                    onClick = {
                        menu = false
                        picking.pickFrom(starred)
                    },
                    colors = colours,
                    modifier = row,
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(if (soundSource == null) R.string.sound_from_an_app else R.string.sound_from_another_app)) },
                onClick = {
                    menu = false
                    picking.openDrawer()
                },
                colors = colours,
                modifier = row,
            )
        }
    }
    picking.Drawer()
}

/**
 * The ways to pick a timer's sound, for whatever offers them — the sound tile's menu, the ring
 * preview's strip. [Drawer] has to be composed by the caller for [openDrawer] to show anything.
 */
internal class SoundPicking(
    /** Every app that can hand over a sound; null while still being gathered. */
    val apps: List<AlarmSounds.Source>?,
    /** The starred app, offered first. */
    val starred: AlarmSounds.Source?,
    /** The phone's default sound's name, while the timer rings with it. */
    val defaultName: String?,
    /** A picker or the drawer is out. */
    val busy: Boolean,
    val useDefault: () -> Unit,
    val pickSystem: () -> Unit,
    val pickFrom: (AlarmSounds.Source) -> Unit,
    val openDrawer: () -> Unit,
    private val drawer: @Composable () -> Unit,
) {
    @Composable
    fun Drawer() = drawer()
}

@Composable
internal fun rememberSoundPicking(
    ringtone: String?,
    soundSource: String?,
    onPicked: (ringtone: String?, title: String?, artist: String?) -> Unit,
    onSetSoundSource: (String?) -> Unit,
): SoundPicking {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var drawer by rememberSaveable { mutableStateOf(false) }
    // Another app asked and not answered yet: a picker can take as long as browsing a music library.
    var asking by rememberSaveable { mutableStateOf(false) }
    // Gathered as soon as the screen is, so the list is there by the time it is opened.
    val apps by produceState<List<AlarmSounds.Source>?>(null) { value = AlarmSounds.sources(context) }
    fun replace(next: String?) {
        scope.launch {
            // Named now, once. The default is the phone's to rename, so it is stored without one.
            val named = next?.let { AlarmSounds.describe(context, it) }
            onPicked(next, named?.title, named?.artist)
        }
    }
    val defaultName by produceState<String?>(null, ringtone) {
        if (ringtone == null) value = AlarmSounds.describe(context, null).title
    }
    val pickSound = rememberLauncherForActivityResult(PickAlarmSound) { picked ->
        asking = false
        picked ?: return@rememberLauncherForActivityResult
        val uri = picked.uri?.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }
            ?: return@rememberLauncherForActivityResult replace(null)
        // Copied too, while it can be read: MIUI's picker hands back its themes' sounds as links the
        // app is lent only for now, and one of those rang as the default. A copy that fails keeps the
        // link, which for the phone's own sounds is readable for good.
        scope.launch { replace(AlarmSounds.copyIn(context, uri, systemSound = true) ?: uri.toString()) }
    }
    val pickFromApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        asking = false
        val uri = result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK } ?: return@rememberLauncherForActivityResult
        // Copied before it is stored, so no timer is ever set to a sound it cannot read; one the app
        // was not let read says so, rather than ringing as the default later without a word.
        scope.launch {
            val copied = AlarmSounds.copyIn(context, uri)
            if (copied != null) replace(copied) else Toast.makeText(context, R.string.sound_unreadable, Toast.LENGTH_LONG).show()
        }
    }
    val pickFrom = { app: AlarmSounds.Source ->
        asking = true
        pickFromApp.launch(app.ask)
    }
    return SoundPicking(
        apps = apps,
        starred = apps?.firstOrNull { it.key == soundSource },
        defaultName = defaultName,
        busy = drawer || asking,
        useDefault = { replace(null) },
        pickSystem = {
            asking = true
            pickSound.launch(ringtone)
        },
        pickFrom = pickFrom,
        openDrawer = { drawer = true },
        drawer = {
            if (drawer) {
                SourceDrawer(
                    apps = apps,
                    starred = soundSource,
                    onStar = onSetSoundSource,
                    onPick = pickFrom,
                    onClosed = { drawer = false },
                )
            }
        },
    )
}

@Composable
internal fun AppIcon(app: AlarmSounds.Source, size: Dp = 24.dp) {
    val icon = remember(app) { app.icon.asImageBitmap() }
    Image(icon, contentDescription = null, modifier = Modifier.size(size))
}

/**
 * Every app that can hand over a sound, rising from the bottom over the page: a tap asks that app, and
 * a star makes it the one the menu offers in one tap. Starring another moves the star; tapping the
 * starred one's star again takes it away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceDrawer(
    apps: List<AlarmSounds.Source>?,
    starred: String?,
    onStar: (String?) -> Unit,
    onPick: (AlarmSounds.Source) -> Unit,
    onClosed: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheetState) {
        Column(modifier = Modifier.padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.sound_drawer_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            when {
                apps == null -> Unit
                apps.isEmpty() -> Text(
                    stringResource(R.string.sound_no_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                // No stretch past its ends: pulled up, the list stretched while the sheet sprang under
                // it, and the two together read as violent. The sheet's own spring is Material's.
                else -> LazyColumn(overscrollEffect = null) {
                    items(apps, key = { it.key }) { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    // Hidden first, then asked: the app opens over a page, not a sheet.
                                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                                        onClosed()
                                        onPick(app)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            AppIcon(app, size = 36.dp)
                            Text(
                                app.label,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                            )
                            val isStarred = app.key == starred
                            IconToggleButton(checked = isStarred, onCheckedChange = { onStar(if (isStarred) null else app.key) }) {
                                Icon(
                                    if (isStarred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = stringResource(
                                        if (isStarred) R.string.sound_unstar_app else R.string.sound_star_app,
                                        app.label,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What the picker gave back: [uri] null is the default sound. Null altogether is a cancel. */
private class PickedSound(val uri: Uri?)

private object PickAlarmSound : ActivityResultContract<String?, PickedSound?>() {
    override fun createIntent(context: Context, input: String?) =
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
            // No "Silent": an alarm that makes no sound is an alarm slept through.
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                input?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
            )

    override fun parseResult(resultCode: Int, intent: Intent?): PickedSound? {
        if (resultCode != Activity.RESULT_OK) return null
        @Suppress("DEPRECATION")
        return PickedSound(intent?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI))
    }
}

/** A sound being tried out from the menu: [playing] and a [toggle] that starts or stops it. */
private class SoundPreview(private val playingState: MutableState<Boolean>) {
    val playing: Boolean get() = playingState.value
    fun toggle() {
        playingState.value = !playingState.value
    }
}

/**
 * Plays [ringtone] (null: the default alarm sound) while asked to and while [playing] — the menu is
 * open. Let go when stopped, when the menu closes, or when the sound is changed under it.
 */
@Composable
private fun rememberSoundPreview(ringtone: String?, playing: Boolean): SoundPreview {
    val wanted = remember { mutableStateOf(false) }
    LaunchedEffect(playing) { if (!playing) wanted.value = false }
    PreviewSound(ringtone, on = wanted.value && playing, onStopped = { wanted.value = false })
    return remember(wanted) { SoundPreview(wanted) }
}

/**
 * Plays [ringtone] (null: the default alarm sound) while [on]. [onStopped]: it stopped by itself —
 * the focus taken, headphones out, or a sound that would not play. [fadeInMs]: it rises from silence
 * over that long, so a sound that starts loud can still be caught. [volume], 0 to 1, is read as it
 * changes, on top of the fade.
 *
 * **As music, not as an alarm**: on the media volume, through headphones when they are in, stopping
 * if they come out. The alarm stream sounds whatever the volume and through the speaker even with
 * headphones in — right for waking someone, wrong for trying a sound in a lecture or on a bus. What a
 * preview answers is which sound, not how loud the alarm will be.
 *
 * **And as media among media**: it takes the audio focus for a while, so music playing pauses and
 * takes up again when the preview lets go, and it stops when something else takes the focus from it.
 */
@Composable
internal fun PreviewSound(
    ringtone: String?,
    on: Boolean,
    onStopped: () -> Unit,
    fadeInMs: Long = 0L,
    volume: () -> Float = { 1f },
) {
    val context = LocalContext.current
    val stopped by rememberUpdatedState(onStopped)
    val loudness by rememberUpdatedState(volume)
    val playing = remember { mutableStateOf<MediaPlayer?>(null) }
    LaunchedEffect(playing.value) {
        val player = playing.value ?: return@LaunchedEffect
        snapshotFlow { loudness().coerceIn(0f, 1f) }.collect { runCatching { player.setVolume(it, it) } }
    }
    DisposableEffect(on, ringtone) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val audio = context.getSystemService(AudioManager::class.java)
        // Transient: what was playing pauses rather than stops, and takes up again when this lets go.
        // Losing it in any way — another app starting, a call — stops the preview.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) stopped() }
            .build()
        val granted = on && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (on && !granted) stopped()
        var fade: VolumeShaper? = null
        val player = if (granted) {
            runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(attributes)
                    setDataSource(context, ringtone?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                    isLooping = true
                    prepare()
                    // Held until disposed: a shaper let go of is closed, and takes its volume with it.
                    if (fadeInMs > 0) fade = createVolumeShaper(fadeIn(fadeInMs)).also { it.apply(VolumeShaper.Operation.PLAY) }
                    loudness().coerceIn(0f, 1f).let { setVolume(it, it) }
                    start()
                }
            }.getOrNull().also { if (it == null) stopped() }
        } else {
            null
        }
        playing.value = player
        // Headphones out: stopped, as music pauses, rather than carried on out of the speaker.
        val unplugged = player?.let {
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    stopped()
                }
            }.also { receiver ->
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }
        }
        onDispose {
            playing.value = null
            unplugged?.let { runCatching { context.unregisterReceiver(it) } }
            fade?.close()
            player?.run {
                runCatching { stop() }
                release()
            }
            // Handed back, so what was paused plays on.
            if (granted) audio.abandonAudioFocusRequest(focus)
        }
    }
}

/** From silence, slow at first: loudness is heard on a log scale, so a straight ramp sounds sudden. */
private fun fadeIn(durationMs: Long) = VolumeShaper.Configuration.Builder()
    .setDuration(durationMs)
    .setCurve(floatArrayOf(0f, 0.5f, 1f), floatArrayOf(0f, 0.25f, 1f))
    .setInterpolatorType(VolumeShaper.Configuration.INTERPOLATOR_TYPE_CUBIC)
    .build()

/** Fixed, so a long title scrolls rather than widening the menu. */
private val SoundMenuWidth = 220.dp
