package non.finite.time.vortex.ui.colour

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope // [strip]
import androidx.compose.animation.EnterTransition // [strip]
import androidx.compose.animation.ExitTransition // [strip]
import androidx.compose.animation.core.FastOutSlowInEasing // [strip]
import androidx.compose.animation.core.tween // [strip]
import androidx.compose.animation.slideIn // [strip]
import androidx.compose.animation.slideOut // [strip]
import androidx.compose.foundation.lazy.rememberLazyListState // [strip]
import androidx.compose.runtime.compositionLocalOf // [strip]
import androidx.compose.runtime.mutableStateOf // [strip]
import androidx.compose.ui.unit.IntOffset // [strip]
import androidx.compose.ui.unit.IntSize // [strip]
import androidx.compose.animation.core.animateFloatAsState // [flip3]
import non.finite.time.vortex.ui.layout.ToggleTile
import non.finite.time.vortex.ui.layout.fadingEdges // [flip3]
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Brush // [strip]
import androidx.compose.material.icons.filled.Colorize // [picker]
import androidx.compose.material.icons.filled.Image
import androidx.activity.compose.BackHandler // [picker]
import androidx.compose.runtime.LaunchedEffect // [picker]
import androidx.compose.runtime.getValue // [picker]
import androidx.compose.runtime.setValue // [picker]
import androidx.compose.foundation.layout.padding // [strip]
import androidx.compose.ui.draw.clip // [strip]
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.materialkolor.dynamicColorScheme
import non.finite.time.vortex.R
import non.finite.time.vortex.ui.theme.Motion
import non.finite.time.vortex.ui.theme.timerColorSchemeTarget

// [colour] PLAN §18.1 step 3a: a timer's colour, chosen from presets. The full picker (a hue strip
// with bounded chroma, the two dots, reset) is step 3b and will live here too. [strip] The file keeps
// its name from the sheet the strip replaced; the sheet itself is in git history (2026-10-12).

/**
 * The presets: **the standard Material palette's hues** (the user's call, 2026-10-12), a vetted
 * baseline that 3b's picker fills in between. The 500 shade of each, as the seed — the scheme is
 * derived from it, so the seed's own lightness barely matters; its hue and colourfulness do.
 *
 * Brown and the greys are left out: their low colourfulness gives schemes close to the default and to
 * each other, which is a choice the picker can offer better than a swatch can.
 */
private val Presets = listOf(
    R.string.colour_red to 0xFFF44336,
    R.string.colour_pink to 0xFFE91E63,
    R.string.colour_purple to 0xFF9C27B0,
    R.string.colour_deep_purple to 0xFF673AB7,
    R.string.colour_indigo to 0xFF3F51B5,
    R.string.colour_blue to 0xFF2196F3,
    R.string.colour_light_blue to 0xFF03A9F4,
    R.string.colour_cyan to 0xFF00BCD4,
    R.string.colour_teal to 0xFF009688,
    R.string.colour_green to 0xFF4CAF50,
    R.string.colour_light_green to 0xFF8BC34A,
    R.string.colour_lime to 0xFFCDDC39,
    R.string.colour_yellow to 0xFFFFEB3B,
    R.string.colour_amber to 0xFFFFC107,
    R.string.colour_orange to 0xFFFF9800,
    R.string.colour_deep_orange to 0xFFFF5722,
).map { (name, argb) -> name to argb.toInt() }

/**
 * [strip] The colour of the timer on this page, and how to change it. **Provided by the pager to each
 * page** (`TimerPager`, which knows which timer every page is), so neither `MainActivity` nor any
 * screen passes a colour around: the strip reads it where it is drawn. Null outside a pager, as in a
 * preview, where the strip draws nothing.
 */
class TimerColour(
    val colour: Int?,
    val onSet: (Int?) -> Unit,
    /** [picker] The last colour made on the ring, remembered after a preset replaces it. */
    val custom: Int? = null,
    /** [picker] Wears a colour made on the ring and remembers it as [custom]. */
    val onMake: (Int) -> Unit = {},
    /** The colour of the timer's own photo — an alarm's ring screen — offered beside [custom]. */
    val photo: Int? = null,
) {
    fun withPhoto(photo: Int?) = TimerColour(colour, onSet, custom, onMake, photo)
}

val LocalTimerColour = compositionLocalOf<TimerColour?> { null }

/**
 * The tile on the back of a timer's corner that opens [ColourStrip]. A palette, in the corner's toggle
 * language — filled while the strip is out, so the tile says what it is holding open. [name] Wired
 * through `BackStripsState`, which also holds the name field, since only one strip is out at a time.
 */
@Composable
internal fun ColourButton(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (open) R.string.colour_close else R.string.colour_open)
    ToggleTile(label = label, checked = open, onClick = onClick, modifier = modifier) {
        Icon(Icons.Filled.Palette, contentDescription = label)
    }
}

/** One choice in the strip. The default has no seed; the custom slot has one only once a colour is made. */
private class Entry(val key: Any, @param:StringRes val name: Int, val seed: Int?, val fill: Color, val kind: EntryKind)

private enum class EntryKind { Default, Custom, Photo, Preset }

/**
 * [strip] Chooses a timer's colour, as **one scrolling row under the corner** (the user's design,
 * 2026-10-12) rather than the bottom sheet 3a began with. The sheet rose from an edge unrelated to the
 * tile, dimmed the page, and covered the half of it being recoloured; the strip comes out of the corner
 * and leaves the clock, the controls and the ring in view.
 *
 * **A pick applies at once and the strip stays open**, so the page recolours while the user chooses
 * between colours; the palette tile, or the corner turning back over, puts it away.
 *
 * It runs **from the tile's end** — the right in portrait, scrolling leftwards; the top in landscape,
 * running down the edge ([vertical]) — the default first and the presets sweeping the spectrum in
 * order. [picker] The custom slot takes the second place, after the default: an eyedropper, on the
 * last colour made on the ring once there is one (the user's design, 2026-10-12). Tapping it wears that
 * colour again and opens the ring ([HuePopup]) beside it.
 *
 * **How it arrives** (the user's design, 2026-10-12, marked experimental): in two parts. The timer's
 * current colour settles in first, fading in; then the rest fall into place one by one, each fading
 * in and settling down while spreading outwards from it — nearest first, so the row fills from the
 * current colour towards both ends. It leaves the same way backwards: the far ends first, gathering
 * into the current colour, which goes last. To keep the current colour among its neighbours, the strip
 * opens scrolled to it rather than always at its start.
 *
 * Each swatch is drawn in the colour the timer will actually *get* — the derived scheme's `primary` —
 * rather than the seed, which for a yellow or a lime is far brighter than anything the scheme uses.
 * The default is drawn in the default scheme's own primary, and ringed.
 */
@Composable
internal fun AnimatedVisibilityScope.ColourStrip(vertical: Boolean, modifier: Modifier = Modifier, fromCorner: Boolean = true) {
    val timer = LocalTimerColour.current ?: return
    val dark = isSystemInDarkTheme()
    val defaultPrimary = timerColorSchemeTarget(seed = null, pureBackground = false).primary
    val emptyCustom = MaterialTheme.colorScheme.surfaceVariant
    val entries = remember(dark, defaultPrimary, timer.custom, timer.photo, emptyCustom) {
        val custom = timer.custom
        val photo = timer.photo?.let {
            Entry("photo", R.string.colour_photo, it, dynamicColorScheme(seedColor = Color(it), isDark = dark).primary, EntryKind.Photo)
        }
        listOfNotNull(
            Entry("default", R.string.colour_default, null, defaultPrimary, EntryKind.Default),
            // [picker] Keyed by place, not by colour, so remaking the colour does not re-key the slot
            // and close its popup.
            Entry(
                key = "custom",
                name = R.string.colour_custom,
                seed = custom,
                fill = custom?.let { dynamicColorScheme(seedColor = Color(it), isDark = dark).primary } ?: emptyCustom,
                kind = EntryKind.Custom,
            ),
            // The user's own, as the custom slot is, so in its group.
            photo,
        ) +
            Presets.map { (name, seed) ->
                Entry(seed, name, seed, dynamicColorScheme(seedColor = Color(seed), isDark = dark).primary, EntryKind.Preset)
            }
    }

    // Where the choreography is centred: the colour the timer had *when the strip opened*. Picking
    // another while it is out moves the tick, not the centre — the departure gathers back into
    // wherever it came out of.
    val centre = remember { entries.indexOfFirst { it.seed == timer.colour }.coerceAtLeast(0) }
    val reach = maxOf(centre, entries.lastIndex - centre).coerceAtMost(StaggerReach)
    // Dividers follow the default and the last of the user's own (the custom slot, or the photo's).
    val lastOwn = entries.indexOfLast { it.kind == EntryKind.Custom || it.kind == EntryKind.Photo }
    fun dividerAfter(index: Int) = index == 0 || index == lastOwn
    // In list positions, which count the dividers.
    val firstShown = (centre - LeadIn).coerceAtLeast(0)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = firstShown + (0 until firstShown).count(::dividerAfter),
    )

    // **No backing** (the user's call, 2026-10-12). It was page-coloured, to stop the ring showing
    // between the swatches in the frames before the clock had moved clear — but it appeared at once
    // and so blocked out the top of the clock while it was still descending, which was worse than
    // the glimpse of ring it hid. The clock moves clear in the same 300 ms, and the swatches fade in
    // one by one anyway.

    val items: LazyListScope.() -> Unit = {
        entries.forEachIndexed { index, entry ->
            // The strip's AnimatedVisibilityScope, reached from inside each lazy item.
            val (enter, exit) = arrivingSpec(index, centre, reach, vertical, leftToRight = !fromCorner)
            item(key = entry.key) {
                StripEntry(entry, timer, defaultPrimary, vertical, Modifier.animateEnterExit(enter = enter, exit = exit))
            }
            // [picker] A divider after the default and after the user's own: the three groups are
            // different kinds of choice — the system's, the user's own, a palette — and in a row of
            // identical circles nothing else says so before the icons are read. It arrives and leaves
            // with the swatch before it.
            if (dividerAfter(index)) {
                item(key = "divider-$index") {
                    StripDivider(vertical, Modifier.animateEnterExit(enter = enter, exit = exit))
                }
            }
        }
    }

    // [flip3] Fade whichever end has swatches beyond it, as the lists do.
    val beforeFade by animateFloatAsState(if (listState.canScrollBackward) 1f else 0f, label = "stripBefore")
    val afterFade by animateFloatAsState(if (listState.canScrollForward) 1f else 0f, label = "stripAfter")

    if (vertical) {
        LazyColumn(
            state = listState,
            modifier = modifier.stripHeadroom(vertical = true).fadingEdges({ beforeFade }, { afterFade }, vertical = true),
            verticalArrangement = Arrangement.spacedBy(SwatchGap),
            // Centred across the strip, so a divider shorter than a swatch is trimmed from both ends.
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = stripPadding(vertical = true),
            content = items,
        )
    } else {
        // reverseLayout: the first item at the end, where the tile is, and scrolling goes leftwards.
        LazyRow(
            state = listState,
            // Reversed, so what lies before the first visible swatch is off the right, not the left.
            modifier = modifier.stripHeadroom(vertical = false).fadingEdges(
                { if (fromCorner) afterFade else beforeFade },
                { if (fromCorner) beforeFade else afterFade },
                vertical = false,
            ),
            reverseLayout = fromCorner,
            horizontalArrangement = Arrangement.spacedBy(SwatchGap),
            // Centred across the strip, so a divider shorter than a swatch is trimmed from both ends.
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = stripPadding(vertical = false),
            content = items,
        )
    }
}

/**
 * Room for [arrivingSpec]'s slide on the strip's outer side — above it in portrait, the corner's side
 * in landscape — **inside the strip's own layer**. The edge fade draws offscreen, in a layer no bigger
 * than what it is on, so a swatch sliding past the strip's edge had its top cut off as it left. The
 * strip is laid out bigger by [StripHeadroom] there, its padding taking the extra, and shifted back
 * over it: the room it takes, and where its swatches rest, are as they were.
 */
internal fun Modifier.stripHeadroom(vertical: Boolean): Modifier = layout { measurable, constraints ->
    val extra = StripHeadroom.roundToPx()
    val grown = if (vertical) {
        constraints.copy(maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth)
    } else {
        constraints.copy(maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + extra else constraints.maxHeight)
    }
    val placeable = measurable.measure(grown)
    if (vertical) {
        layout((placeable.width - extra).coerceAtLeast(0), placeable.height) { placeable.place(0, 0) }
    } else {
        layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) { placeable.place(0, -extra) }
    }
}

/** A strip's padding, with [StripHeadroom] on the side [stripHeadroom] grows it on. */
internal fun stripPadding(vertical: Boolean): PaddingValues = if (vertical) {
    PaddingValues(start = StripPadding, top = StripPadding, bottom = StripPadding, end = StripPadding + StripHeadroom)
} else {
    PaddingValues(start = StripPadding, end = StripPadding, bottom = StripPadding, top = StripPadding + StripHeadroom)
}

/** As far as a swatch slides on its way in and out: a third of one, see [arrivingSpec]. */
internal val StripHeadroom get() = SwatchSize / 3

/**
 * [strip] One swatch's part in the strip's arrival and departure. Each starts a little above (in from
 * the corner's side, in landscape) and, unless it is the [centre], half a swatch back towards the
 * centre, so they spread outwards and settle as they fade in, delayed by how far they are from the
 * centre — which therefore arrives first. Leaving reverses the order.
 *
 * Swatches scrolled out of view are not composed at the time and simply appear when scrolled to —
 * there is no arrival left to play by then.
 *
 * [leftToRight]: a row that is not reversed, so the centre lies to a later item's left.
 */
internal fun arrivingSpec(
    index: Int,
    centre: Int,
    reach: Int,
    vertical: Boolean,
    leftToRight: Boolean = false,
): Pair<EnterTransition, ExitTransition> {
    val distance = kotlin.math.abs(index - centre).coerceAtMost(reach)
    val enterDelay = distance * StaggerMs
    val exitDelay = (reach - distance) * ExitStaggerMs
    // Towards the centre, along the strip: in portrait the row is reversed, so a later item is further
    // left and the centre lies to its right (+x); in landscape a later item is further down and the
    // centre lies above it (−y).
    val towards = when {
        index == centre -> 0
        index > centre -> 1
        else -> -1
    }
    // The centre settles like the rest, only first and without spreading (towards = 0). It dropped a
    // whole swatch out of the corner at first, and next to its neighbours' small settle that read as
    // clunky (the user's call, 2026-10-12).
    val from: (IntSize) -> IntOffset = if (vertical) {
        { size -> IntOffset(size.width / 3, -towards * size.height / 2) }
    } else {
        val sideways = if (leftToRight) -towards else towards
        { size -> IntOffset(sideways * size.width / 2, -size.height / 3) }
    }
    val enter = fadeIn(tween(SwatchMs, delayMillis = enterDelay)) +
        slideIn(tween(SwatchMs, delayMillis = enterDelay, easing = FastOutSlowInEasing), from)
    val exit = fadeOut(tween(SwatchMs, delayMillis = exitDelay)) +
        slideOut(tween(SwatchMs, delayMillis = exitDelay, easing = FastOutSlowInEasing), from)
    return enter to exit
}

/**
 * One choice: a filled circle, ticked when it is the timer's. The tick scales in rather than appearing,
 * so moving the choice reads as the mark travelling from one swatch to another.
 */
@Composable
private fun Swatch(
    fill: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    outlined: Boolean = false,
    /** [picker] What the swatch says it is, drawn in the given ink until the tick replaces it. */
    mark: (@Composable (ink: Color) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** [picker] Anything anchored to the swatch — the custom slot's popup. */
    attached: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .size(SwatchSize)
            .background(fill, CircleShape)
            // Ringed when it stands for "none chosen" (the default, an empty custom slot) rather than
            // for one more colour.
            .then(
                if (outlined) Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                else Modifier,
            )
            // Clipped before the touch target, so the press highlight is the swatch's circle rather
            // than its square bounds (2026-10-12).
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // Black or white by the swatch's lightness: it is a scheme's primary, not a role with a content
        // colour of its own in *this* scheme.
        val ink = if (fill.luminance() > 0.4f) Color.Black else Color.White
        // [strip] A mark says what kind of choice this is — the default's palette and brush (the user's
        // call, 2026-10-12), so it reads as "the system's own colours" rather than one more colour; the
        // custom slot's eyedropper. It gives way to the tick when chosen, as the two would otherwise sit
        // on top of each other.
        if (mark != null) {
            AnimatedVisibility(visible = !selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                mark(ink)
            }
        }
        AnimatedVisibility(visible = selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = ink)
        }
        attached()
    }
}

/** One entry of the strip: the default, the custom slot with its ring, or a preset. */
@Composable
private fun StripEntry(
    entry: Entry,
    timer: TimerColour,
    defaultPrimary: Color,
    vertical: Boolean,
    modifier: Modifier,
) {
    when (entry.kind) {
        EntryKind.Custom -> {
            var picking by remember { mutableStateOf(false) }
            // Back closes the ring: its popup does not take focus, so it cannot take Back.
            BackHandler(enabled = picking) { picking = false }
            // A preset chosen in the strip ends the picking — the ring only ever makes the custom
            // colour, so wearing a preset means the user has moved on. Null is left alone: the ring's
            // own Reset sets it and keeps the ring open, and tapping the default swatch is a tap
            // outside the popup, which closes it anyway.
            LaunchedEffect(timer.colour) {
                if (picking && timer.colour != null && timer.colour != timer.custom) picking = false
            }
            Swatch(
                fill = entry.fill,
                selected = entry.seed != null && timer.colour == entry.seed,
                label = stringResource(entry.name),
                onClick = {
                    entry.seed?.let { if (timer.colour != it) timer.onSet(it) }
                    picking = true
                },
                // Ringed while empty, like the default: a place for a colour, not one yet.
                outlined = entry.seed == null,
                mark = { ink -> Icon(Icons.Filled.Colorize, contentDescription = null, tint = ink) },
                modifier = modifier,
            ) {
                if (picking) {
                    HuePopup(
                        timer = timer,
                        defaultPrimary = defaultPrimary,
                        vertical = vertical,
                        onDismiss = { picking = false },
                    )
                }
            }
        }
        else -> Swatch(
            fill = entry.fill,
            selected = timer.colour == entry.seed,
            label = stringResource(entry.name),
            onClick = { timer.onSet(entry.seed) },
            outlined = entry.kind == EntryKind.Default,
            mark = when (entry.kind) {
                EntryKind.Default -> { ink -> DefaultMark(ink = ink, behind = entry.fill) }
                // Says where the colour came from, as the custom slot's eyedropper does.
                EntryKind.Photo -> { ink -> Icon(Icons.Filled.Image, contentDescription = null, tint = ink) }
                else -> null
            },
            modifier = modifier,
        )
    }
}

/**
 * [picker] The mark between groups (the user's design, 2026-10-13): a thin pill, rounded at both ends,
 * a little shorter than a swatch and faint ([DividerAlpha], [DividerLength]) — present enough to group,
 * quiet enough not to box the strip into cells. Turned with the strip in landscape.
 */
@Composable
private fun StripDivider(vertical: Boolean, modifier: Modifier = Modifier) {
    val colour = MaterialTheme.colorScheme.onSurface.copy(alpha = DividerAlpha)
    Box(
        modifier = modifier
            .then(
                if (vertical) Modifier.size(width = DividerLength, height = DividerThickness)
                else Modifier.size(width = DividerThickness, height = DividerLength),
            )
            .background(colour, CircleShape),
    )
}

/**
 * [strip] A palette with a brush across its corner. The brush sits on a disc of the swatch's own colour,
 * so where the two overlap it reads as in front rather than as a tangle of strokes.
 */
@Composable
private fun DefaultMark(ink: Color, behind: Color) {
    Box(modifier = Modifier.size(24.dp)) {
        Icon(
            Icons.Filled.Palette,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(20.dp).align(Alignment.TopStart),
        )
        Icon(
            Icons.Filled.Brush,
            contentDescription = null,
            tint = ink,
            modifier = Modifier
                .size(14.dp)
                .align(Alignment.BottomEnd)
                .background(behind, CircleShape)
                .padding(1.dp),
        )
    }
}

// [strip] The corner's own button size, so the strip reads as an extension of the corner's row.
internal val SwatchSize = 40.dp
internal val SwatchGap = 8.dp
internal val StripPadding = 4.dp

/** [strip] How much room the open strip takes across its row: a swatch and its padding either side. */
val ColourStripThickness = SwatchSize + StripPadding * 2

// [strip] The arrival's timings (experimental, 2026-10-12). One swatch's fade-and-settle; the gap
// between neighbours arriving, and the shorter one leaving, since a departure should not be waited on;
// how far from the centre the stagger still grows, so a far end does not wait half a second; how many
// swatches before the centre the strip opens scrolled to.
private const val SwatchMs = Motion.SmallMs
private const val StaggerMs = 40
private const val ExitStaggerMs = 25
private const val StaggerReach = 7
private const val LeadIn = 2
private val DividerThickness = 2.dp

// [picker] Tuned on the phone (2026-10-13): at 30% and the full swatch height the dividers read as boxes
// around the groups rather than as breaks between them.
private const val DividerAlpha = 0.10f
private val DividerLength = SwatchSize * 0.7f
