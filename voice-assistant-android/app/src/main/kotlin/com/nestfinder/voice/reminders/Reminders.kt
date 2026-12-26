package com.nestfinder.voice.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.nestfinder.voice.MainActivity
import com.nestfinder.voice.R
import com.nestfinder.voice.util.PermissionKind

/** Stores reminders privately and schedules them with [AlarmManager]. */
class Reminders(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val alarms = this.context.getSystemService(AlarmManager::class.java)

    fun all(): List<Reminder> = ReminderList.decode(prefs.getString(KEY, null))

    fun add(text: String, at: Long): Boolean {
        val old = all()
        val id = ReminderList.nextId(old, prefs.getInt(KEY_LAST_ID, 0))
        val updated = ReminderList.add(old, text, at, id) ?: return false
        prefs.edit().putInt(KEY_LAST_ID, id).commit()
        save(updated)
        schedule(updated.first { it.id == id })
        return true
    }

    fun remove(id: Int) {
        alarms.cancel(pending(id))
        save(all().filterNot { it.id == id })
    }

    /** Alarms are lost on reboot, app update and force-stop. Overdue ones fire straight away. */
    fun rescheduleAll() = all().forEach(::schedule)

    fun fire(id: Int) {
        val r = all().firstOrNull { it.id == id } ?: return
        if (!PermissionKind.NOTIFICATIONS.isGranted(context)) return // keep it, so it still shows in Settings
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_reminder_name), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val missed = System.currentTimeMillis() - r.at > ReminderList.MISSED_AFTER_MS
        nm.notify(TAG, r.id, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(if (missed) "Missed reminder" else "Reminder")
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
        save(all().filterNot { it.id == id })
    }

    private fun schedule(r: Reminder) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(r.id))
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(r.id))
    }

    private fun pending(id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun save(list: List<Reminder>) { prefs.edit().putString(KEY, ReminderList.encode(list)).commit() }

    companion object {
        const val EXTRA_ID = "reminder_id"
        private const val KEY = "list"
        private const val KEY_LAST_ID = "last_id"
        private const val TAG = "reminder"
        private const val CHANNEL = "reminders"
    }
}

/** Fires a due reminder. Not exported. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders(context).fire(intent.getIntExtra(Reminders.EXTRA_ID, -1))
}

/** Puts alarms back after a reboot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Reminders(context).rescheduleAll()
        }
    }
}
