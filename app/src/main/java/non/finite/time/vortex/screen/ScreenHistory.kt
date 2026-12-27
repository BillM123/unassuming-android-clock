package non.finite.time.vortex.screen

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import non.finite.time.vortex.core.engine.RecordedScreenEvent
import non.finite.time.vortex.core.engine.ScreenEvent

/**
 * [s8i] Android's own record of the screen, for rebuilding what the tracker missed while it was dead
 * (PLAN §16b.3, step 3c).
 *
 * `UsageStatsManager` keeps screen and keyguard events whether or not this app is alive, behind the
 * **Usage access** permission — a special one the user grants on a system page, never a dialog, and
 * entirely optional here: without it a gap stays unknown, which is the honest floor.
 *
 * Its four event kinds are mapped onto the three broadcasts the live driver hears, so the rebuild
 * runs the live rule rather than a second one: interactive is `SCREEN_ON`, non-interactive is
 * `SCREEN_OFF`, and the keyguard going away is `USER_PRESENT` (the unlock). The keyguard *appearing*
 * means nothing to the tracker live either — the screen going off is what ends use — so it is dropped.
 */
class ScreenHistory(private val context: Context) {

    /** Whether the user has granted Usage access. Asked fresh each time; it can change at any moment. */
    fun permitted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val appOps = context.getSystemService(AppOpsManager::class.java)
        // [review] unsafeCheckOpNoThrow is API 29; on 28 it was a NoSuchMethodError on opening Settings.
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        // Default means "whatever the permission says" — some builds report that rather than an
        // explicit allow once the user has granted it on the system page.
        return mode == AppOpsManager.MODE_ALLOWED ||
            (mode == AppOpsManager.MODE_DEFAULT &&
                context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    /**
     * The screen events between two wall-clock instants, or null when they cannot be had — no
     * permission, too old an Android (the screen and keyguard kinds arrived in API 28), or any failure
     * at all. Null is "unknown", never "nothing happened": an empty list is a real answer, that the
     * screen did not change.
     */
    fun events(fromWallMs: Long, toWallMs: Long): List<RecordedScreenEvent>? {
        if (!permitted()) return null
        return try {
            val manager = context.getSystemService(UsageStatsManager::class.java)
            val raw = manager.queryEvents(fromWallMs, toWallMs)
            val event = UsageEvents.Event()
            buildList {
                while (raw.hasNextEvent()) {
                    raw.getNextEvent(event)
                    val mapped = when (event.eventType) {
                        UsageEvents.Event.SCREEN_INTERACTIVE -> ScreenEvent.SCREEN_ON
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> ScreenEvent.SCREEN_OFF
                        UsageEvents.Event.KEYGUARD_HIDDEN -> ScreenEvent.USER_PRESENT
                        else -> null
                    } ?: continue
                    add(RecordedScreenEvent(event.timeStamp, mapped))
                }
            }
        } catch (e: RuntimeException) {
            null
        }
    }

    companion object {
        /**
         * The system page where Usage access is granted. Aimed at this app where the platform allows
         * it, which saves the user hunting for it in a list; some builds ignore the data and show the
         * list anyway, which still works.
         */
        fun settingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null))
    }
}
