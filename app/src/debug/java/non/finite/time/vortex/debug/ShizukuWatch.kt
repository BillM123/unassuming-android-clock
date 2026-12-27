package non.finite.time.vortex.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.Log
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Experiment: does a Shizuku user service outlive a force stop of the app that started it?
 *
 * ```
 * adb shell am broadcast -a non.finite.time.vortex.WATCH \
 *     -n non.finite.time.vortex/.debug.ShizukuWatchReceiver     # start (asks Shizuku the first time)
 * adb shell am broadcast -a non.finite.time.vortex.UNWATCH \
 *     -n non.finite.time.vortex/.debug.ShizukuWatchReceiver     # stop
 * adb logcat -s ShizukuWatch
 * ```
 */
class ShizukuWatchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REVIVED) {
            // Starting the process is the whole point: the container arms the alarm on start.
            Log.i(TAG, "revived by the watcher")
            return
        }
        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        var done = false
        val finish = {
            if (!done) {
                done = true
                pending.finish()
            }
        }
        main.postDelayed(finish, 8_000)

        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, WatchService::class.java.name))
            .daemon(true)
            .processNameSuffix("watch")
            .debuggable(true)
            .version(2)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                Log.i(TAG, "connected to the watch service")
                finish()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.i(TAG, "disconnected from the watch service")
            }
        }

        fun act() {
            when (intent.action) {
                ACTION_WATCH -> {
                    Log.i(TAG, "binding (daemon)")
                    Shizuku.bindUserService(args, connection)
                }
                ACTION_UNWATCH -> {
                    Shizuku.unbindUserService(args, connection, true)
                    Log.i(TAG, "unbound and asked it to stop")
                    finish()
                }
            }
        }

        Shizuku.addBinderReceivedListenerSticky(object : Shizuku.OnBinderReceivedListener {
            override fun onBinderReceived() {
                Shizuku.removeBinderReceivedListener(this)
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    act()
                } else {
                    Shizuku.addRequestPermissionResultListener(object : Shizuku.OnRequestPermissionResultListener {
                        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                            Shizuku.removeRequestPermissionResultListener(this)
                            Log.i(TAG, "permission ${if (grantResult == PackageManager.PERMISSION_GRANTED) "granted" else "denied"}")
                            if (grantResult == PackageManager.PERMISSION_GRANTED) act() else finish()
                        }
                    })
                    Log.i(TAG, "asking Shizuku for permission")
                    Shizuku.requestPermission(1)
                }
            }
        })
    }

    private companion object {
        const val ACTION_WATCH = "non.finite.time.vortex.WATCH"
        const val ACTION_UNWATCH = "non.finite.time.vortex.UNWATCH"
        const val ACTION_REVIVED = "non.finite.time.vortex.REVIVED"
    }
}

/**
 * Runs inside Shizuku, as `shell`, not as the app. Only says it is alive and whether the app is
 * marked stopped, every five seconds.
 */
class WatchService(context: Context) : Binder() {

    init {
        Log.i(TAG, "watch service up, uid ${android.os.Process.myUid()} pid ${android.os.Process.myPid()}")
        val packages = context.packageManager
        thread(isDaemon = true, name = "watch") {
            while (true) {
                val stopped = runCatching {
                    packages.getApplicationInfo(TARGET, 0).flags and ApplicationInfo.FLAG_STOPPED != 0
                }.getOrElse { "unknown (${it.message})" }
                Log.i(TAG, "alive; $TARGET stopped=$stopped")
                if (stopped == true) revive()
                Thread.sleep(5_000)
            }
        }
    }

    /** -f 32 is FLAG_INCLUDE_STOPPED_PACKAGES: without it a stopped app gets no broadcast at all. */
    private fun revive() {
        val exit = Runtime.getRuntime().exec(
            arrayOf("am", "broadcast", "-f", "32", "-a", "$TARGET.REVIVED", "-n", "$TARGET/.debug.ShizukuWatchReceiver"),
        ).waitFor()
        Log.i(TAG, "sent revive, am exited $exit")
    }

    // Shizuku's destroy transaction, sent by unbindUserService(remove = true).
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == DESTROY) {
            Log.i(TAG, "watch service stopping")
            exitProcess(0)
        }
        return super.onTransact(code, data, reply, flags)
    }

    private companion object {
        const val DESTROY = 16777115
        const val TARGET = "non.finite.time.vortex"
    }
}

private const val TAG = "ShizukuWatch"
