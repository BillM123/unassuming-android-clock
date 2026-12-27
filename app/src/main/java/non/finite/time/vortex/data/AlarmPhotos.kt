package non.finite.time.vortex.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import non.finite.time.vortex.core.model.TimerId
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Ring-screen photos of the user's own, one per alarm, kept as copies as [AlarmSounds] keeps sounds and
 * for the same reasons — and in the same device storage, so the photo shows before the first unlock.
 *
 * Kept **scaled to the screen**, not as picked: a phone photo is tens of megabytes decoded, and the
 * ring screen would decode it at the moment it has to appear. The file is named by the alarm, so the
 * alarm's row stores only that it has a photo, and its colour is derived from the file rather than
 * stored beside it, where the two could part.
 */
object AlarmPhotos {

    private fun dir(context: Context) = File(context.createDeviceProtectedStorageContext().filesDir, "alarm-photos")

    private fun file(context: Context, id: TimerId) = File(dir(context), "${id.value}.jpg")

    private val changes = MutableStateFlow(0)

    /** Moves on whenever a photo is copied in or forgotten, so whatever shows one loads it again. */
    val version: StateFlow<Int> = changes

    /**
     * Copies [uri] in as [id]'s photo, replacing any before it, and gives back its colour ([seedOf]);
     * null, and the old photo kept, if it could not be read.
     */
    suspend fun copyIn(context: Context, id: TimerId, uri: Uri): Int? = withContext(Dispatchers.IO) {
        try {
            val picture = decode(context, uri) ?: return@withContext null
            val target = file(context, id)
            target.parentFile?.mkdirs()
            // Written aside and moved over, so a ring starting mid-write never reads half a photo.
            val partial = File(target.parentFile, "${id.value}.partial")
            partial.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            picture.recycle()
            if (!partial.renameTo(target)) {
                partial.delete()
                return@withContext null
            }
            changes.update { it + 1 }
            seedFromFile(target)
        } catch (e: Exception) {
            Log.w(TAG, "could not copy $uri", e)
            null
        }
    }

    /** [id]'s photo with its longer side at most [maxSide] (roughly), or null if it has none. */
    suspend fun load(context: Context, id: TimerId, maxSide: Int = Int.MAX_VALUE): Bitmap? = withContext(Dispatchers.IO) {
        val target = file(context, id)
        if (!target.exists()) return@withContext null
        runCatching { decodeFile(target, maxSide) }.onFailure { Log.w(TAG, "could not read $target", it) }.getOrNull()
    }

    /**
     * The seed colour [id]'s photo gives, or null with no photo. Always read from the stored file, at
     * one size: the colour chosen when the photo was picked has to be the very one the colour strip
     * offers back afterwards, or the swatch would not show as chosen.
     */
    suspend fun seedOf(context: Context, id: TimerId): Int? = withContext(Dispatchers.IO) {
        file(context, id).takeIf { it.exists() }?.let { runCatching { seedFromFile(it) }.getOrNull() }
    }

    /** [from]'s photo as [to]'s too, for a duplicated alarm (PLAN §22); nothing if [from] has none. */
    suspend fun copy(context: Context, from: TimerId, to: TimerId) = withContext(Dispatchers.IO) {
        val source = file(context, from)
        if (!source.exists()) return@withContext
        runCatching { source.copyTo(file(context, to), overwrite = true) }
            .onSuccess { changes.update { it + 1 } }
            .onFailure { Log.w(TAG, "could not copy $source", it) }
    }

    /** A deleted alarm's photo, which nothing will show again. */
    suspend fun forget(context: Context, id: TimerId): Unit = withContext(Dispatchers.IO) {
        if (file(context, id).delete()) changes.update { it + 1 }
    }

    /**
     * The main colour, as Android finds one in a wallpaper: the photo shrunk, its colours gathered and
     * scored for how well each would seed a scheme. A photo with nothing colourful in it gets the
     * scorer's fallback, a plain blue.
     */
    private fun seedFromFile(file: File): Int? {
        val small = decodeFile(file, SeedSide) ?: return null
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        small.recycle()
        return Score.score(QuantizerCelebi.quantize(pixels, 128)).firstOrNull()
    }

    /**
     * The picked photo, upright, at the size it is kept: just big enough to cover the screen held the
     * way the photo is, as the ring screen shows it cropped. Covering both ways round would keep a
     * phone photo near full size. Software pixels, since a hardware bitmap cannot be written out.
     */
    private fun decode(context: Context, uri: Uri): Bitmap? {
        val metrics = context.resources.displayMetrics
        val long = max(metrics.widthPixels, metrics.heightPixels)
        val short = min(metrics.widthPixels, metrics.heightPixels)
        fun scaleFor(width: Int, height: Int): Float {
            val (across, along) = if (height >= width) short to long else long to short
            return min(1f, max(across.toFloat() / width, along.toFloat() / height))
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val scale = scaleFor(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            // Before Android 9, without the camera's rotation: a photo taken sideways shows sideways.
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            val scale = scaleFor(bounds.outWidth, bounds.outHeight)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(scale) }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    }

    private fun decodeFile(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        val scale = min(1f, maxSide.toFloat() / max(bounds.outWidth, bounds.outHeight))
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sampleSize(scale) })
    }

    /** The largest power of two that shrinks no further than [scale] asks. */
    private fun sampleSize(scale: Float): Int {
        var sample = 1
        while (scale * sample * 2 <= 1f) sample *= 2
        return sample
    }

    private const val SeedSide = 128
    private const val TAG = "AlarmPhotos"
}
