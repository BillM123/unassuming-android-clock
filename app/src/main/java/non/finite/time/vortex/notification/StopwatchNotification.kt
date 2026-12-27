package non.finite.time.vortex.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import non.finite.time.vortex.MainActivity
import non.finite.time.vortex.R
import non.finite.time.vortex.core.engine.DualDisplay
import non.finite.time.vortex.core.model.StopwatchId
import non.finite.time.vortex.ui.stopwatch.OBSCURED_TIME
import non.finite.time.vortex.ui.stopwatch.formatAddStep
import non.finite.time.vortex.ui.stopwatch.formatElapsedCoarse

/**
 * Turns a [NotificationModel] into the thing the system draws. The single place that knows what the
 * notification looks like.
 *
 * On resolution: the counting digits are rendered by the system in the notification's *timestamp*
 * slot — the small text at the top corner — because that is the only field `setUsesChronometer`
 * drives. The standard template offers no way to put a live-updating number in the large content
 * area, and the alternatives are a `RemoteViews` custom layout (a lot of fragility for one number) or
 * re-posting the notification once a second, which is the battery cost this whole design exists to
 * avoid. Android 16's promoted-ongoing "Live Updates" treatment is the real answer, and is a later
 * look.
 */
object StopwatchNotification {

    /**
     * Stage 1 shows one stopwatch, so one id. Stage 6 needs one notification per running stopwatch
     * (or one summary — undecided, PLAN §6), at which point this becomes a function of [StopwatchId].
     */
    const val ID = 1

    /**
     * The dual stopwatch's notification, when it is not the one holding the service up.
     *
     * The foreground-service notification keeps [ID] whatever it is showing (see [StopwatchService]),
     * so this is only used in the both-running case. Stage 6 turns these two constants into a
     * function of [StopwatchId]; two kinds is not yet enough to justify one.
     */
    const val PAIR_ID = 2

    /** [s8b] The screen tracker's, when it is not the one in the foreground slot. Same rule as [PAIR_ID]. */
    const val SCREEN_ID = 3

    /** The countdown's, when it is not the one in the foreground slot. Same rule as [PAIR_ID]. */
    const val COUNTDOWN_ID = 6

    /**
     * What to show while the answer is not known yet.
     *
     * A foreground service must post its notification within five seconds of starting or the system
     * kills the process, and a service restarted after a process kill may well beat the database read
     * that says what the stopwatch was doing. Rather than guess — "Paused at 00:00" would be a
     * plausible-looking lie — this states plainly that it is still working it out, and is replaced by
     * the real thing a moment later.
     *
     * No buttons: there is nothing yet to press them on.
     */
    fun placeholder(context: Context): Notification =
        NotificationCompat.Builder(context, NotificationChannels.STOPWATCH)
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(context.getString(R.string.notification_restoring))
            .setContentIntent(openAppIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    fun build(
        context: Context,
        model: NotificationModel,
        stopwatchId: StopwatchId = StopwatchId.DEFAULT,
        /**
         * [s8j] Whether this post may alert — pop up, on a channel that allows it. Passed by the
         * caller rather than read off the model, because the same model is posted again whenever
         * another kind changes, and only its first post is the pop-up (see StopwatchService).
         */
        alert: Boolean = false,
    ): Notification {
        // [s8b] The tracker has its own channel and says which side of the screen it is on rather
        // than the app's name. Everything else about an ongoing readout is shared. [s8j] Two channels,
        // the same notification: the pop-up setting picks.
        val screen = model as? NotificationModel.ScreenRunning
        val countdown = model is NotificationModel.CountdownRunning || model is NotificationModel.CountdownPaused
        val builder = NotificationCompat.Builder(
            context,
            when {
                screen == null -> NotificationChannels.STOPWATCH
                screen.popUp -> NotificationChannels.SCREEN_POP_UP
                else -> NotificationChannels.SCREEN
            },
        )
            .setSmallIcon(R.drawable.ic_stopwatch_notification)
            .setContentTitle(
                context.getString(
                    when {
                        countdown -> R.string.notification_countdown_label
                        screen == null -> R.string.notification_title
                        screen.screenOn -> R.string.notification_screen_on
                        else -> R.string.notification_screen_off
                    },
                ),
            )
            .setContentIntent(openAppIntent(context))
        // What swipe does. Only reachable from API 33, where an ongoing foreground-service
        // notification became dismissible; below that it never fires. The stopwatch is untouched
        // either way — this records that the user does not want to look at it, nothing more.
        // [s8b] None for the tracker: its notification is not suppressible (see
        // screenNotificationModel), so a swipe has nothing to record and it returns on the next post.
        if (screen == null) {
            builder.setDeleteIntent(
                ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_DISMISS, stopwatchId),
            )
        }
        builder
            // Sorts above ordinary notifications and marks this as state rather than an event. Below
            // API 33 it also makes the notification undismissable; from 33 the user may swipe it away
            // regardless, and the service keeps running when they do.
            .setOngoing(true)
            // The notification is re-posted on every state change. Without this, each one would be
            // treated as a fresh alert. [s8j] Except the one post that is meant to be.
            .setOnlyAlertOnce(!alert)
            // [popfix] And every post on the pop-up channel that is *not* the pop-up is silenced
            // outright. setOnlyAlertOnce only quiets an update to a notification already showing, and
            // the tracker's is not always one: the service moves it between the foreground slot and
            // its own id whenever the stopwatch's notification leaves or returns (a swipe, reopening
            // the app), and each move is a fresh post — which, on a HIGH channel, popped. The app
            // already knew those posts were not alerts; this is what tells Android. NotificationCompat
            // silences by putting the post in a group of its own, which may change where it sits in
            // the shade (accepted, 2026-10-12).
            .apply { if (screen?.popUp == true && !alert) setSilent(true) }
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            // Readable on the lock screen, matching the channel default: checking the time without
            // unlocking is most of the point.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // From API 31 a foreground service's notification is withheld for ~10 seconds by default,
            // so that short-lived services never flash one up. A stopwatch notification that appears
            // ten seconds after you press start looks broken.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // The one presentational lever the platform offers for an ongoing notification: the colour
            // becomes the background rather than just tinting the icon. Only honoured for foreground
            // service notifications. Left off for now — undecided whether the solid block is right
            // for this app, and it cannot be judged without looking at it. Re-enable both lines
            // together, plus the androidx.core.content.ContextCompat import;
            // R.color.notification_accent exists for them.
            // .setColorized(true)
            // .setColor(ContextCompat.getColor(context, R.color.notification_accent))

        // Each action carries its own glyph rather than a shared clock: the icon has to say what the
        // *button* does. Note these are invisible on a phone — since API 24 the standard template
        // renders actions as text only — but they are what Wear OS, Android Auto and some third-party
        // shades draw, so they are worth the small files.
        if (model is NotificationModel.ScreenRunning) {
            // [s8b] One button, and it is a reset (PLAN §16) — the word "stop" says so, and it goes
            // through the tracker so both counters end together.
            builder.addAction(
                R.drawable.ic_action_reset,
                context.getString(R.string.action_stop_tracking),
                ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_STOP_TRACKING, stopwatchId),
            )
        } else if (countdown) {
            // Its own toggle rather than ACTION_TOGGLE, which would resume it logged as a stopwatch's
            // run. Stop is the alarm's: a reset either way.
            val step = (model as? NotificationModel.CountdownRunning)?.addStepMs
                ?: (model as NotificationModel.CountdownPaused).addStepMs
            builder
                .addAction(
                    R.drawable.ic_action_resume,
                    formatAddStep(step),
                    ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_COUNTDOWN_ADD, stopwatchId),
                )
                .addAction(
                    if (model.isRunning) R.drawable.ic_action_pause else R.drawable.ic_action_resume,
                    context.getString(if (model.isRunning) R.string.action_pause else R.string.action_resume),
                    ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_COUNTDOWN_TOGGLE, stopwatchId),
                )
                .addAction(
                    R.drawable.ic_action_reset,
                    context.getString(R.string.action_stop),
                    ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_COUNTDOWN_STOP, stopwatchId),
                )
        } else if (model is NotificationModel.PairRunning) {
            // A pair's play/pause is a handover, and its reset has to reach both members (PLAN
            // §12.1). Neither is expressible as the single stopwatch's buttons pointed at one id,
            // which is why these are their own actions rather than the same two with a different
            // extra.
            builder
                .addAction(
                    R.drawable.ic_action_swap,
                    context.getString(R.string.action_swap),
                    ActionReceiver.pendingIntent(
                        context,
                        ActionReceiver.ACTION_SWAP,
                        stopwatchId,
                    ),
                )
                .addAction(
                    R.drawable.ic_action_reset,
                    context.getString(R.string.action_reset),
                    ActionReceiver.pendingIntent(
                        context,
                        ActionReceiver.ACTION_PAIR_RESET,
                        stopwatchId,
                    ),
                )
        } else {
            builder
                .addAction(
                    // Asks whether the stopwatch is running, not which shape the model is: an
                    // obscured stopwatch is running too, and a Pause button reading "Resume" would be
                    // a bug the compiler is happy with.
                    if (model.isRunning) R.drawable.ic_action_pause
                    else R.drawable.ic_action_resume,
                    context.getString(
                        if (model.isRunning) R.string.action_pause else R.string.action_resume,
                    ),
                    ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_TOGGLE, stopwatchId),
                )
                .addAction(
                    R.drawable.ic_action_reset,
                    context.getString(R.string.action_reset),
                    ActionReceiver.pendingIntent(context, ActionReceiver.ACTION_RESET, stopwatchId),
                )
        }

        when (model) {
            is NotificationModel.Running -> builder
                .setContentText(context.getString(R.string.notification_running))
                // The whole trick: hand the system an origin and let it draw the digits in its own
                // process. Posted once, never updated. See NotificationModel.Running.
                .setWhen(model.originWallMs)
                .setUsesChronometer(true)
                .setShowWhen(true)

            is NotificationModel.Paused -> builder
                .setContentText(
                    context.getString(
                        R.string.notification_paused,
                        formatElapsedCoarse(model.elapsedMs),
                    ),
                )
                // Nothing is counting, so there is nothing to count. Both flags are set explicitly
                // rather than left alone because NotificationCompat.Builder instances are not reused
                // here, but the pairing is the kind of thing that rots quietly if it is implicit.
                .setUsesChronometer(false)
                .setShowWhen(false)

            // Running, but the user asked not to be told how far along it is. The chronometer is the
            // thing being turned off — it is not a slot the system owns, it is what makes the system
            // draw setWhen as a counter rather than as a timestamp — so switching it off simply
            // leaves our own text in the content area. Cheaper than the visible case: nothing is
            // counting, so this is posted once and never again for the whole run.
            // The pair, and the reason the chronometer survives the extra number: only the resting
            // member's value is written here, and a resting member is not counting. The system draws
            // the one that is.
            is NotificationModel.PairRunning -> builder
                .setContentText(
                    context.getString(
                        // The wording follows the mode, not just the number (PLAN §12.2): in reset
                        // mode this is a stretch the other member has finished, and "at" would read
                        // as where it stands now — the accumulated claim the mode switched off.
                        when (model.display) {
                            DualDisplay.ACCUMULATED -> R.string.notification_pair_running
                            DualDisplay.CURRENT_SEGMENT -> R.string.notification_pair_running_reset
                        },
                        formatElapsedCoarse(model.restingMs),
                    ),
                )
                .setWhen(model.originWallMs)
                .setUsesChronometer(true)
                .setShowWhen(true)

            NotificationModel.RunningObscured -> builder
                .setContentText(
                    context.getString(R.string.notification_running_obscured, OBSCURED_TIME),
                )
                .setUsesChronometer(false)
                .setShowWhen(false)

            // The system counts down to zero; at zero the controller withdraws this before it can go
            // negative, and the alarm takes its place.
            // The finish as a time of day, a label (§1.1). Always 24-hour, the user's call.
            is NotificationModel.CountdownRunning -> builder
                .setContentText(
                    context.getString(
                        R.string.notification_countdown_running,
                        if (model.obscured) OBSCURED_TIME
                        else DateFormat.format("HH:mm", model.endsAtWallMs).toString(),
                    ),
                )
                .apply {
                    if (model.obscured) {
                        setUsesChronometer(false)
                        setShowWhen(false)
                    } else {
                        setWhen(model.endsAtWallMs)
                        setUsesChronometer(true)
                        setChronometerCountDown(true)
                        setShowWhen(true)
                    }
                }

            is NotificationModel.CountdownPaused -> builder
                .setContentText(
                    context.getString(R.string.notification_countdown_paused, formatElapsedCoarse(model.remainingMs)),
                )
                .setUsesChronometer(false)
                .setShowWhen(false)

            // [s8b] The pair's trick again: the system counts the side holding the baton, and the
            // only number written is the other side's, which is frozen until the next handover.
            is NotificationModel.ScreenRunning -> builder
                .apply {
                    model.restingMs?.let { resting ->
                        // The resting side is the other one, so "on" here means the screen *was* on.
                        val text = when (model.display) {
                            DualDisplay.CURRENT_SEGMENT ->
                                if (model.screenOn) R.string.notification_screen_was_off
                                else R.string.notification_screen_was_on
                            DualDisplay.ACCUMULATED ->
                                if (model.screenOn) R.string.notification_screen_off_total
                                else R.string.notification_screen_on_total
                        }
                        setContentText(context.getString(text, formatElapsedCoarse(resting)))
                    }
                    if (model.obscured) {
                        // [s8d] The resting line stays: that stretch is over, and it is the thing the
                        // tracker exists to say (PLAN §16b.2). Only the running side goes, and its
                        // symbols take the header slot the chronometer would have counted in.
                        setSubText(OBSCURED_TIME)
                        setUsesChronometer(false)
                        setShowWhen(false)
                    } else {
                        setWhen(model.originWallMs)
                        setUsesChronometer(true)
                        setShowWhen(true)
                    }
                }
        }

        return builder.build()
    }

}

/**
 * Tapping the body opens the app.
 *
 * Straight to the activity, deliberately: since API 31 a notification may not reach a receiver or
 * service that then starts an activity ("trampolining"), and the launch is silently dropped if it
 * tries.
 *
 * File-level and `internal` rather than private to the object above, because stage 5's goal alert
 * wants the same intent — and it *is* the same intent, not a detail of the stopwatch notification.
 */
internal fun openAppIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
        // Bring the existing task forward rather than stacking a second copy of the screen on top
        // of the one the user already has open.
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
