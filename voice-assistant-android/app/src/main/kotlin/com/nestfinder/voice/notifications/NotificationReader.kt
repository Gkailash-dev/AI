package com.nestfinder.voice.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * Lets the assistant see current notifications once the user turns on "Notification access". Nothing is
 * collected in the background: notifications are only looked at when the user asks to hear them.
 */
class NotificationReader : NotificationListenerService() {
    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { instance = null }
    override fun onDestroy() { instance = null; super.onDestroy() }

    private fun snapshot(): List<NotificationItem> = (activeNotifications ?: emptyArray()).filter(::readable).map { sbn ->
        val extras = sbn.notification.extras
        NotificationItem(
            app = appLabel(sbn.packageName),
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
            postedAt = sbn.postTime,
        )
    }

    private fun readable(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        return sbn.packageName != packageName && !sbn.isOngoing &&
            n.flags and Notification.FLAG_GROUP_SUMMARY == 0 && n.visibility != Notification.VISIBILITY_SECRET
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg.substringAfterLast('.')
    }

    companion object {
        @Volatile private var instance: NotificationReader? = null

        fun hasAccess(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Current notifications, or null if Android hasn't connected the listener yet (a reconnect is requested). */
        fun current(context: Context): List<NotificationItem>? {
            val service = instance
            if (service == null) {
                requestRebind(ComponentName(context, NotificationReader::class.java))
                return null
            }
            return try { service.snapshot() } catch (_: SecurityException) { null }
        }
    }
}
