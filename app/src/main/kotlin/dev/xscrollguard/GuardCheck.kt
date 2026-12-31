package dev.xscrollguard

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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

    fun showOff() {
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle("${context.getString(R.string.app_name)} is off")
            .setContentText("Your apps are unguarded. Tap to turn the accessibility service back on.")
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
 * Self-check of the service's enabled state. A crash or an OEM quirk can silently turn an
 * accessibility service off; a 15-minute inexact alarm notices and raises an alert.
 */
object GuardCheck {
    fun isServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val me = ComponentName(context, GuardService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun run(context: Context) {
        val notifier = StatusNotifier(context)
        if (isServiceEnabled(context)) notifier.clearOff() else notifier.showOff()
    }

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, GuardCheckReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarm.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pending,
        )
    }

    const val ACTION_CHECK = "dev.xscrollguard.CHECK"
}

/** Runs the self-check on its alarm, after boot and after an app update. */
class GuardCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GuardCheck.ACTION_CHECK) GuardCheck.schedule(context)
        GuardCheck.run(context)
        // The closures are deleted after 7 days even when the guard is off or nothing has closed since.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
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
