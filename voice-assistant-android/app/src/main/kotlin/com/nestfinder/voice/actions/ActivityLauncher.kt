package com.nestfinder.voice.actions

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.nestfinder.voice.R
import com.nestfinder.voice.util.PermissionKind

/**
 * Starts other apps' activities. Android 10+ blocks background activity starts, so when the assistant is
 * running hands-free (UI not visible) and the app has no overlay window, it posts a tap-to-open notification
 * instead of failing silently.
 */
class ActivityLauncher(private val context: Context) {
    var uiVisible: Boolean = false

    enum class Outcome { STARTED, NOTIFIED, NOT_FOUND, BLOCKED }

    fun canResolve(intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()

    fun start(intent: Intent, notificationTitle: String): Outcome {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val mayLaunchDirectly = uiVisible || Settings.canDrawOverlays(context)
        if (!mayLaunchDirectly) return notify(intent, notificationTitle)
        return try {
            context.startActivity(intent)
            Outcome.STARTED
        } catch (_: ActivityNotFoundException) {
            Outcome.NOT_FOUND
        } catch (_: SecurityException) {
            Outcome.BLOCKED
        }
    }

    private fun notify(intent: Intent, title: String): Outcome {
        if (!PermissionKind.NOTIFICATIONS.isGranted(context)) return Outcome.BLOCKED
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_launch_name), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = context.getString(R.string.channel_launch_desc) },
        )
        val pi = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(title)
            .setContentText("Tap to continue")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build())
        return Outcome.NOTIFIED
    }

    private companion object {
        const val CHANNEL = "assistant_actions"
        const val NOTIFICATION_ID = 3003
    }
}
