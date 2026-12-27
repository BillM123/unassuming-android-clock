@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package non.finite.time.vortex.ui.alarm

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.graphics.shapes.Morph
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A wallpaper of Material shapes scrolling up, slightly tilted, each wandering a little in its cell,
 * turning and now and then morphing into another. Rows are filled as they come in at the bottom, more
 * fully as it rings, so the screen crowds from below until every cell has a shape. The turning falls
 * into the beads' beat and the morphs into one pulse as [progress] goes on: scattered at first, together
 * by the end. Everything follows from [clockMs], [progress] and [seed] alone.
 */
internal fun DrawScope.wallpaper(progress: Float, clockMs: Long, seed: Long, ink: Color, accent: Color) {
    val cell = size.width / Columns
    val tilt = Tilt * PI.toFloat() / 180f
    val halfWidth = (size.width * abs(cos(tilt)) + size.height * abs(sin(tilt))) / 2f + cell
    val halfHeight = (size.width * abs(sin(tilt)) + size.height * abs(cos(tilt))) / 2f + cell
    val scrolled = clockMs / ScrollCellMs.toFloat()
    val coherence = smooth(progress)
    val beat = 360f * (clockMs % TurnMs) / TurnMs
    val columns = ceil(halfWidth / cell).toInt()
    val firstRow = floor(scrolled - halfHeight / cell).toInt()
    val lastRow = ceil(scrolled + halfHeight / cell).toInt()
    val seconds = clockMs / 1_000f
    val shapes = WallpaperShapes.paths
    rotate(Tilt, center) {
        for (row in firstRow..lastRow) {
            val y = (row - scrolled) * cell
            // Where the row was when it came in at the bottom, in the ringing's progress: it keeps the fill it was born with.
            val rise = ((halfHeight - y) / (2f * halfHeight)).coerceIn(0f, 1f)
            val bornAt = (progress - rise * CrossShare).coerceIn(0f, 1f)
            val fill = FillStart + (1f + GrowSoft - FillStart) * smooth(bornAt)
            val brick = if (row and 1 == 0) 0f else 0.5f
            for (column in -columns..columns) {
                val grown = ((fill - unit(seed, row, column, 0)) / GrowSoft).coerceIn(0f, 1f)
                if (grown <= 0f) continue
                fun pick(salt: Int) = unit(seed, row, column, salt)

                val x = (column + brick) * cell
                val wanderX = Wander * sin(2f * PI.toFloat() * (seconds / (WanderS * (0.7f + 0.6f * pick(1))) + pick(2)))
                val wanderY = Wander * sin(2f * PI.toFloat() * (seconds / (WanderS * (0.7f + 0.6f * pick(3))) + pick(4)))
                val centre = Offset(
                    center.x + x + cell * (Nudge * (2f * pick(5) - 1f) + wanderX),
                    center.y + y + cell * (Nudge * (2f * pick(6) - 1f) + wanderY),
                )
                val extent = cell * (SizeMin + (SizeMax - SizeMin) * pick(7)) * grown

                // Its own pace while the alarm is young, the beat's once it has fallen in.
                val sync = ((coherence * (1f + SyncSoft) - pick(8)) / SyncSoft).coerceIn(0f, 1f)
                val own = 360f * pick(9) + OwnSwing * sin(2f * PI.toFloat() * (seconds / (SwingS * (0.7f + 0.6f * pick(10))) + pick(11)))
                val angle = beat + own * (1f - sync)

                // Morph moments every pulse, each cell's scattered across a pulse at first and gathered onto it by the end.
                val local = (clockMs - (1f - coherence) * pick(12) * PulseMs) / PulseMs.toDouble()
                val pulse = floor(local).toLong()
                val into = ((local - pulse) / MorphShare).toFloat().coerceIn(0f, 1f)
                val flip = if (pick(13) < 0.5f) 1L else 0L
                fun shapeAt(at: Long) = WallpaperShapes.pick(((at + flip) and 1L).toInt(), unit(seed, row, column, Salts + at.toInt()))
                val to = shapeAt(pulse)
                val path = if (into >= 1f) {
                    shapes[to]
                } else {
                    WallpaperShapes.morph(shapeAt(pulse - 1), to).toPath(smooth(into), WallpaperShapes.scratch)
                }
                val colour = if (pick(15) < AccentShare) accent else ink
                withTransform({
                    translate(centre.x, centre.y)
                    rotate(angle, pivot = Offset.Zero)
                    scale(extent, extent, pivot = Offset.Zero)
                    translate(-0.5f, -0.5f)
                }) {
                    drawPath(path, colour.copy(alpha = colour.alpha * Alpha))
                }
            }
        }
    }
}

/**
 * The shapes, normalised to a unit square, and the morphs between them. Mostly round, by numbers alone:
 * the odd ones are a third of the list. Paths are drawn on the main thread only; the morphs are built
 * on a thread of their own from the first use, and on the spot for any not reached yet.
 */
private object WallpaperShapes {
    private val polygons = listOf(
        MaterialShapes.Cookie4Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie7Sided,
        MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Clover4Leaf,
        MaterialShapes.Clover8Leaf, MaterialShapes.Flower, MaterialShapes.Puffy,
        MaterialShapes.PuffyDiamond, MaterialShapes.Sunny, MaterialShapes.VerySunny,
        MaterialShapes.SoftBurst,
        MaterialShapes.Oval, MaterialShapes.Triangle, MaterialShapes.Arrow,
        MaterialShapes.Pentagon, MaterialShapes.Ghostish, MaterialShapes.Heart,
    )
    private val morphs = AtomicReferenceArray<Morph>(polygons.size * polygons.size)
    val paths: List<Path> = polygons.map { Morph(it, it).toPath(0f, Path()) }
    val scratch = Path()

    init {
        thread(isDaemon = true, name = "wallpaperMorphs") {
            for (from in polygons.indices) for (to in polygons.indices) if (from != to) morph(from, to)
        }
    }

    /**
     * One of [half]'s shapes, the even places in the list or the odd, at [unit] of the way through it.
     * A cell takes the halves in turns, so a pick is never the shape it already has.
     */
    fun pick(half: Int, unit: Float): Int {
        val count = (polygons.size - half + 1) / 2
        return half + 2 * (unit * count).toInt().coerceAtMost(count - 1)
    }

    fun morph(from: Int, to: Int): Morph {
        val at = from * polygons.size + to
        return morphs.get(at) ?: Morph(polygons[from], polygons[to]).also { morphs.compareAndSet(at, null, it) }
    }
}

/** A number in 0 until 1 fixed by its arguments: a cell's own draws, without a Random per cell per frame. */
private fun unit(seed: Long, row: Int, column: Int, salt: Int): Float {
    var z = seed + row * -7046029254386353131L + column * 0x632BE59BD9B4E019L + salt * 0x2545F4914F6CDD1DL
    z = (z xor (z ushr 30)) * -4658895280553007687L
    z = (z xor (z ushr 27)) * -7723592293110705685L
    z = z xor (z ushr 31)
    return (z ushr 40).toFloat() / (1 shl 24)
}

private fun smooth(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private const val Columns = 5
private const val Tilt = -10f
private const val ScrollCellMs = 5_000L
/** How much of the ringing a row takes to cross the screen, near enough. */
private const val CrossShare = 0.1f
private const val FillStart = 0.2f
/** How far past a cell's draw the fill has to be for its shape to have grown in full. */
private const val GrowSoft = 0.08f
private const val Nudge = 0.12f
private const val Wander = 0.06f
private const val WanderS = 9f
private const val SizeMin = 0.46f
private const val SizeMax = 0.6f
private const val SyncSoft = 0.2f
private const val OwnSwing = 90f
private const val SwingS = 7f
private const val PulseMs = TurnMs / 3
private const val MorphShare = 0.45
private const val AccentShare = 0.1f
private const val Alpha = 0.24f
/** Where a cell's draws for its pulses start, clear of its fixed ones. */
private const val Salts = 100
