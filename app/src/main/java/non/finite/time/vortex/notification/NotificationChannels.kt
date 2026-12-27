package non.finite.time.vortex.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationManagerCompat
import non.finite.time.vortex.R

/**
 * The app's notification channels.
 *
 * Channels are mandatory from API 26 and minSdk *is* 26, so there is no version guard here and there
 * never will be — a notification posted to a missing channel is dropped silently, with nothing but a
 * log line to say so.
 *
 * Creating a channel is idempotent, so this runs on every process start rather than being remembered
 * anywhere. What is *not* idempotent is changing one: once a channel exists, the app can no longer
 * alter its importance, sound or vibration — only the user can, from system settings. Everything
 * below is therefore a one-shot decision, and revising it later means shipping a new channel id and
 * abandoning the old one.
 */
object NotificationChannels {

    /** The running/paused stopwatch. Stage 3. */
    const val STOPWATCH = "stopwatch"

    /** A goal was reached. Stage 5. */
    const val GOAL = "goal"

    const val SCREEN = "screen" // [s8b]

    /** [s8j] The screen tracker's notification, when it is allowed to pop up. */
    const val SCREEN_POP_UP = "screen_pop_up"

    /** Only where [COUNTDOWN_RING]'s service may not start: its sound is the channel's, the default. */
    const val COUNTDOWN_ALARM = "countdown_alarm"

    const val COUNTDOWN_RING = "countdown_ring"

    const val ALARM_RING = "alarm_ring"

    const val MISSED_ALARM = "missed_alarm"

    const val NEXT_ALARM = "next_alarm"

    fun createAll(context: Context) {
        val stopwatch = NotificationChannel(
            STOPWATCH,
            context.getString(R.string.channel_stopwatch_name),
            // LOW: present in the shade and the status bar, but silent and never a heads-up popup.
            // The stopwatch notification is a readout the user goes looking for, not an alert; it
            // would otherwise interrupt on every start. Stage 5's goal alerts want a *separate*
            // channel at DEFAULT or higher rather than a change here — see the note above.
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_stopwatch_description)
            // A number that is already on screen is not news, and a permanent badge on the launcher
            // icon for "a stopwatch exists" is noise.
            setShowBadge(false)
            // Deliberately readable on the lock screen: checking the elapsed time without unlocking
            // is most of the point of having the notification at all.
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val goal = NotificationChannel(
            GOAL,
            context.getString(R.string.channel_goal_name),
            // HIGH, and the opposite of the channel above on purpose. That one is a readout the user
            // goes looking for; this is an event, and the whole point of it is to reach someone who
            // is *not* looking at the phone (PLAN §13.8). Heads-up, with the channel's default sound
            // and vibration.
            //
            // A separate channel rather than a louder one, because the ongoing notification must stay
            // silent — sharing would make the stopwatch buzz on every pause — and because a channel's
            // importance cannot be changed once it exists. Two channels is also what gives the user
            // independent control: goal alerts can be silenced without losing the readout.
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_goal_description)
            // Unlike the stopwatch's, this one earns a badge: a goal reached while the phone was
            // face down is exactly the "something happened and you have not seen it" a badge means.
            setShowBadge(true)
            // Safe to show unlocked-screen content: the alert names a target the user chose, and
            // under a hidden clock (stage 7) it names nothing at all. See GoalNotification.
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // [s8b] The screen tracker's. Its own channel so it can be collapsed or quietened apart from
        // the stopwatch's — it is up for as long as tracking runs, which can be always. LOW, not MIN:
        // Android does not let a foreground service's notification sit lower than LOW.
        val screen = NotificationChannel(
            SCREEN,
            context.getString(R.string.channel_screen_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_screen_description)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // [s8j] The same notification as the channel above, on a channel allowed to pop up (PLAN
        // §16b.4) — the tracker posts on whichever its setting picks. A second channel rather than
        // raising the first, which only the user may do once it exists. HIGH is what earns a heads-up;
        // no sound and no vibration, because the pop-up is to be seen at the moment the phone is
        // already in hand, not heard across a room. Which posts alert at all is decided per post
        // (setOnlyAlertOnce), so this does not make every update pop.
        val screenPopUp = NotificationChannel(
            SCREEN_POP_UP,
            context.getString(R.string.channel_screen_pop_up_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_screen_pop_up_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // On the alarm stream, so it rings with the ringer silenced, as a clock app's alarm does. The
        // sound is the channel's and fixed once created; the user changes it in the system's settings.
        val countdownAlarm = NotificationChannel(
            COUNTDOWN_ALARM,
            context.getString(R.string.channel_countdown_alarm_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_countdown_alarm_description)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // An alarm going off. Silent and still: AlarmRingService plays each alarm's own sound and does
        // the shaking, which a channel could not — its sound is fixed once it exists. HIGH, which is
        // what lets the full-screen intent through, and a heads-up with the phone in use.
        val alarmRing = NotificationChannel(
            ALARM_RING,
            context.getString(R.string.channel_alarm_ring_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_alarm_ring_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // A countdown ringing with its own sound: silent and still for alarmRing's reason, the sound
        // and the shaking being CountdownRingService's. HIGH, for the heads-up.
        val countdownRing = NotificationChannel(
            COUNTDOWN_RING,
            context.getString(R.string.channel_countdown_ring_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_countdown_ring_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // An alarm that rang to no one. DEFAULT and silent: in the shade and on the lock screen, with
        // a badge, but no sound — the alarm itself was the sound, and this is only saying it happened.
        val missedAlarm = NotificationChannel(
            MISSED_ALARM,
            context.getString(R.string.channel_missed_alarm_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_missed_alarm_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        // LOW, the stopwatch's reason: a readout to look for, never a sound. MIN would hide it from
        // the status bar, which is where it stands in for the alarm icon.
        val nextAlarm = NotificationChannel(
            NEXT_ALARM,
            context.getString(R.string.channel_next_alarm_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_next_alarm_description)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        NotificationManagerCompat.from(context).createNotificationChannels(
            listOf(stopwatch, goal, screen, screenPopUp, countdownAlarm, countdownRing, alarmRing, missedAlarm, nextAlarm),
        )
    }
}
