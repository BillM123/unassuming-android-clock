package non.finite.time.vortex.data

import android.content.Context
import android.net.Uri
import non.finite.time.vortex.core.model.TimerId
import non.finite.time.vortex.data.db.TimerDao

/**
 * The files behind timers' settings: sounds and photos of the user's own. The stores call these as they
 * change what points at a file, always **after** the change is saved, so nothing is ever left pointing
 * at a file already gone.
 */
interface TimerFiles {
    /** A copy of [stored] for another timer, or [stored] itself if it is no file of ours; null if it failed. */
    suspend fun copySound(stored: String): String?

    /** Nothing plays [stored] any more. */
    suspend fun releaseSound(stored: String)

    /** Keeps [photo] as [id]'s, and gives back its colour; null, with nothing changed, if it is unreadable. */
    suspend fun keepPhoto(id: TimerId, photo: Uri): Int?

    suspend fun copyPhoto(from: TimerId, to: TimerId)

    suspend fun forgetPhoto(id: TimerId)
}

class StoredTimerFiles(private val context: Context) : TimerFiles {
    override suspend fun copySound(stored: String) = AlarmSounds.copyFor(context, stored)
    override suspend fun releaseSound(stored: String) = AlarmSounds.release(context, stored)
    override suspend fun keepPhoto(id: TimerId, photo: Uri) = AlarmPhotos.copyIn(context, id, photo)
    override suspend fun copyPhoto(from: TimerId, to: TimerId) = AlarmPhotos.copy(context, from, to)
    override suspend fun forgetPhoto(id: TimerId) = AlarmPhotos.forget(context, id)
}

/** [stored] let go, unless an alarm or a countdown still plays it: a group's members can share a sound. */
internal suspend fun TimerFiles.releaseUnplayed(stored: String?, timers: TimerDao) {
    if (stored != null && timers.playing(stored) == 0) releaseSound(stored)
}
