package non.finite.time.vortex.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import non.finite.time.vortex.core.model.Alarm
import non.finite.time.vortex.core.model.AlarmMath
import non.finite.time.vortex.core.model.TimerId
import org.json.JSONArray
import org.json.JSONObject

/**
 * The alarms, kept where they can be read **before the phone's first unlock** after a reboot (PLAN
 * §18.4.D, ringing before unlock). Everything else the app keeps — the database, DataStore, the copied
 * sounds until they moved — is in storage that opens only with the unlock, and an overnight update's
 * reboot left alarms with nothing to ring from until then.
 *
 * In the device's own storage rather than the user's: readable without the PIN by whoever holds the
 * phone and can read its storage. What is here is alarms' times, names, colours and sounds — the trade
 * every clock app makes. Rewritten whenever what can ring changes; never the source of truth while
 * unlocked, only what a locked phone has.
 */
class AlarmSnapshot(context: Context) {
    private val prefs: SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences("alarm-clock", Context.MODE_PRIVATE)

    /** One alarm, with what its ring needs besides its schedule. */
    data class Entry(val alarm: Alarm, val name: String?, val colour: Int?)

    /** What a locked phone rings from. */
    data class Contents(
        val entries: List<Entry>,
        /** The alarms' own "stop ringing after", not the countdown's. */
        val ringForMs: Long,
        val pureBackground: Boolean,
        val snoozeMs: Long,
        val risingVolume: Boolean,
        val finishTrack: Boolean,
        /** Off, no alarm asks for sums, whatever its own say. */
        val annoyingAlarms: Boolean = false,
        val photoColours: PhotoColours = PhotoColours.Always,
    )

    fun write(contents: Contents) {
        val alarms = JSONArray()
        contents.entries.forEach { (alarm, name, colour) ->
            alarms.put(
                JSONObject()
                    .put("id", alarm.id.value)
                    .put("hour", alarm.hour)
                    .put("minute", alarm.minute)
                    .put("days", daysMask(alarm.days))
                    .put("on", alarm.on)
                    .put("setAt", alarm.setAtWallMs)
                    .putOpt("ringtone", alarm.ringtone)
                    .putOpt("snoozedUntil", alarm.snoozedUntilWallMs)
                    .put("vibrate", alarm.vibrate)
                    .putOpt("look", alarm.ringLook)
                    .putOpt("background", alarm.background)
                    .putOpt("effect", alarm.effect)
                    .put("mathOn", alarm.math.on)
                    .put("mathDigits", alarm.math.digits)
                    .put("mathCount", alarm.math.count)
                    .put("mathOperations", operationsMask(alarm.math.operations))
                    .putOpt("winsAt", alarm.winsAtWallMs)
                    .putOpt("name", name)
                    .putOpt("colour", colour),
            )
        }
        prefs.edit()
            .putString(KeyAlarms, alarms.toString())
            .putLong(KeyRingFor, contents.ringForMs)
            .putBoolean(KeyPure, contents.pureBackground)
            .putLong(KeySnooze, contents.snoozeMs)
            .putBoolean(KeyRising, contents.risingVolume)
            .putBoolean(KeyFinish, contents.finishTrack)
            .putBoolean(KeyAnnoying, contents.annoyingAlarms)
            .putString(KeyPhotoColours, contents.photoColours.name)
            .apply()
    }

    /** Null before anything was written, or if what is there cannot be read. */
    fun read(): Contents? {
        val stored = prefs.getString(KeyAlarms, null) ?: return null
        return try {
            val alarms = JSONArray(stored)
            val entries = (0 until alarms.length()).map { i ->
                val o = alarms.getJSONObject(i)
                Entry(
                    alarm = Alarm(
                        id = TimerId(o.getString("id")),
                        hour = o.getInt("hour"),
                        minute = o.getInt("minute"),
                        days = daysOf(o.getInt("days")),
                        on = o.getBoolean("on"),
                        setAtWallMs = o.getLong("setAt"),
                        ringtone = o.optString("ringtone").takeIf { o.has("ringtone") },
                        snoozedUntilWallMs = if (o.has("snoozedUntil")) o.getLong("snoozedUntil") else null,
                        vibrate = o.optBoolean("vibrate", true),
                        ringLook = o.optString("look").takeIf { o.has("look") },
                        background = o.optString("background").takeIf { o.has("background") },
                        effect = o.optString("effect").takeIf { o.has("effect") },
                        math = AlarmMath(
                            on = o.optBoolean("mathOn", false),
                            digits = o.optInt("mathDigits", AlarmMath().digits),
                            count = o.optInt("mathCount", AlarmMath().count),
                            operations = operationsOf(o.optInt("mathOperations", operationsMask(AlarmMath().operations))),
                        ),
                        winsAtWallMs = if (o.has("winsAt")) o.getLong("winsAt") else null,
                    ),
                    name = o.optString("name").takeIf { o.has("name") },
                    colour = if (o.has("colour")) o.getInt("colour") else null,
                )
            }
            val defaults = Settings()
            Contents(
                entries = entries,
                ringForMs = prefs.getLong(KeyRingFor, defaults.alarmRingForMs),
                pureBackground = prefs.getBoolean(KeyPure, defaults.pureBackground),
                snoozeMs = prefs.getLong(KeySnooze, defaults.snoozeMs),
                risingVolume = prefs.getBoolean(KeyRising, defaults.risingVolume),
                finishTrack = prefs.getBoolean(KeyFinish, defaults.finishTrack),
                annoyingAlarms = prefs.getBoolean(KeyAnnoying, defaults.annoyingAlarms),
                photoColours = PhotoColours.entries.firstOrNull { it.name == prefs.getString(KeyPhotoColours, null) }
                    ?: defaults.photoColours,
            )
        } catch (e: Exception) {
            Log.w(TAG, "alarm snapshot unreadable", e)
            null
        }
    }

    /**
     * The ring the alarm clock has armed, written down so a ring that never came — the phone was off —
     * is known for missed when the app next starts: (when, which alarms), or null once rung. Here
     * rather than in DataStore so a locked phone can tell too.
     */
    fun armedRing(): Pair<Long, List<TimerId>>? {
        if (!prefs.contains(KeyArmedAt)) return null
        return prefs.getLong(KeyArmedAt, 0L) to prefs.getStringSet(KeyArmedIds, emptySet()).orEmpty().map(::TimerId)
    }

    fun setArmedRing(atWallMs: Long?, ids: List<TimerId>) {
        prefs.edit().apply {
            if (atWallMs == null) {
                remove(KeyArmedAt)
                remove(KeyArmedIds)
            } else {
                putLong(KeyArmedAt, atWallMs)
                putStringSet(KeyArmedIds, ids.map { it.value }.toSet())
            }
        }.apply()
    }

    /**
     * Snoozes made while locked, by alarm: the database cannot take them until the unlock, and the
     * locked phone's alarm clock rings them meanwhile. Apart from [write]'s alarms, which the unlocked
     * app rewrites from the database before it has taken these.
     */
    fun addPendingSnooze(ids: List<TimerId>, untilWallMs: Long) {
        val pending = prefs.getStringSet(KeyPending, emptySet()).orEmpty() + ids.map { "${it.value}$PendingSeparator$untilWallMs" }
        prefs.edit().putStringSet(KeyPending, pending).apply()
    }

    /** Each alarm's latest pending snooze. */
    fun pendingSnoozes(): Map<TimerId, Long> =
        prefs.getStringSet(KeyPending, emptySet()).orEmpty().mapNotNull { entry ->
            val split = entry.lastIndexOf(PendingSeparator)
            entry.substring(split + 1).toLongOrNull()?.let { TimerId(entry.substring(0, split)) to it }
        }.groupBy({ it.first }, { it.second }).mapValues { (_, untils) -> untils.max() }

    /** The pending snoozes, handed over once: what [pendingSnoozes] gave, then gone. */
    fun takePendingSnoozes(): Map<TimerId, Long> = pendingSnoozes().also { prefs.edit().remove(KeyPending).apply() }

    /**
     * How many times in a row these alarms have rung out unanswered and snoozed themselves. Here, in
     * the device's storage, so the count survives the process and holds on a locked phone; the most of
     * any of them, since alarms ringing together are one ring.
     */
    fun autoSnoozes(ids: List<TimerId>): Int = autoSnoozeCounts().filterKeys { it in ids }.values.maxOrNull() ?: 0

    fun setAutoSnoozes(ids: List<TimerId>, count: Int) {
        val kept = autoSnoozeCounts().filterKeys { it !in ids } + if (count > 0) ids.associateWith { count } else emptyMap()
        prefs.edit().putStringSet(KeyAutoSnoozes, kept.map { (id, n) -> "${id.value}$PendingSeparator$n" }.toSet()).apply()
    }

    private fun autoSnoozeCounts(): Map<TimerId, Int> =
        prefs.getStringSet(KeyAutoSnoozes, emptySet()).orEmpty().mapNotNull { entry ->
            val split = entry.lastIndexOf(PendingSeparator)
            entry.substring(split + 1).toIntOrNull()?.let { TimerId(entry.substring(0, split)) to it }
        }.toMap()

    /** [read], with the snoozes made while locked laid over it: what a locked phone rings from. */
    fun readWithSnoozes(): Contents? {
        val contents = read() ?: return null
        val pending = pendingSnoozes()
        if (pending.isEmpty()) return contents
        return contents.copy(
            entries = contents.entries.map { entry ->
                val until = pending[entry.alarm.id] ?: return@map entry
                entry.copy(alarm = entry.alarm.copy(snoozedUntilWallMs = maxOf(entry.alarm.snoozedUntilWallMs ?: 0L, until)))
            },
        )
    }

    companion object {
        /** What can ring now, with what each needs to: the snapshot's contents, from the settings. */
        fun contentsOf(settings: Settings) = Contents(
            entries = settings.ringingAlarms.map { Entry(it, settings.names[it.id], settings.colours[it.id]) },
            ringForMs = settings.alarmRingForMs,
            pureBackground = settings.pureBackground,
            snoozeMs = settings.snoozeMs,
            risingVolume = settings.risingVolume,
            finishTrack = settings.finishTrack,
            annoyingAlarms = settings.annoyingAlarms,
            photoColours = settings.photoColours,
        )

        private const val TAG = "AlarmSnapshot"
        private const val KeyAlarms = "alarms"
        private const val KeyRingFor = "ring_for_ms"
        private const val KeyPure = "pure_background"
        private const val KeySnooze = "snooze_ms"
        private const val KeyRising = "rising_volume"
        private const val KeyFinish = "finish_track"
        private const val KeyAnnoying = "annoying_alarms"
        private const val KeyPhotoColours = "photo_colours"
        private const val KeyAutoSnoozes = "auto_snoozes"
        private const val KeyArmedAt = "armed_at"
        private const val KeyArmedIds = "armed_ids"
        private const val KeyPending = "pending_snoozes"
        private const val PendingSeparator = '@'
    }
}
