package dev.xscrollguard

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import dev.xscrollguard.engine.GuardAlert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.system.exitProcess

/** The persistent "guard is alive" notification and the "guard is OFF" alert. */
class StatusNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, "Guard status", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "Guard is off", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun showRunning(text: String) {
        val dump = PendingIntent.getBroadcast(
            context, 1, Intent(context, DumpReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle("${context.getString(R.string.app_name)} is on")
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openSettings())
            .addAction(Notification.Action.Builder(null, "Dump screen in 3 s", dump).build())
            .build()
        notify(ID_STATUS, notification)
    }

    fun cancelRunning() = manager.cancel(ID_STATUS)

    fun showOff(alert: GuardAlert = GuardAlert.TURNED_OFF) {
        // Android leaves the running notification up when the guard's process ends.
        cancelRunning()
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle("${context.getString(R.string.app_name)} is off")
            .setContentText("Your apps are unguarded. ${alert.how}")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        notify(ID_OFF, notification)
    }

    fun clearOff() = manager.cancel(ID_OFF)

    private fun openSettings(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notify(id: Int, notification: Notification) {
        // Without POST_NOTIFICATIONS this is a silent no-op; settings asks for it.
        if (manager.areNotificationsEnabled()) manager.notify(id, notification)
    }

    private companion object {
        const val CHANNEL_STATUS = "status"
        const val CHANNEL_ALERT = "alert"
        const val ID_STATUS = 1
        const val ID_OFF = 2
    }
}

/**
 * Self-check of the service. A crash or an OEM quirk can silently turn an accessibility service off or
 * leave it on but stopped; a 15-minute inexact alarm notices and raises an alert, and [checkSoon]
 * notices sooner when the guard's process has ended.
 */
object GuardCheck {
    fun isServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val me = ComponentName(context, GuardService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    suspend fun run(context: Context) {
        // Android restarts a service it still holds as soon as its process starts, which may be just now.
        if (alert(context) == GuardAlert.STOPPED) delay(RETURN_MS)
        val notifier = StatusNotifier(context)
        alert(context)?.let(notifier::showOff) ?: notifier.clearOff()
    }

    private fun alert(context: Context) =
        GuardAlert.of(enabled = isServiceEnabled(context), running = GuardService.instance != null)

    /**
     * One check about a minute from now, in place of the last one asked for. The guard asks again before
     * it is due, so it only runs once the guard's process has ended. Running it starts that process,
     * which brings the service back ahead of Android's own wait: four times longer after each end, and
     * 30 minutes after a second native crash.
     */
    fun checkSoon(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + SOON_MS, checkIntent(context, 1))
    }

    /**
     * Makes a crash end this process without a report. At the second reported crash in a short time
     * Android shows "keeps stopping", and once that is closed it drops the service until the person
     * turns it off and on again. A process that just ends is started again. So Android's own handler,
     * which reports, is left out; the stack trace is in the system log by the time this runs.
     */
    @SuppressLint("DefaultUncaughtExceptionDelegation")
    fun endQuietlyOnCrash() = Thread.setDefaultUncaughtExceptionHandler { _, _ ->
        Process.killProcess(Process.myPid())
        exitProcess(10)
    }

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            checkIntent(context, 0),
        )
    }

    private fun checkIntent(context: Context, requestCode: Int) = PendingIntent.getBroadcast(
        context, requestCode,
        Intent(context, GuardCheckReceiver::class.java).setAction(ACTION_CHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    const val ACTION_CHECK = "dev.xscrollguard.CHECK"
    private const val SOON_MS = 60_000L
    private const val RETURN_MS = 5_000L
}

/** Runs the self-check on its alarms, after boot and after an app update. */
class GuardCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GuardCheck.ACTION_CHECK) GuardCheck.schedule(context)
        // The closures are deleted after 7 days even when the guard is off or nothing has closed since.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GuardCheck.run(context)
                SettingsStore(context).pruneClosures(System.currentTimeMillis())
            } finally {
                pending.finish()
            }
        }
    }
}

/** The notification's "Dump screen" button. */
class DumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardService.instance?.armDump(3_000L)
    }
}
