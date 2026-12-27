package non.finite.time.vortex.ui.alarm

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A lava lamp warming up. At [heat] 0 the wax is a pool along the bottom, barely stirring; as it heats,
 * blobs wake out of the pool, rise further, slow near the top and sink back, joining one another and the
 * pool as they pass. Where everything is follows from [clockMs] and [seed] alone.
 */
internal fun DrawScope.lavaLamp(heat: Float, clockMs: Long, seed: Long, waxA: Color, waxB: Color) {
    val random = Random(seed)
    val seconds = clockMs / 1_000f
    val depth = size.height * (0.07f + 0.03f * heat)
    val surface = size.height - depth
    val travel = (surface - size.height * 0.1f) * (0.2f + 0.8f * heat)
    val blobs = FloatArray(BlobCount * 4)
    for (i in 0 until BlobCount) {
        // The same draws for every blob whatever the heat, or the arrangement would reshuffle as it warms.
        val period = 28f + 22f * random.nextFloat()
        val phase = random.nextFloat()
        val home = 0.15f + 0.7f * random.nextFloat()
        val swayPhase = random.nextFloat()
        val bulk = 0.07f + 0.06f * random.nextFloat()
        // Two are up from the start; the rest wake one by one as it heats, growing out of the pool.
        val wakesAt = (i - 1).coerceAtLeast(0) / BlobCount.toFloat()
        val awake = ((heat - wakesAt + WakeSpan) / WakeSpan).coerceIn(0f, 1f)
        val radius = size.minDimension * bulk * awake * (0.8f + 0.2f * heat)
        // A cosine, so it lingers at the bottom and the top and moves quickest in between, as wax does.
        val rise = 0.5f - 0.5f * cos(Tau * (seconds / period + phase))
        blobs[i * 4] = size.width * (home + 0.07f * sin(Tau * (seconds / (period * 1.6f) + swayPhase)))
        blobs[i * 4 + 1] = surface + radius * 0.5f - rise * travel
        blobs[i * 4 + 2] = radius
        blobs[i * 4 + 3] = (i % 2).toFloat()
    }
    val wave = depth * 0.25f
    val wavePhase = Tau * seconds / 40f
    val joined = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        with(LavaShader) { draw(blobs, surface, depth, wave, wavePhase, waxA, waxB) }
    if (!joined) softLava(blobs, surface, waxA, waxB)
}

/**
 * Below Android 13 there is no shader to join the wax with: each blob is drawn alone, soft-edged, over a
 * pool that is a plain band. The same lamp, moving the same way, only never merging.
 */
private fun DrawScope.softLava(blobs: FloatArray, surface: Float, waxA: Color, waxB: Color) {
    drawRect(
        brush = Brush.verticalGradient(listOf(waxA.copy(alpha = 0f), waxA), startY = surface - size.height * 0.03f, endY = surface),
        topLeft = Offset(0f, surface - size.height * 0.03f),
    )
    for (i in 0 until BlobCount) {
        val radius = blobs[i * 4 + 2]
        if (radius <= 0f) continue
        val colour = if (blobs[i * 4 + 3] > 0.5f) waxB else waxA
        val centre = Offset(blobs[i * 4], blobs[i * 4 + 1])
        drawCircle(
            brush = Brush.radialGradient(0.8f to colour, 1f to colour.copy(alpha = 0f), center = centre, radius = radius),
            radius = radius,
            center = centre,
        )
    }
}

/**
 * The wax as one liquid: every blob and the pool add to a field, and the wax is wherever the field passes
 * 1, so two blobs nearing each other swell into a neck before they touch. A faint warmth just outside the
 * edge; the colour is each blob's own, blended by how much of the field it is.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LavaShader {
    // Compiled on the phone, not by the build: a shader the phone's compiler refuses must cost the ring
    // screen its merging, never the screen itself. Null once it has failed, so it fails only once.
    private var shader: RuntimeShader? = runCatching { RuntimeShader(
        """
        uniform float4 blobs[$BlobCount];
        uniform float4 pool;
        layout(color) uniform half4 waxA;
        layout(color) uniform half4 waxB;

        half4 main(float2 p) {
            float field = 0.0;
            float towardB = 0.0;
            for (int i = 0; i < $BlobCount; i++) {
                float2 d = p - blobs[i].xy;
                float w = blobs[i].z * blobs[i].z / max(dot(d, d), 1.0);
                field += w;
                towardB += w * blobs[i].w;
            }
            // The pool: a field falling away above a wavy line out of sight below the bottom edge.
            float line = pool.x + 2.0 * pool.y + pool.z * sin(p.x * 0.004 + pool.w);
            float above = max(line - p.y, 1.0);
            field += (2.0 * pool.y) * (2.0 * pool.y) / (above * above);
            half4 wax = mix(waxA, waxB, half(towardB / max(field, 0.0001)));
            float body = smoothstep(0.9, 1.1, field);
            float warmth = 0.2 * smoothstep(0.35, 0.9, field);
            half a = half(max(body, warmth));
            return half4(wax.rgb * a, a);
        }
        """.trimIndent(),
    ) }.onFailure { Log.w("LavaLamp", "shader refused", it) }.getOrNull()
    private val brush = shader?.let { ShaderBrush(it) }

    /** False if there is no shader to draw with; the caller draws the soft lamp instead. */
    fun DrawScope.draw(blobs: FloatArray, surface: Float, depth: Float, wave: Float, wavePhase: Float, waxA: Color, waxB: Color): Boolean {
        val shader = shader ?: return false
        val brush = brush ?: return false
        return runCatching {
            shader.setFloatUniform("blobs", blobs)
            // The line sits twice the depth below the surface and reaches as far, so the field is 1 at
            // the surface — and still strong just above it, so a blob near the pool draws out a neck to it.
            shader.setFloatUniform("pool", surface, depth, wave, wavePhase)
            shader.setColorUniform("waxA", waxA.toArgb())
            shader.setColorUniform("waxB", waxB.toArgb())
            drawRect(brush)
        }.onFailure {
            Log.w("LavaLamp", "shader refused its uniforms", it)
            this@LavaShader.shader = null
        }.isSuccess
    }
}

private const val BlobCount = 8
private const val WakeSpan = 0.15f
private const val Tau = 2f * PI.toFloat()
