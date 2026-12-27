package non.finite.time.vortex.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import non.finite.time.vortex.R
import non.finite.time.vortex.core.model.Alarm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Alarm sounds of the user's own, kept as copies in the app's storage.
 *
 * A copy rather than a link to the original, because what an app hands over when asked for audio is
 * usually lent for as long as the asking screen lives: by the next morning the alarm could not read
 * it, and the ring would fall back to the default without a word. A copy plays whatever happens to
 * the original, after a reboot, and with no storage permission.
 */
object AlarmSounds {

    /**
     * In the device's storage, not the user's, so a sound of one's own plays before the first unlock
     * after a reboot, as the alarm does ([AlarmSnapshot]) — the same trade.
     */
    private fun dir(context: Context) = File(context.createDeviceProtectedStorageContext().filesDir, "alarm-sounds")

    /** Where copies were kept before, readable only once unlocked. */
    private fun oldDir(context: Context) = File(context.filesDir, "alarm-sounds")

    /**
     * Moves copies kept where they were before into [dir], once, and points their alarms there: an
     * alarm whose sound stayed behind would ring the default on a locked phone.
     */
    suspend fun moveToDeviceStorage(context: Context, alarms: List<Alarm>, store: AlarmStore) =
        withContext(Dispatchers.IO) {
            val old = oldDir(context)
            if (!old.isDirectory) return@withContext
            val target = dir(context).apply { mkdirs() }
            alarms.forEach { alarm ->
                val uri = alarm.ringtone?.let(Uri::parse)?.takeIf { it.scheme == "file" } ?: return@forEach
                val file = uri.path?.let(::File)?.takeIf { it.parentFile == old && it.exists() } ?: return@forEach
                val moved = File(target, file.name)
                val done = file.renameTo(moved) || runCatching { file.copyTo(moved, overwrite = true); file.delete() }.isSuccess
                if (done) store.setSound(alarm.id, Uri.fromFile(moved).toString(), alarm.ringtoneTitle, alarm.ringtoneArtist)
            }
            // What is left belonged to no alarm.
            old.listFiles()?.forEach { it.delete() }
            old.delete()
        }

    /**
     * A copy of ours made again for another alarm, so each keeps its own file and letting one go never
     * takes another's away; anything else, a system sound or a grant, is given back as it is. Null if
     * the copy could not be made.
     */
    suspend fun copyFor(context: Context, stored: String): String? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(stored)
        val file = uri.path?.let(::File)
        if (uri.scheme != "file" || file == null || (file.parentFile != dir(context) && file.parentFile != oldDir(context))) {
            return@withContext stored
        }
        try {
            // A new prefix in place of the old, so the name [describe] falls back on stays the same.
            val rest = file.name.drop(8).takeIf { it.startsWith('_') || it.startsWith('.') } ?: "_${file.name}"
            val copy = File(dir(context).apply { mkdirs() }, UUID.randomUUID().toString().take(8) + rest)
            file.copyTo(copy)
            Uri.fromFile(copy).toString()
        } catch (e: Exception) {
            Log.w(TAG, "could not copy $stored", e)
            null
        }
    }

    /**
     * Copies [uri] in, and gives back what an alarm stores to play it; null if it could not be read.
     * The copy keeps the original's name after a short prefix, for [describe] when the file has no
     * title of its own.
     */
    suspend fun copyIn(context: Context, uri: Uri, systemSound: Boolean = false): String? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val extension = resolver.getType(uri)
                ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                ?: "audio"
            // A system sound's name is the one its picker showed: MIUI's themes name the file, and tag
            // it, with an id.
            val shown = if (systemSound) systemTitle(context, uri) else null
            val name = (shown ?: runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { row ->
                    if (row.moveToFirst()) row.getString(0)?.substringBeforeLast('.') else null
                }
            }.getOrNull())?.takeIf(::meaningful)?.replace(Regex("[^\\p{L}\\p{N} ._()-]"), "")?.take(80)
            val stem = UUID.randomUUID().toString().take(8) + (name?.takeIf { it.isNotBlank() }?.let { "_$it" } ?: "")
            val file = File(dir(context).apply { mkdirs() }, "$stem.$extension")
            val copied = resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            if (copied == null || copied == 0L) {
                file.delete()
                return@withContext null
            }
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            Log.w(TAG, "could not copy $uri", e)
            null
        }
    }

    /**
     * Nothing plays [stored] any more ([releaseUnplayed]): a copy of ours is deleted, and a grant on
     * another app's file handed back, since an app may hold only so many. A system sound is left alone.
     */
    suspend fun release(context: Context, stored: String): Unit = withContext(Dispatchers.IO) {
        val uri = Uri.parse(stored)
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return@withContext
            if (file.parentFile == dir(context) || file.parentFile == oldDir(context)) file.delete()
            return@withContext
        }
        val held = context.contentResolver.persistedUriPermissions.any { it.uri == uri }
        if (held) runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /**
     * An app that can hand over a sound, and the request that asks it directly. [key] is its component,
     * flattened, as the default is stored by; [icon] drawn ahead, so listing costs nothing on the
     * main thread.
     */
    class Source(val key: String, val label: String, val icon: Bitmap, val ask: Intent)

    @Volatile private var known: List<Source>? = null

    /**
     * Every app that says it hands over audio, each once, by name: files ([Intent.ACTION_GET_CONTENT],
     * for audio or for anything) and tracks ([Intent.ACTION_PICK]). Listed by the app rather than by
     * Android's chooser, which on MIUI left out every file app but the system's. Gathered once per
     * process, icons and all, and the screen asks early so the list is there by the time it is opened.
     */
    suspend fun sources(context: Context): List<Source> = known ?: gather(context).also { known = it }

    private suspend fun gather(context: Context): List<Source> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val asks = listOf(
            Intent(Intent.ACTION_GET_CONTENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE),
            Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),
            Intent(Intent.ACTION_PICK, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI),
        )
        val seen = mutableSetOf(context.packageName)
        asks.flatMap { ask ->
            pm.queryIntentActivities(ask, PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { found ->
                val activity = found.activityInfo ?: return@mapNotNull null
                if (!seen.add(activity.packageName)) return@mapNotNull null
                // The audio ask even of an app found by the "anything" one, so it opens on sounds.
                val direct = (if (ask.type == "*/*") asks.first() else ask).let(::Intent)
                    .setClassName(activity.packageName, activity.name)
                Source(
                    key = ComponentName(activity.packageName, activity.name).flattenToString(),
                    label = found.loadLabel(pm).toString(),
                    icon = found.loadIcon(pm).toBitmap(IconPx, IconPx),
                    ask = direct,
                )
            }
        }.sortedBy { it.label.lowercase() }
    }

    /** What a sound is called, and by whom, when the file says. */
    data class Described(val title: String, val artist: String?)

    /**
     * What an alarm's sound is, for showing: the file's own title and artist where it has them, else
     * the name it was copied under, else the system's name for a system sound.
     */
    suspend fun describe(context: Context, stored: String?): Described = withContext(Dispatchers.IO) {
        val uri = stored?.let(Uri::parse) ?: return@withContext defaultSound(context)
        val retriever = MediaMetadataRetriever()
        val (title, artist) = try {
            if (uri.scheme == "file") retriever.setDataSource(uri.path) else retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) to
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        } catch (e: Exception) {
            null to null
        } finally {
            runCatching { retriever.release() }
        }
        val named = if (uri.scheme == "file") {
            uri.lastPathSegment?.substringBeforeLast('.')?.substringAfter('_', missingDelimiterValue = "")?.takeIf { it.isNotBlank() }
        } else {
            systemTitle(context, uri)
        }
        Described(
            title?.takeIf(::meaningful) ?: named?.takeIf(::meaningful) ?: context.getString(R.string.sound_untitled),
            artist?.takeIf(::meaningful),
        )
    }

    @Volatile private var defaultName: Described? = null

    /**
     * The phone's default alarm sound, which no alarm stores the name of — it is the phone's to change —
     * so it is read once per process instead.
     */
    private fun defaultSound(context: Context): Described = defaultName ?: Described(
        systemTitle(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)) ?: context.getString(R.string.sound_default),
        null,
    ).also { defaultName = it }

    private fun systemTitle(context: Context, uri: Uri): String? =
        runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()?.takeIf(::meaningful)

    /** Not blank, and not an id: a name of only digits is a provider's row, not a title. */
    private fun meaningful(name: String): Boolean = name.isNotBlank() && !name.all { it.isDigit() || it.isWhitespace() }

    private const val TAG = "AlarmSounds"
    private const val IconPx = 96
}
