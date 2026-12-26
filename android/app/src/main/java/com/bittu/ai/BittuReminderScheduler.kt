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
    val repeatEveryDays: Int,
    val aiPrompt: String? = null,
    val executionAttempts: Int = 0
)

internal object BittuReminderScheduleMath {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    fun shouldRetryAiTask(attempts: Int): Boolean = attempts in 1 until 3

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
                    val prompt = item.optString("aiPrompt").takeIf { it.isNotBlank() }?.take(4000)
                    val attempts = item.optInt("executionAttempts", 0).coerceIn(0, 3)
                    if (id.isNotBlank() && title.isNotBlank() && at > 0L && repeat in listOf(0, 1, 7)) {
                        add(BittuScheduledReminder(id, title, at, repeat, prompt, attempts))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        title: String,
        triggerAtMillis: Long,
        repeatEveryDays: Int,
        aiPrompt: String? = null
    ): BittuScheduledReminder? {
        val cleanTitle = title.trim().take(120)
        val cleanPrompt = aiPrompt?.trim()?.take(4000)?.takeIf { it.isNotBlank() }
        if (cleanTitle.isBlank() || triggerAtMillis <= System.currentTimeMillis()) return null
        if (repeatEveryDays !in listOf(0, 1, 7)) return null
        val reminder = BittuScheduledReminder(
            UUID.randomUUID().toString(), cleanTitle, triggerAtMillis, repeatEveryDays, cleanPrompt
        )
        persist(context, all(context) + reminder)
        schedule(context, reminder)
        return reminder
    }

    fun find(context: Context, id: String): BittuScheduledReminder? =
        all(context).firstOrNull { it.id == id }

    @Synchronized
    fun beginAiExecution(context: Context, id: String): BittuScheduledReminder? {
        val current = all(context)
        val reminder = current.firstOrNull { it.id == id } ?: return null
        if (reminder.aiPrompt.isNullOrBlank()) return null
        if (reminder.executionAttempts >= 3) {
            completeAiExecution(context, id, false)
            return null
        }
        val updated = reminder.copy(executionAttempts = reminder.executionAttempts + 1)
        persist(context, current.map { if (it.id == id) updated else it })
        return updated
    }

    @Synchronized
    fun completeAiExecution(context: Context, id: String, succeeded: Boolean): BittuScheduledReminder? {
        val current = all(context)
        val reminder = current.firstOrNull { it.id == id } ?: return null
        if (succeeded || reminder.executionAttempts >= 3) {
            if (reminder.repeatEveryDays == 0) {
                cancelAlarm(context, id)
                persist(context, current.filterNot { it.id == id })
            } else {
                val nextAt = BittuReminderScheduleMath.nextOccurrenceAfter(
                    reminder.triggerAtMillis, reminder.repeatEveryDays, System.currentTimeMillis()
                )
                val updated = reminder.copy(triggerAtMillis = nextAt, executionAttempts = 0)
                persist(context, current.map { if (it.id == id) updated else it })
                schedule(context, updated)
            }
        }
        return reminder
    }

    @Synchronized
    fun deferAiExecution(context: Context, id: String, delayMillis: Long = 5L * 60L * 1000L): Boolean {
        val current = all(context)
        val reminder = current.firstOrNull { it.id == id } ?: return false
        if (reminder.aiPrompt.isNullOrBlank()) return false
        val delay = delayMillis.coerceIn(60_000L, 24L * 60L * 60L * 1000L)
        val updated = reminder.copy(triggerAtMillis = System.currentTimeMillis() + delay)
        persist(context, current.map { if (it.id == id) updated else it })
        schedule(context, updated)
        return true
    }

    @Synchronized
    fun queueAiExecution(context: Context, reminder: BittuScheduledReminder): Boolean {
        val component = android.content.ComponentName(context, BittuScheduledTaskJobService::class.java)
        val extras = android.os.PersistableBundle().apply {
            putString(BittuScheduledTaskJobService.EXTRA_REMINDER_ID, reminder.id)
        }
        val info = android.app.job.JobInfo.Builder(
            BittuScheduledTaskJobService.jobIdFor(reminder.id), component
        )
            .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(30_000L, android.app.job.JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setExtras(extras)
            .build()
        val manager = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler
        return manager.schedule(info) == android.app.job.JobScheduler.RESULT_SUCCESS
    }

    fun cancel(context: Context, id: String): Boolean {
        val existing = all(context)
        if (existing.none { it.id == id }) return false
        cancelAlarm(context, id)
        runCatching {
            (context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as android.app.job.JobScheduler)
                .cancel(BittuScheduledTaskJobService.jobIdFor(id))
        }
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
                .put("repeat", reminder.repeatEveryDays)
                .put("aiPrompt", reminder.aiPrompt ?: "")
                .put("executionAttempts", reminder.executionAttempts))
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
        val reminder = BittuReminderScheduler.find(context, id) ?: return
        if (reminder.aiPrompt.isNullOrBlank()) {
            val due = BittuReminderScheduler.consumeDue(context, id) ?: return
            BittuReminderNotifications.show(context, due)
            return
        }
        if (!BittuReminderScheduler.queueAiExecution(context, reminder)) {
            val retryScheduled = BittuReminderScheduler.deferAiExecution(context, id)
            BittuReminderNotifications.show(
                context,
                reminder.title,
                if (retryScheduled) {
                    "BITTU background task abhi queue nahi ho paaya. 5 minute baad retry hoga."
                } else {
                    "BITTU task queue nahi ho paaya. App kholkar reminder dobara schedule karein."
                }
            )
        }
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

internal object BittuReminderNotifications {
    private const val CHANNEL_ID = "bittu_local_reminders"

    fun show(context: Context, reminder: BittuScheduledReminder) {
        show(
            context,
            reminder.id.hashCode(),
            reminder.title,
            if (reminder.aiPrompt.isNullOrBlank()) "BITTU reminder" else "BITTU task scheduled"
        )
    }

    fun show(context: Context, title: String, body: String) {
        show(context, (title + body).hashCode(), title, body)
    }

    private fun show(context: Context, notificationId: Int, title: String, body: String) {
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
            .setContentTitle(title)
            .setContentText(body.take(180))
            .setStyle(Notification.BigTextStyle().bigText(body.take(3500)))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .build()
        manager.notify(notificationId, notification)
    }
}
