package com.bittu.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class BittuScheduledReminder(
    val id: String,
    val title: String,
    val triggerAtMillis: Long,
    val repeatEveryDays: Int
)

internal object BittuReminderScheduleMath {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    fun nextOccurrenceAfter(previousAt: Long, repeatEveryDays: Int, now: Long): Long {
        require(repeatEveryDays == 1 || repeatEveryDays == 7)
        val interval = repeatEveryDays * DAY_MILLIS
        var next = previousAt
        while (next <= now) {
            check(next <= Long.MAX_VALUE - interval) { "Reminder date is out of range." }
            next += interval
        }
        return next
    }
}

internal object BittuReminderScheduler {
    private const val PREFS = "bittu_reminder_schedule_v1"
    private const val KEY = "reminders"
    const val ACTION_FIRE = "com.bittu.ai.action.FIRE_REMINDER"
    const val EXTRA_ID = "com.bittu.ai.extra.REMINDER_ID"

    fun all(context: Context): List<BittuScheduledReminder> {
        return runCatching {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, "[]") ?: "[]"
            val json = JSONArray(raw)
            buildList {
                for (index in 0 until json.length()) {
                    val item = json.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title").trim()
                    val at = item.optLong("at", 0L)
                    val repeat = item.optInt("repeat", 0)
                    if (id.isNotBlank() && title.isNotBlank() && at > 0L && repeat in listOf(0, 1, 7)) {
                        add(BittuScheduledReminder(id, title, at, repeat))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, title: String, triggerAtMillis: Long, repeatEveryDays: Int): BittuScheduledReminder? {
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isBlank() || triggerAtMillis <= System.currentTimeMillis()) return null
        if (repeatEveryDays !in listOf(0, 1, 7)) return null
        val reminder = BittuScheduledReminder(UUID.randomUUID().toString(), cleanTitle, triggerAtMillis, repeatEveryDays)
        persist(context, all(context) + reminder)
        schedule(context, reminder)
        return reminder
    }

    fun cancel(context: Context, id: String): Boolean {
        val existing = all(context)
        if (existing.none { it.id == id }) return false
        cancelAlarm(context, id)
        persist(context, existing.filterNot { it.id == id })
        return true
    }

    fun rescheduleAll(context: Context) {
        all(context).forEach { reminder ->
            val effective = if (reminder.triggerAtMillis > System.currentTimeMillis()) {
                reminder
            } else {
                // A reminder missed while the device was off is delivered once after boot.
                reminder.copy(triggerAtMillis = System.currentTimeMillis() + 3_000L)
            }
            schedule(context, effective)
        }
    }

    fun consumeDue(context: Context, id: String): BittuScheduledReminder? {
        val current = all(context)
        val reminder = current.firstOrNull { it.id == id } ?: return null
        if (reminder.repeatEveryDays == 0) {
            persist(context, current.filterNot { it.id == id })
            cancelAlarm(context, id)
        } else {
            val nextAt = BittuReminderScheduleMath.nextOccurrenceAfter(
                reminder.triggerAtMillis, reminder.repeatEveryDays, System.currentTimeMillis()
            )
            val updated = reminder.copy(triggerAtMillis = nextAt)
            persist(context, current.map { if (it.id == id) updated else it })
            schedule(context, updated)
        }
        return reminder
    }

    private fun persist(context: Context, reminders: List<BittuScheduledReminder>) {
        val json = JSONArray()
        reminders.forEach { reminder ->
            json.put(JSONObject()
                .put("id", reminder.id)
                .put("title", reminder.title)
                .put("at", reminder.triggerAtMillis)
                .put("repeat", reminder.repeatEveryDays))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, json.toString()).apply()
    }

    private fun schedule(context: Context, reminder: BittuScheduledReminder) {
        val intent = Intent(context, BittuReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_ID, reminder.id)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtMillis, pending)
    }

    private fun cancelAlarm(context: Context, id: String) {
        val intent = Intent(context, BittuReminderReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_ID, id)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
            pending.cancel()
        }
    }
}

internal class BittuReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != BittuReminderScheduler.ACTION_FIRE) return
        val id = intent.getStringExtra(BittuReminderScheduler.EXTRA_ID) ?: return
        val reminder = BittuReminderScheduler.consumeDue(context, id) ?: return
        BittuReminderNotifications.show(context, reminder)
    }
}

internal class BittuReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
            intent?.action == Intent.ACTION_TIME_CHANGED ||
            intent?.action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            BittuReminderScheduler.rescheduleAll(context)
        }
    }
}

private object BittuReminderNotifications {
    private const val CHANNEL_ID = "bittu_local_reminders"

    fun show(context: Context, reminder: BittuScheduledReminder) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "BITTU reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Reminders created in BITTU Scheduler"
                }
            )
        }
        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            reminder.id.hashCode(),
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_bittu_logo)
            .setContentTitle(reminder.title)
            .setContentText("BITTU reminder")
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .build()
        manager.notify(reminder.id.hashCode(), notification)
    }
}
