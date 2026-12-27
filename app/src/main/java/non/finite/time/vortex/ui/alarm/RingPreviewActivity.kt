package non.finite.time.vortex.ui.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.launch
import non.finite.time.vortex.R
import non.finite.time.vortex.StopwatchApp
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.colour.TimerColour
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.sound.PreviewSound
import non.finite.time.vortex.alarm.AlarmRinging
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.core.model.clamped
import non.finite.time.vortex.data.AlarmSnapshot

/**
 * An alarm's ring screen as it will ring, over its page: down from above, where the ring screen lives,
 * and put away as a ring is stopped. Silent, and leaves the phone's brightness alone. No Snooze: this
 * grows into where the ring is customised, not a ring to answer.
 */
class RingPreviewActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(ExtraAlarm)?.let(::TimerId) ?: return finish()
        val container = (application as StopwatchApp).container

        setContent {
            val settings by container.settingsState.collectAsStateWithLifecycle()
            val loaded = settings ?: return@setContent
            val alarm = loaded.alarms.firstOrNull { it.id == id }
            LaunchedEffect(alarm == null) { if (alarm == null) finish() }
            if (alarm == null) return@setContent
            // As if it went off when the preview opened.
            val openedAt = rememberSaveable { container.timeSource.wallClockMs() }
            val scrub = remember { ScrubClock(container.timeSource, openedAt) }
            // As the setting was when it opened; a focus lost or headphones out stops it here alone.
            var sounding by rememberSaveable { mutableStateOf(!loaded.previewMuted) }
            val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            // Quieter the further the screen is pulled away; squared, as loudness is heard.
            var lifted by remember { mutableFloatStateOf(1f) }
            PreviewSound(
                ringtone = alarm.ringtone,
                on = sounding && started.isAtLeast(Lifecycle.State.STARTED),
                onStopped = { sounding = false },
                fadeInMs = FadeInMs,
                volume = { (1f - lifted).let { it * it } },
            )
            var customizing by rememberSaveable { mutableStateOf(false) }
            // Its sums only when asked to try them: a plain pull still leaves the preview.
            var trying by rememberSaveable { mutableStateOf(false) }
            var part by rememberSaveable { mutableStateOf(RingPart.Look) }
            val contents = AlarmSnapshot.contentsOf(loaded)
                .copy(entries = listOf(AlarmSnapshot.Entry(alarm, loaded.names[id], loaded.colours[id])))
            RingScene(
                shown = AlarmRinging.Ring.of(listOf(id), openedAt, contents)
                    .copy(coloursFromPhoto = loaded.photoColours.inPreview()),
                timeSource = container.timeSource,
                window = window,
                ownsBrightness = false,
                onStop = ::finish,
                arriving = true,
                backLifts = true,
                scrub = scrub,
                hint = R.string.ring_pull_to_exit_preview,
                onLifted = { lifted = it },
                math = alarm.math.clamped().takeIf { trying },
                openMath = trying,
                onMathDone = { trying = false },
                panel = { besideClock ->
                    val photo = rememberAlarmPhoto(id)
                    val pickPhoto = rememberPhotoPicker { uri, background -> container.changeAlarms { setPhoto(id, uri, background) } }
                    CompositionLocalProvider(
                        LocalRingLook provides RingLookChoice(
                            alarm.ringLook,
                            { look -> container.changeAlarms { setRingLook(id, look) } },
                            container.timeSource,
                        ),
                        LocalRingBackground provides RingBackgroundChoice(
                            alarm.background,
                            { background -> container.changeAlarms { setBackground(id, background) } },
                            loaded.pureBackground,
                            photo?.picture,
                            pickPhoto,
                            coloursFromPhoto = loaded.photoColours.inPreview(),
                        ),
                        LocalTimerColour provides TimerColour(
                            colour = loaded.colours[id],
                            onSet = { colour -> container.scope.launch { container.settings.setColour(id, colour) } },
                            custom = loaded.customColours[id],
                            onMake = { colour -> container.scope.launch { container.settings.setCustomColour(id, colour) } },
                            photo = photo?.seed,
                        ),
                        LocalRingEffect provides RingEffectChoice(
                            key = alarm.effect,
                            background = alarm.background,
                            onSet = { effect -> container.changeAlarms { setEffect(id, effect) } },
                            pureBackground = loaded.pureBackground,
                        ),
                        LocalRingSound provides RingSoundChoice(
                            ringtone = alarm.ringtone,
                            title = alarm.ringtoneTitle,
                            artist = alarm.ringtoneArtist,
                            soundSource = loaded.soundSource,
                            onPicked = { ringtone, title, artist -> container.changeAlarms { setSound(id, ringtone, title, artist) } },
                            onSetSoundSource = { component -> container.scope.launch { container.settings.setSoundSource(component) } },
                        ),
                        LocalRingMath provides RingMathChoice(alarm.math, onTry = { trying = true }) { math ->
                            container.changeAlarms { setMath(id, math) }
                        },
                    ) {
                        // Math is offered only while annoying alarms are on; switched off with it picked,
                        // the strip falls back to the first.
                        val parts = if (loaded.annoyingAlarms) RingPart.entries else RingPart.entries - RingPart.Math
                        RingCustomize(
                            open = customizing,
                            onOpen = { customizing = it },
                            selected = if (part in parts) part else parts.first(),
                            onSelect = { part = it },
                            besideClock = besideClock,
                            parts = parts,
                        )
                    }
                },
                corner = {
                    val label = stringResource(if (sounding) R.string.ring_preview_mute else R.string.ring_preview_unmute)
                    ToggleTile(
                        label = label,
                        checked = sounding,
                        onClick = {
                            sounding = !sounding
                            val muted = !sounding
                            container.scope.launch { container.settings.setPreviewMuted(muted) }
                        },
                    ) {
                        Icon(
                            imageVector = if (sounding) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = label,
                        )
                    }
                },
            )
        }
    }

    companion object {
        private const val ExtraAlarm = "alarm"
        /** Long enough to reach mute before a loud sound is loud. */
        private const val FadeInMs = 2_000L

        fun open(context: Context, alarm: TimerId) {
            context.startActivity(Intent(context, RingPreviewActivity::class.java).putExtra(ExtraAlarm, alarm.value))
        }
    }
}
