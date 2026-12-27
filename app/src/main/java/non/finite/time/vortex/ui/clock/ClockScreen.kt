package non.finite.time.vortex.ui.clock

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import non.finite.time.vortex.ui.layout.BoxWithAnswer // [perf]
import non.finite.time.vortex.ui.layout.rememberReading
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale // [review]
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import non.finite.time.vortex.core.time.TimeSource
import non.finite.time.vortex.ui.layout.PanelSide
import non.finite.time.vortex.ui.layout.TimerCorner
import non.finite.time.vortex.ui.overview.FlyingDigits
import non.finite.time.vortex.ui.layout.TimerLayout
import non.finite.time.vortex.ui.stopwatch.ClockTextWidthFraction
import non.finite.time.vortex.ui.stopwatch.MonospaceAdvance
import non.finite.time.vortex.ui.stopwatch.SubtitleDropFraction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * [clock] The time of day, with the date under it (PLAN §18.4.C). Laid out by [TimerLayout] like every
 * timer page, so it moves with the dock and the window the same way, with an empty panel and an empty
 * controls row — the row is kept at the timers' height because it is the dock's handle, and because a
 * clock the same size as theirs is what makes a swipe between pages read as one face.
 */
@Composable
fun ClockScreen(timeSource: TimeSource, modifier: Modifier = Modifier) {
    // Transparent, as the timer screens are: the pager paints the only background.
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            TimerLayout(
                panelVisible = false,
                panelSide = PanelSide.Start,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                clock = { TimeOfDay(timeSource) },
                panel = {},
                // The stopwatch's spacing around its 72dp primary control, with nothing in it.
                controls = { Spacer(Modifier.height(24.dp + 72.dp + 32.dp)) },
            )
            // No toggles of its own: here only for the zoom-out button, where every timer has it.
            TimerCorner(toggles = {})
        }
    }
}

/**
 * The digits and the date, sized as the stopwatch's are so the two faces match. The only part of the
 * page that recomposes as time passes, once a second.
 */
@Composable
private fun TimeOfDay(timeSource: TimeSource) {
    val context = LocalContext.current
    val now by rememberReading(timeSource, take = { timeSource.wallClockMs() }) {
        while (true) {
            // To the next second's boundary rather than every 1000ms, so the seconds turn over when the
            // phone's own clock does. The frame wait is what stops it while the app is not drawn: the
            // frame clock is paused in the background, a plain delay is not.
            delay(1_000 - timeSource.wallClockMs() % 1_000)
            withFrameMillis { }
            update()
        }
    }

    // Read on every tick rather than once: the zone moves when the user travels or the clocks change,
    // and the 12/24-hour choice can change in the system's settings while the app is open.
    val locale = LocalLocale.current.platformLocale // [review] observable, so a language change redraws
    val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val twentyFour = DateFormat.is24HourFormat(context)
    val head = time.format(DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm", locale))
    val seconds = time.format(DateTimeFormatter.ofPattern(":ss", locale))
    val marker = if (twentyFour) null else time.format(DateTimeFormatter.ofPattern("a", locale))
    val date = time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale))

    BoxWithAnswer(
        ask = { minOf(maxWidth, maxHeight) },
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) { diameter ->
        // A fixed reference, as the stopwatch's is, so 9:59 turning into 10:00 does not resize the
        // digits. Eight characters is the stopwatch's own, so a 24-hour clock matches it exactly; the
        // 12-hour marker is set smaller and counts for what it takes.
        val referenceLength = ReferenceChars + if (twentyFour) 0f else MarkerChars * MarkerScale
        val fontSize = with(LocalDensity.current) {
            (diameter * ClockTextWidthFraction / (referenceLength * MonospaceAdvance)).toSp()
        }

        // The seconds are the tail: the overview's row stops at the minute.
        FlyingDigits(
            head = head,
            tail = seconds,
            fontSize = fontSize,
            tailShown = true,
            marker = marker,
            markerScale = MarkerScale,
        )

        // Under the digits where the stopwatch's subtitle sits. Rises into place at midnight, the way
        // the stopwatch's next goal replaces the last.
        AnimatedContent(
            targetState = date,
            transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith fadeOut() using null },
            label = "clockDate",
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = with(LocalDensity.current) { fontSize.toDp() * SubtitleDropFraction }),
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
}

private const val ReferenceChars = 8 // "00:00:00"
private const val MarkerChars = 3 // " PM"
internal const val MarkerScale = 0.4f // the overview's clock row draws its marker the same
