package com.mirrordiscipline.tracker.monitor

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mirrordiscipline.tracker.MainActivity
import com.mirrordiscipline.tracker.R

object Notifier {
    const val REMINDERS = "reminders"
    private const val MONITOR = "monitor"
    private const val ALERTS = "alerts"
    private const val ALERT_ID = 3
    const val MONITOR_ID = 1

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // HIGH importance lets reminders appear as a heads-up banner. It is a normal notification, not an overlay.
        manager.createNotificationChannel(
            NotificationChannel(REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Your own messages, sent when a trigger fires"
                enableVibration(true)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(ALERTS, "Problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Tells you if MIRROR stopped monitoring and could not restart itself"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(MONITOR, "Monitoring status", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Required by Android while MIRROR watches for selected apps"
                setShowBadge(false)
            }
        )
    }

    private fun openMirror(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    fun monitorNotification(context: Context): Notification =
        NotificationCompat.Builder(context, MONITOR)
            .setSmallIcon(R.drawable.ic_stat_mirror)
            .setContentTitle("MIRROR is watching your selected apps")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openMirror(context))
            .build()

    /** Tells the user that monitoring has stopped. Tapping it opens MIRROR, which restarts monitoring. */
    @SuppressLint("MissingPermission")
    fun postStoppedAlert(context: Context) {
        createChannels(context)
        if (!Permissions.notifications(context)) return
        val notification = NotificationCompat.Builder(context, ALERTS)
            .setSmallIcon(R.drawable.ic_stat_mirror)
            .setContentTitle("MIRROR stopped monitoring")
            .setContentText("Android stopped it. Tap to open MIRROR and restart it.")
            .setAutoCancel(true)
            .setContentIntent(openMirror(context))
            .build()
        try { NotificationManagerCompat.from(context).notify(ALERT_ID, notification) } catch (e: SecurityException) { }
    }

    fun clearStoppedAlert(context: Context) = NotificationManagerCompat.from(context).cancel(ALERT_ID)

    /** Returns false if Android will not show it, so the engine does not count it as sent. */
    @SuppressLint("MissingPermission")
    fun postReminder(context: Context, key: String, title: String, text: String): Boolean {
        createChannels(context)
        if (!Permissions.notifications(context)) return false
        val notification = NotificationCompat.Builder(context, REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_mirror)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openMirror(context))
            .build()
        return try {
            val manager = NotificationManagerCompat.from(context)
            // One notification per app. Removing the old one first makes a repeat alert again.
            manager.cancel(key, 2)
            manager.notify(key, 2, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}
