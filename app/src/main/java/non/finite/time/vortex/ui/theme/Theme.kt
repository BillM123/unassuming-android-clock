package non.finite.time.vortex.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember // [colour]
import androidx.compose.animation.core.animate // [perf]
import androidx.compose.runtime.LaunchedEffect // [perf]
import androidx.compose.runtime.getValue // [perf]
import androidx.compose.runtime.mutableFloatStateOf // [perf]
import androidx.compose.runtime.mutableStateOf // [perf]
import androidx.compose.runtime.setValue // [perf]
import androidx.compose.ui.graphics.lerp // [perf]
import com.materialkolor.dynamicColorScheme // [colour]
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.State // [keep]
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration // [perf]
import android.content.Context // [perf]
import non.finite.time.vortex.ui.layout.LocalPageShownState // [keep]

/**
 * Dynamic colour ("Material You") is available from Android 12 / API 31 and pulls the palette from
 * the user's wallpaper. Below that there is nothing to derive a palette from, so the static rose
 * scheme is used instead.
 *
 * [pureBackground] drops the background to true black (or true white in light mode) — see
 * [flattenedSurfaces]. It is a user setting rather than a build-time choice because the reason for
 * it is the panel in the user's hand: on OLED a black pixel is an unlit pixel, which is both easier
 * on the eyes and cheaper than the near-black the tinted scheme produces.
 */
@Composable
fun StopwatchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    pureBackground: Boolean = false,
    content: @Composable () -> Unit,
) {
    val baseScheme = defaultColorScheme(darkTheme, dynamicColor)

    val colorScheme = if (pureBackground) baseScheme.flattenedSurfaces(darkTheme) else baseScheme

    MaterialTheme(
        colorScheme = colorScheme.withAnimatedSurfaces(),
        content = content,
    )
}

/**
 * [keep] The window's background as [StopwatchTheme] with [pureBackground] would paint it, as a state
 * read where it is drawn: fading it recomposes nothing.
 */
@Composable
fun rootBackdrop(pureBackground: Boolean): State<Color> {
    val flat = if (isSystemInDarkTheme()) Color.Black else Color.White
    val target = if (pureBackground) flat else MaterialTheme.colorScheme.background
    return animateColorAsState(target, SurfaceFade, label = "backdrop")
}

/** The app's own scheme: the wallpaper's on 31+, the rose fallback below. [colour] Shared with [timerColorScheme]. */
@Composable
private fun defaultColorScheme(darkTheme: Boolean, dynamicColor: Boolean = true): ColorScheme =
    defaultColorScheme(LocalContext.current, darkTheme, dynamicColor)

private fun defaultColorScheme(context: Context, darkTheme: Boolean, dynamicColor: Boolean = true): ColorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }

    darkTheme -> RoseDarkScheme
    else -> RoseLightScheme
}

/**
 * [colour] The scheme a timer's page draws with (PLAN §18.1), **not yet animated** — the caller
 * animates, because some callers want several at once (the dock blends two).
 *
 * A timer with a [seed] gets the whole scheme Material derives from it, the way a wallpaper drives
 * Material You (MaterialKolor's port of Google's Material Color Utilities); one without gets the app's
 * default, exactly what the app drew before colours existed. Pure background flattens either the same
 * way [StopwatchTheme] does, so the setting means one thing everywhere.
 */
@Composable
fun timerColorSchemeTarget(
    seed: Int?,
    pureBackground: Boolean,
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** A pair's second holds it: the celebration colour leads. See [swappedAccents]. */
    swapped: Boolean = false,
): ColorScheme {
    // [perf] **One instance for as long as the inputs hold, the flattened copy included.** ColorScheme
    // has no equals, so the transition animating it takes every fresh instance for a new target, and
    // finishing that "change" recomposes the caller, which builds another — a loop that recomposed the
    // pager on every frame. The configuration is the key that moves when the wallpaper does.
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    if (seed != null) {
        // [perf] A seed's scheme depends on nothing else, so it is built once for the process rather
        // than once per call site: every new overview row and every page built again took 1-8 ms here.
        val key = SchemeKey(seed, pureBackground, darkTheme, swapped)
        return remember(key) { SeededSchemes.getOrPut(key) { buildScheme(context, key) } }
    }
    // The default follows the wallpaper, whose change moves the configuration.
    return remember(pureBackground, darkTheme, swapped, context, configuration) {
        buildScheme(context, SchemeKey(null, pureBackground, darkTheme, swapped))
    }
}

/**
 * Greys alone, belonging to no timer: for what holds several timers' colours, an alarm group's folder
 * (PLAN §22). The default scheme would not do, being what a timer with no colour of its own wears; a
 * monochrome palette came out bluish and darker than the rows beside it.
 */
@Composable
fun neutralColorScheme(pureBackground: Boolean): ColorScheme {
    // A coloured timer's scheme with its hue taken out: every hue's roles share one lightness, so this is
    // level with every coloured row. The default's would not be: the wallpaper's scheme is lighter or
    // darker than a seed's, role by role, and the folder sat below the rows in dark mode.
    val seeded = timerColorSchemeTarget(NeutralReferenceSeed, pureBackground)
    return remember(seeded) { combineSchemes(seeded, seeded) { c, _ -> c.grey() } }
}

/** Any seed would do; only its scheme's lightness is used. */
private const val NeutralReferenceSeed = 0xFF6750A4.toInt()

/** The same perceived lightness with no hue: CIELAB's L kept, a and b zeroed. */
private fun Color.grey(): Color {
    val lab = convert(ColorSpaces.CieLab)
    return Color(lab.red, 0f, 0f, alpha, ColorSpaces.CieLab).convert(ColorSpaces.Srgb)
}

private data class SchemeKey(val seed: Int?, val pure: Boolean, val dark: Boolean, val swapped: Boolean)

private fun buildScheme(context: Context, key: SchemeKey): ColorScheme {
    val base = if (key.seed == null) {
        defaultColorScheme(context, key.dark)
    } else {
        dynamicColorScheme(seedColor = Color(key.seed), isDark = key.dark)
    }
    val accented = if (key.swapped) {
        base.swappedAccents(dynamicColorScheme(seedColor = base.tertiary, isDark = key.dark))
    } else {
        base
    }
    return if (key.pure) accented.flattenedSurfaces(key.dark) else accented
}

/**
 * Least recently used first, and bounded: dragging round the custom colour's hue ring makes a new
 * seed every frame. Composition is on the main thread only, so it is not locked.
 */
private object SeededSchemes : LinkedHashMap<SchemeKey, ColorScheme>(16, 0.75f, true) {
    private fun readResolve(): Any = SeededSchemes
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SchemeKey, ColorScheme>?) = size > 64
}

/**
 * The pair's second member wears the celebration colour — a break being what work earns — so while
 * it holds the pair, the page and everything that wears its colours turn to it: primary and tertiary
 * trade places exactly, so the ring's second and the page's primary are one colour, and the quieter
 * roles (secondary, the tinted neutrals, the background with them) come from [fromTertiary], the
 * scheme Material makes with the celebration colour as its seed. Only error stays.
 */
private fun ColorScheme.swappedAccents(fromTertiary: ColorScheme): ColorScheme = fromTertiary.copy(
    primary = tertiary,
    onPrimary = onTertiary,
    primaryContainer = tertiaryContainer,
    onPrimaryContainer = onTertiaryContainer,
    tertiary = primary,
    onTertiary = onPrimary,
    tertiaryContainer = primaryContainer,
    onTertiaryContainer = onPrimaryContainer,
    primaryFixed = tertiaryFixed,
    primaryFixedDim = tertiaryFixedDim,
    onPrimaryFixed = onTertiaryFixed,
    onPrimaryFixedVariant = onTertiaryFixedVariant,
    tertiaryFixed = primaryFixed,
    tertiaryFixedDim = primaryFixedDim,
    onTertiaryFixed = onPrimaryFixed,
    onTertiaryFixedVariant = onPrimaryFixedVariant,
    surfaceTint = tertiary,
    error = error,
    onError = onError,
    errorContainer = errorContainer,
    onErrorContainer = onErrorContainer,
)

/**
 * [colour] [timerColorSchemeTarget], fading to a new target rather than cutting — a recolour moves
 * (CLAUDE.md's convention), over the same length as the background fade.
 *
 * Recomposes everything reading [MaterialTheme] under it for the fade's duration, which is bounded and
 * only follows a deliberate pick — the same trade [withAnimatedSurfaces] already makes.
 */
@Composable
fun timerColorScheme(seed: Int?, pureBackground: Boolean, swapped: Boolean = false): ColorScheme {
    val target = timerColorSchemeTarget(seed, pureBackground, swapped = swapped)
    val fade = remember { SchemeFade(target) }
    // [keep] Out of sight it cuts: a fade nobody sees still recomposed the whole hidden page every frame.
    // As a state, read in the effect: read here, every caller recomposed each time its page hid or showed.
    val shown = LocalPageShownState.current
    LaunchedEffect(target) { if (shown.value) fade.fadeTo(target) else fade.cutTo(target) }
    return fade.current
}

/**
 * [perf] One number from one scheme to the next, rather than an animation per role: a scheme is
 * composed for every page and every overview row, and ~50 animations each was the biggest cost in the
 * overview's slow frames (PLAN §19).
 */
private class SchemeFade(start: ColorScheme) {
    private var from by mutableStateOf(start)
    private var to by mutableStateOf(start)
    private var t by mutableFloatStateOf(1f)

    /** At rest the target itself, not a copy: ColorScheme has no equals, so a copy reads as a change. */
    val current: ColorScheme get() = mixSchemes(from, to, t)

    suspend fun fadeTo(target: ColorScheme) {
        if (target === to) return
        // All three before the first suspension, so no frame sees the new target at the old progress.
        from = current
        to = target
        t = 0f
        animate(0f, 1f, animationSpec = tween(SchemeFadeMs)) { value, _ -> t = value }
    }

    fun cutTo(target: ColorScheme) {
        from = target
        to = target
        t = 1f
    }
}

private const val SchemeFadeMs = Motion.ColourMs

/** Every role of [from] and [to] mixed [t] of the way. */
private fun mixSchemes(from: ColorScheme, to: ColorScheme, t: Float): ColorScheme {
    if (t <= 0f) return from
    if (t >= 1f) return to
    return combineSchemes(from, to) { a, b -> lerp(a, b, t) }
}

/** Every role of [a] and [b] put through [op], role by role. */
private fun combineSchemes(a: ColorScheme, b: ColorScheme, op: (Color, Color) -> Color): ColorScheme {
    fun mix(pick: ColorScheme.() -> Color) = op(a.pick(), b.pick())
    return ColorScheme(
        primary = mix { primary },
        onPrimary = mix { onPrimary },
        primaryContainer = mix { primaryContainer },
        onPrimaryContainer = mix { onPrimaryContainer },
        inversePrimary = mix { inversePrimary },
        secondary = mix { secondary },
        onSecondary = mix { onSecondary },
        secondaryContainer = mix { secondaryContainer },
        onSecondaryContainer = mix { onSecondaryContainer },
        tertiary = mix { tertiary },
        onTertiary = mix { onTertiary },
        tertiaryContainer = mix { tertiaryContainer },
        onTertiaryContainer = mix { onTertiaryContainer },
        background = mix { background },
        onBackground = mix { onBackground },
        surface = mix { surface },
        onSurface = mix { onSurface },
        surfaceVariant = mix { surfaceVariant },
        onSurfaceVariant = mix { onSurfaceVariant },
        surfaceTint = mix { surfaceTint },
        inverseSurface = mix { inverseSurface },
        inverseOnSurface = mix { inverseOnSurface },
        error = mix { error },
        onError = mix { onError },
        errorContainer = mix { errorContainer },
        onErrorContainer = mix { onErrorContainer },
        outline = mix { outline },
        outlineVariant = mix { outlineVariant },
        scrim = mix { scrim },
        surfaceBright = mix { surfaceBright },
        surfaceDim = mix { surfaceDim },
        surfaceContainer = mix { surfaceContainer },
        surfaceContainerHigh = mix { surfaceContainerHigh },
        surfaceContainerHighest = mix { surfaceContainerHighest },
        surfaceContainerLow = mix { surfaceContainerLow },
        surfaceContainerLowest = mix { surfaceContainerLowest },
        primaryFixed = mix { primaryFixed },
        primaryFixedDim = mix { primaryFixedDim },
        onPrimaryFixed = mix { onPrimaryFixed },
        onPrimaryFixedVariant = mix { onPrimaryFixedVariant },
        secondaryFixed = mix { secondaryFixed },
        secondaryFixedDim = mix { secondaryFixedDim },
        onSecondaryFixed = mix { onSecondaryFixed },
        onSecondaryFixedVariant = mix { onSecondaryFixedVariant },
        tertiaryFixed = mix { tertiaryFixed },
        tertiaryFixedDim = mix { tertiaryFixedDim },
        onTertiaryFixed = mix { onTertiaryFixed },
        onTertiaryFixedVariant = mix { onTertiaryFixedVariant },
    )
}

/**
 * Collapses every *surface* role onto one flat colour, leaving the rest of the scheme alone.
 *
 * Deliberately not a monochrome palette: primary/secondary/tertiary and their containers — the FAB,
 * the tonal buttons, the dividers — keep whatever the wallpaper gave them. The setting says "the
 * background is off", not "the app is grey".
 *
 * How far the flattening reaches is the one open choice here, and it is cheap to change: nothing is
 * stored, so moving a role in or out of this list is a one-line edit. Currently everything in the
 * surface family goes flat, which means an elevated component sits *in* the background rather than
 * on top of it — worth re-examining when there is a bottom bar to look at.
 */
private fun ColorScheme.flattenedSurfaces(darkTheme: Boolean): ColorScheme {
    val flat = if (darkTheme) Color.Black else Color.White
    return copy(
        background = flat,
        surface = flat,
        surfaceDim = flat,
        surfaceBright = flat,
        surfaceContainerLowest = flat,
        surfaceContainerLow = flat,
        surfaceContainer = flat,
        surfaceContainerHigh = flat,
        surfaceContainerHighest = flat,
        // Tonal elevation works by blending surfaceTint over the surface beneath it, so leaving this
        // as primary would paint a coloured sheen straight back onto the black as soon as anything
        // elevated exists. Nothing in stage 1 is elevated; this is what keeps that true later.
        surfaceTint = flat,
        // surfaceVariant is deliberately absent: it fills components (tracks, chips) rather than
        // pages, and bleaching it would start eating the components this setting promises not to.
    )
}

private val SurfaceFade = tween<Color>(durationMillis = Motion.ColourMs)

/**
 * Dissolves the surface roles when they change, so flipping the setting fades the background instead
 * of snapping it.
 *
 * [animateColorAsState] starts *at* its target on first composition, so this animates only on a real
 * change — as long as the caller does not compose the theme before the stored setting has arrived. A
 * theme composed with a default and corrected a frame later would fade on every cold start, which is
 * why the setting has to be read before the first composition rather than collected into it.
 *
 * The animation recomposes everything reading [MaterialTheme] for its duration. That is not the
 * per-frame-read rule in CLAUDE.md being broken: it is bounded, and it only runs on a deliberate tap.
 */
@Composable
private fun ColorScheme.withAnimatedSurfaces(): ColorScheme = copy(
    background = animateColorAsState(background, SurfaceFade, label = "background").value,
    surface = animateColorAsState(surface, SurfaceFade, label = "surface").value,
    surfaceDim = animateColorAsState(surfaceDim, SurfaceFade, label = "surfaceDim").value,
    surfaceBright = animateColorAsState(surfaceBright, SurfaceFade, label = "surfaceBright").value,
    surfaceContainerLowest =
        animateColorAsState(surfaceContainerLowest, SurfaceFade, label = "containerLowest").value,
    surfaceContainerLow =
        animateColorAsState(surfaceContainerLow, SurfaceFade, label = "containerLow").value,
    surfaceContainer =
        animateColorAsState(surfaceContainer, SurfaceFade, label = "container").value,
    surfaceContainerHigh =
        animateColorAsState(surfaceContainerHigh, SurfaceFade, label = "containerHigh").value,
    surfaceContainerHighest =
        animateColorAsState(surfaceContainerHighest, SurfaceFade, label = "containerHighest").value,
    surfaceTint = animateColorAsState(surfaceTint, SurfaceFade, label = "surfaceTint").value,
)
