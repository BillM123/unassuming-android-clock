package non.finite.time.vortex.ui.alarm

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import non.finite.time.vortex.R
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The ring screen's backgrounds. **This file is the whole catalogue**, as RingLooks is the ring's: a
// background is an object below and an entry in [RingBackgrounds], and nothing outside names any of
// them but the default. Each says three things as the ringing goes on — how far the screen's colours
// are from night to day, how bright the screen is, and what it draws behind everything else.

/** Every background, in the order a picker offers them. */
internal val RingBackgrounds: List<RingBackground> = listOf(Plain, Light, Dark, Photo, NightToDay, Sunrise, Glow, NightToPhoto)

/** The phone's own light or dark, and nothing drawn: the ring screen as it always was. */
internal val DefaultRingBackground: RingBackground = Plain

/**
 * What a stored choice draws as: a key no build knows any more is the default, not an error. The
 * effects that were backgrounds ([RingEffects]) are still their night to day, in a snapshot written
 * before they moved.
 */
internal fun ringBackgroundFor(key: String?): RingBackground =
    RingBackgrounds.firstOrNull { it.key == key }
        ?: NightToDay.takeIf { RingEffects.any { it.key == key } }
        ?: DefaultRingBackground

/** Every effect, in the order a picker offers them, after none. */
internal val RingEffects: List<RingEffect> = listOf(Drift, Lava, Wallpaper)

/** Null is none. [background]: an effect stored as a background before they moved. */
internal fun ringEffectFor(key: String?, background: String? = null): RingEffect? =
    RingEffects.firstOrNull { it.key == (key ?: background) }

/** What moves over a background, in the alarm's colours, as the ringing goes on. */
internal interface RingEffect {
    /** Stored by this, so changing one is a migration; never shown. */
    val key: String

    @get:StringRes val labelRes: Int

    /** As [RingBackground.draw], drawn over the background. */
    fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long)
}

internal interface RingBackground {
    /** Stored by this, so changing one is a migration; never shown. */
    val key: String

    /** What a screen reader calls it in the picker. */
    @get:StringRes val labelRes: Int

    /**
     * [progress] runs 0 to 1 over the ringing, reaching 1 as it gives up. How far the screen's colours
     * are from the dark scheme (0) to the light (1); null for whichever the phone is in. [photoLight]
     * is [photoIsLight] of the alarm's photo, null while there is none.
     */
    fun dayness(progress: Float, photoLight: Boolean?): Float?

    /** The screen's brightness, 0 to 1; null leaves it the phone's. */
    fun brightness(progress: Float): Float? = null

    /** Whether [draw] reads `clockMs`: only then does the screen redraw every frame for it. */
    val moves: Boolean get() = false

    /** Whether [draw] shows the alarm's own photo, so choosing it first asks for one. */
    val wantsPhoto: Boolean get() = false

    /** One of the ways night turns into something else, which a picker offers a level down. */
    val transition: Boolean get() = false

    /**
     * Drawn behind the waves and the ring, over the scheme's background, in [scheme]'s colours.
     * [clockMs] is how long it has been ringing, held still while animations are off; [seed] is fixed
     * for one ring, so a random arrangement holds for its whole length. [photo] is the alarm's own,
     * if it has one, for a background that [wantsPhoto].
     */
    fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long, photo: ImageBitmap?) {}
}

private object Plain : RingBackground {
    override val key = "plain"
    override val labelRes = R.string.ring_background_plain
    override fun dayness(progress: Float, photoLight: Boolean?): Float? = null
}

/** Light whatever the phone's theme: for a wake-up screen that should not be a dark one. */
private object Light : RingBackground {
    override val key = "light"
    override val labelRes = R.string.ring_background_light
    override fun dayness(progress: Float, photoLight: Boolean?) = 1f
}

/** Dark whatever the phone's theme. */
private object Dark : RingBackground {
    override val key = "dark"
    override val labelRes = R.string.ring_background_dark
    override fun dayness(progress: Float, photoLight: Boolean?) = 0f
}

/** Night into day, the screen brightening with it, and nothing drawn: the ground an effect goes over. */
private object NightToDay : RingBackground {
    override val key = "dawn"
    override val labelRes = R.string.ring_background_dawn
    override val transition = true
    override fun dayness(progress: Float, photoLight: Boolean?) = dawn(progress)
    override fun brightness(progress: Float) = risingBrightness(progress)
}

/**
 * Night, and the alarm's photo coming up out of it, as [Photo] draws it by the end: a light photo
 * brings the light colours up with it, as day does; a dark one leaves the screen dark.
 */
private object NightToPhoto : RingBackground {
    override val key = "dawn-photo"
    override val labelRes = R.string.ring_background_dawn_photo
    override val transition = true
    override val wantsPhoto = true
    override fun dayness(progress: Float, photoLight: Boolean?) = if (photoLight == true) dawn(progress) else 0f
    override fun brightness(progress: Float) = risingBrightness(progress)
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long, photo: ImageBitmap?) {
        photo ?: return
        drawPhoto(photo, scheme, alpha = dawn(progress))
    }
}

/**
 * Night into morning, all of it together: light rising from the top, pink to gold to a light morning
 * blue, the screen brightening, and every colour on it passing from the dark scheme to the light.
 */
private object Sunrise : RingBackground {
    override val key = "sunrise"
    override val labelRes = R.string.ring_background_sunrise
    override val transition = true
    override fun dayness(progress: Float, photoLight: Boolean?) = dawn(progress)
    override fun brightness(progress: Float) = risingBrightness(progress)
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long, photo: ImageBitmap?) =
        risingLight(progress, sunriseColour(progress))
}

/** Sunrise's journey with the alarm's own colour for the light, for an alarm whose colour is chosen. */
private object Glow : RingBackground {
    override val key = "glow"
    override val labelRes = R.string.ring_background_glow
    override val transition = true
    override fun dayness(progress: Float, photoLight: Boolean?) = dawn(progress)
    override fun brightness(progress: Float) = risingBrightness(progress)
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long, photo: ImageBitmap?) =
        risingLight(progress, scheme.primary)
}

/**
 * Soft glows of the alarm's colours wandering the screen, gathering mass as it rings: a few small dim
 * ones at first, overlapping into most of the screen by the end. The container colours, because they
 * are deep in the night's scheme and pale in the day's — whatever is on the screen reads over them at
 * either end.
 */
private object Drift : RingEffect {
    override val key = "drift"
    override val labelRes = R.string.ring_background_drift
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long) {
        val mass = dawn(progress)
        val radius = size.maxDimension * (0.14f + 0.34f * mass)
        val alpha = 0.35f + 0.5f * mass
        val random = Random(seed)
        val seconds = clockMs / 1_000f
        listOf(scheme.primaryContainer, scheme.tertiaryContainer, scheme.secondaryContainer, scheme.primaryContainer)
            .forEach { colour ->
                val centre = Offset(size.width * wander(seconds, random), size.height * wander(seconds, random))
                drawCircle(
                    brush = Brush.radialGradient(listOf(colour.copy(alpha = alpha), colour.copy(alpha = 0f)), centre, radius),
                    radius = radius,
                    center = centre,
                )
            }
    }
}

/**
 * A lava lamp warming up over the ringing ([lavaLamp]): a still pool at first, blobs rising and joining
 * by the end. The wax in the container colours, as Drift's glows, for the same reason.
 */
private object Lava : RingEffect {
    override val key = "lava"
    override val labelRes = R.string.ring_background_lava
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long) =
        lavaLamp(dawn(progress), clockMs, seed, scheme.primaryContainer, scheme.tertiaryContainer)
}

/** Shapes in the alarm's colour scrolling up as a wallpaper would ([wallpaper]), filling in as it rings. */
private object Wallpaper : RingEffect {
    override val key = "wallpaper"
    override val labelRes = R.string.ring_effect_wallpaper
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long) =
        wallpaper(progress, clockMs, seed, scheme.primary, scheme.tertiary)
}

/**
 * The alarm's own photo, filling the screen, cropped rather than squeezed. Light or dark as the photo
 * is where things are read over it, with a veil of that background only there — round the clock,
 * and up from the bottom under the snooze button and the hint — so the photo is the photo elsewhere.
 * Before a photo has loaded, the plain screen, in the phone's light or dark.
 */
private object Photo : RingBackground {
    override val key = "photo"
    override val labelRes = R.string.ring_background_photo
    override val wantsPhoto = true
    override fun dayness(progress: Float, photoLight: Boolean?): Float? = photoLight?.let { if (it) 1f else 0f }
    override fun DrawScope.draw(progress: Float, scheme: ColorScheme, clockMs: Long, seed: Long, photo: ImageBitmap?) {
        photo ?: return
        drawPhoto(photo, scheme)
    }
}

/** [photo] covering the screen, under a veil of [scheme]'s background where things are read over it. */
private fun DrawScope.drawPhoto(photo: ImageBitmap, scheme: ColorScheme, alpha: Float = 1f) {
    drawCovering(photo, alpha)
    val veil = scheme.background
    drawRect(veil.copy(alpha = 0.2f))
    val clock = Offset(size.width / 2f, size.height * 0.42f)
    drawCircle(
        brush = Brush.radialGradient(listOf(veil.copy(alpha = 0.5f), veil.copy(alpha = 0f)), clock, size.width * 0.6f),
        radius = size.width * 0.6f,
        center = clock,
    )
    drawRect(
        brush = Brush.verticalGradient(listOf(veil.copy(alpha = 0f), veil.copy(alpha = 0.6f)), startY = size.height * 0.65f, endY = size.height),
    )
}

/**
 * Whether [photo] is light where the ring screen is read over it: the part of it a tall screen shows,
 * cropped as [drawCovering] crops, from the clock down — not a bright sky above it. Light enough is
 * the line the transitions turn their text dark at. Reads pixels: off the main thread.
 */
internal fun photoIsLight(photo: ImageBitmap): Boolean {
    val bitmap = photo.asAndroidBitmap()
    val shownWidth = minOf(bitmap.width, (bitmap.height * TallScreen).roundToInt()).coerceAtLeast(1)
    val shownHeight = minOf(bitmap.height, (bitmap.width / TallScreen).roundToInt()).coerceAtLeast(1)
    val shown = Bitmap.createBitmap(bitmap, (bitmap.width - shownWidth) / 2, (bitmap.height - shownHeight) / 2, shownWidth, shownHeight)
    val small = Bitmap.createScaledBitmap(shown, SampleColumns, SampleRows, true)
    var sum = 0f
    var count = 0
    for (y in (SampleRows * ReadFrom).toInt() until SampleRows) {
        for (x in 0 until SampleColumns) {
            sum += Color(small.getPixel(x, y)).luminance()
            count++
        }
    }
    return sum / count > MidLuminance
}

private const val TallScreen = 9f / 20f
/** Where the clock's veil begins, down the screen. */
private const val ReadFrom = 0.2f
private const val SampleColumns = 18
private const val SampleRows = 40

/** [image] over the whole of this, its middle kept and whatever overhangs the shape cut off. */
private fun DrawScope.drawCovering(image: ImageBitmap, alpha: Float = 1f) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val shown = IntSize((size.width / scale).roundToInt(), (size.height / scale).roundToInt())
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - shown.width) / 2, (image.height - shown.height) / 2),
        srcSize = shown,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
    )
}

/**
 * Where along one axis a glow is, 0 to 1: two slow swings of unrelated periods added, so its path
 * comes round again only after a very long time. Draws four numbers from [random] each call.
 */
private fun wander(seconds: Float, random: Random): Float {
    fun swing() = sin(2f * PI.toFloat() * (seconds / (DriftPeriodS * (0.7f + 0.6f * random.nextFloat())) + random.nextFloat()))
    return 0.5f + 0.3f * swing() + 0.15f * swing()
}

/** Roughly how long one glow takes to come back round, in seconds. */
private const val DriftPeriodS = 30f

/** Slow to begin and slow to finish, as a sky is: night lingers, then day comes on. */
private fun dawn(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** From dim — a dark room at night — to full. */
private fun risingBrightness(progress: Float) = BrightnessFloor + (1f - BrightnessFloor) * dawn(progress)

/** Pink, then gold, then a light morning blue, through the ringing. */
private fun sunriseColour(progress: Float): Color {
    val t = progress.coerceIn(0f, 1f)
    return when {
        t < 0.5f -> lerp(Dawn, Gold, t / 0.5f)
        else -> lerp(Gold, Morning, (t - 0.5f) / 0.5f)
    }
}

/** Light from the top edge, reaching further down and stronger as it rises. */
private fun DrawScope.risingLight(progress: Float, colour: Color) {
    val day = dawn(progress)
    val reach = size.height * (0.35f + 0.65f * day)
    drawRect(
        brush = Brush.verticalGradient(
            listOf(colour.copy(alpha = 0.25f + 0.5f * day), colour.copy(alpha = 0f)),
            startY = 0f,
            endY = reach,
        ),
    )
}

private const val BrightnessFloor = 0.08f
private val Dawn = Color(0xFFFF8FA8)
private val Gold = Color(0xFFFFC861)
private val Morning = Color(0xFFBEE0FF)

/**
 * Whether what is on the screen should take the day's colours: once the paint mixed [t] of the way
 * has passed the middle of what the eye sees as light — a luminance of 0.18, not half — the day's
 * dark text reads better on it than the night's light text.
 */
internal fun contentWants(night: ColorScheme, day: ColorScheme, t: Float): Float =
    if (lerp(night.background, day.background, t).luminance() > MidLuminance) 1f else 0f

private const val MidLuminance = 0.18f

/**
 * [night] and [day] mixed: the colours things are painted in [t] of the way from night to day, and
 * the colours drawn **on** them — text, icons, outlines — [content] of the way. Two numbers, because
 * mixed alike the two met in the same grey halfway and the time vanished from the screen; the caller
 * swaps the content over quickly, once the paint is light enough to need it ([contentWants]).
 */
internal fun lerpScheme(night: ColorScheme, day: ColorScheme, t: Float, content: Float = t): ColorScheme {
    if (t <= 0f && content <= 0f) return night
    if (t >= 1f && content >= 1f) return day
    fun mix(pick: ColorScheme.() -> Color) = lerp(night.pick(), day.pick(), t)
    fun on(pick: ColorScheme.() -> Color) = lerp(night.pick(), day.pick(), content)
    return night.copy(
        primary = mix { primary },
        onPrimary = on { onPrimary },
        primaryContainer = mix { primaryContainer },
        onPrimaryContainer = on { onPrimaryContainer },
        inversePrimary = mix { inversePrimary },
        secondary = mix { secondary },
        onSecondary = on { onSecondary },
        secondaryContainer = mix { secondaryContainer },
        onSecondaryContainer = on { onSecondaryContainer },
        tertiary = mix { tertiary },
        onTertiary = on { onTertiary },
        tertiaryContainer = mix { tertiaryContainer },
        onTertiaryContainer = on { onTertiaryContainer },
        background = mix { background },
        onBackground = on { onBackground },
        surface = mix { surface },
        onSurface = on { onSurface },
        surfaceVariant = mix { surfaceVariant },
        onSurfaceVariant = on { onSurfaceVariant },
        surfaceTint = mix { surfaceTint },
        inverseSurface = mix { inverseSurface },
        inverseOnSurface = on { inverseOnSurface },
        outline = on { outline },
        outlineVariant = on { outlineVariant },
        surfaceBright = mix { surfaceBright },
        surfaceDim = mix { surfaceDim },
        surfaceContainer = mix { surfaceContainer },
        surfaceContainerHigh = mix { surfaceContainerHigh },
        surfaceContainerHighest = mix { surfaceContainerHighest },
        surfaceContainerLow = mix { surfaceContainerLow },
        surfaceContainerLowest = mix { surfaceContainerLowest },
    )
}
