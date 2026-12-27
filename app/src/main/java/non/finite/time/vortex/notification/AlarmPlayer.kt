package non.finite.time.vortex.notification

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log

/**
 * A timer's ringing sound, played by the app rather than by a notification channel, whose sound is
 * fixed once the channel is made while each timer has its own.
 */
internal object AlarmPlayer {

    /**
     * [uri] (null: none of its own), else the phone's default alarm sound, else its ringtone, so a
     * sound since deleted, or one the app may no longer read, still rings something.
     */
    fun start(context: Context, uri: Uri?, volume: Float = 1f): MediaPlayer? =
        play(context, uri, volume)
            ?: play(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), volume)
            ?: play(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), volume)

    fun stop(player: MediaPlayer?) {
        player?.run {
            runCatching { stop() }
            release()
        }
    }

    /** Looping on the alarm stream, so it sounds with the ringer silenced as a clock's alarm does. */
    private fun play(context: Context, uri: Uri?, volume: Float): MediaPlayer? {
        uri ?: return null
        return try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(context, uri)
                isLooping = true
                setVolume(volume, volume)
                prepare()
                start()
            }
        } catch (e: Exception) {
            // A sound since deleted, or one the app may no longer read: the next choice down.
            Log.w(TAG, "could not play $uri", e)
            null
        }
    }

    private const val TAG = "AlarmPlayer"
}
