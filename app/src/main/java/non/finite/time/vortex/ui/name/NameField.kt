package non.finite.time.vortex.ui.name

import androidx.compose.ui.res.stringResource
import non.finite.time.vortex.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import non.finite.time.vortex.ui.layout.ToggleTile
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import non.finite.time.vortex.data.TimerNameMaxLength
import non.finite.time.vortex.ui.colour.LocalTimerColour
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget

// [name] PLAN §18.1 step 3c: naming a timer. Built ahead of the place a name is shown: a name only
// earns its keep once there can be several of a kind (stage 13's overview), so for now it reaches the
// dock's spoken label and nothing visible (the user's call, 2026-10-13).

/**
 * The name of the timer on this page, its kind's label for when it has none, and how to change it.
 * Provided by the pager to each page, as `LocalTimerColour` is, so no screen is handed a name.
 */
class TimerName(val name: String?, val label: String, val onSet: (String?) -> Unit)

val LocalTimerName = compositionLocalOf<TimerName?> { null }

/** The tile on a timer's corner back that opens [NameField]. Filled while the field is out. */
@Composable
internal fun NameButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (open) R.string.name_close else R.string.name_open)
    ToggleTile(label = label, checked = open, onClick = onClick, modifier = modifier) {
        Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = label)
    }
}

/**
 * One line to type the timer's name in, **unrolled where the colour strip unrolls** (JA, 2026-10-13):
 * from the corner's back, the same slot and the same reserve, so the clock moves clear of it the same
 * way and only one of the two is out at a time. In landscape it is a field's width beside the corner
 * column rather than a column of its own, since nobody types into a 48dp-wide strip.
 *
 * The keyboard comes up with it. **The name is kept however the field goes away** — Done, Back, the
 * name tile, the corner turning over — because a field that loses what was typed unless one particular
 * button was pressed is a trap. Cleared, the timer goes back to having no name, and its kind's label
 * shows as the placeholder.
 */
@Composable
internal fun AnimatedVisibilityScope.NameField(vertical: Boolean, onDone: () -> Unit) {
    val timer = LocalTimerName.current ?: return
    var text by rememberSaveable { mutableStateOf(timer.name.orEmpty()) }
    val latest by rememberUpdatedState(text)
    val currentTimer by rememberUpdatedState(timer)
    val saved = remember { mutableStateOf(timer.name.orEmpty()) }
    fun save() {
        if (latest != saved.value) currentTimer.onSet(latest)
        saved.value = latest
    }
    // Saved the moment the field is told to go rather than once its exit has played, which is 240ms
    // in which the name is lost if the process dies. onDispose stays for the page itself leaving.
    LaunchedEffect(transition.targetState) {
        if (transition.targetState == EnterExitState.PostExit) save()
    }
    DisposableEffect(Unit) {
        onDispose { save() }
    }

    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    // The keyboard's own Back hides the keyboard first; the next one puts the field away.
    BackHandler { onDone() }

    // The tinted grey of the timer's own scheme, as the ring's card is, even under pure black: a
    // field that is black on black has no edge to type into.
    val card = timerColorSchemeTarget(seed = LocalTimerColour.current?.colour, pureBackground = false)
    val style = MaterialTheme.typography.bodyLarge.copy(color = card.onSurface)

    Surface(
        shape = CircleShape,
        color = card.surfaceContainerHigh,
        modifier = Modifier
            // Settles in from the corner's side, as each swatch does.
            .animateEnterExit(
                enter = fadeIn(tween(FieldMs)) + slideIn(tween(FieldMs, easing = FastOutSlowInEasing)) { size ->
                    if (vertical) IntOffset(size.width / 6, 0) else IntOffset(0, -size.height / 3)
                },
                exit = fadeOut(tween(FieldMs)) + slideOut(tween(FieldMs, easing = FastOutSlowInEasing)) { size ->
                    if (vertical) IntOffset(size.width / 6, 0) else IntOffset(0, -size.height / 3)
                },
            )
            .padding(4.dp)
            .then(if (vertical) Modifier.width(NameFieldWidth - 8.dp) else Modifier.fillMaxWidth())
            .height(NameFieldHeight - 8.dp),
    ) {
        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 20.dp)) {
            if (text.isEmpty()) {
                Text(timer.label, style = style.copy(color = card.onSurfaceVariant))
            }
            BasicTextField(
                value = text,
                onValueChange = { if (it.length <= TimerNameMaxLength) text = it },
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(card.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    keyboard?.hide()
                    onDone()
                }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
    }
}

/** [name] The field's room: a strip's height under the row in portrait, a field's width in landscape. */
val NameFieldHeight = 48.dp
val NameFieldWidth = 240.dp

private const val FieldMs = Motion.SmallMs
