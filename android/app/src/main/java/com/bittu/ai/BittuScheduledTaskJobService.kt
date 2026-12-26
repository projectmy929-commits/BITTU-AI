package com.bittu.ai

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Runs only an explicitly saved user task at its scheduled time.
 * JobScheduler provides network-aware background execution after the AlarmManager trigger.
 */
internal class BittuScheduledTaskJobService : JobService() {
    @Volatile
    private var activeWorker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val id = params.extras.getString(EXTRA_REMINDER_ID).orEmpty()
        if (id.isBlank()) return false
        val pending = BittuReminderScheduler.find(this, id) ?: return false
        val reminder = BittuReminderScheduler.beginAiExecution(this, id)
        if (reminder == null) {
            if (pending.executionAttempts >= MAX_ATTEMPTS) {
                BittuReminderNotifications.show(
                    this,
                    pending.title,
                    "BITTU task teen koshishon ke baad bhi complete nahi ho paaya."
                )
            }
            return false
        }
        val worker = Thread({
            var retry = false
            try {
                val answer = executeTask(this, reminder.aiPrompt.orEmpty())
                val completed = BittuReminderScheduler.completeAiExecution(this, id, true)
                if (completed != null) {
                    BittuReminderNotifications.show(
                        this,
                        reminder.title,
                        "BITTU task completed.\n\n" + answer
                    )
                }
            } catch (error: Exception) {
                Log.w(TAG, "Scheduled task failed id=$id type=${error.javaClass.simpleName}")
                val latest = BittuReminderScheduler.find(this, id)
                retry = latest != null && BittuReminderScheduleMath.shouldRetryAiTask(latest.executionAttempts)
                if (!retry) {
                    BittuReminderScheduler.completeAiExecution(this, id, false)
                    BittuReminderNotifications.show(
                        this,
                        reminder.title,
                        "BITTU task complete nahi ho paaya. Sign-in, internet aur provider status check karein. Error: ${error.message.orEmpty().take(240)}"
                    )
                }
            } finally {
                runCatching { jobFinished(params, retry) }
                if (activeWorker === Thread.currentThread()) activeWorker = null
            }
        }, "BittuScheduledTask")
        activeWorker = worker
        worker.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeWorker?.interrupt()
        activeWorker = null
        return true
    }

    private fun executeTask(context: Context, prompt: String): String {
        require(prompt.isNotBlank()) { "Scheduled task prompt is empty." }
        val auth = SupabaseAuthRepository(context)
        val token = auth.validAccessToken()
        val sessionId = "bittu-v2-sched-" + UUID.randomUUID()
        val payload = JSONObject()
            .put("message", prompt.take(4000))
            .put("session_id", sessionId)
            .put("request_id", UUID.randomUUID().toString())
        val preferredModel = context.getSharedPreferences("bittu_ai_hub_v1", Context.MODE_PRIVATE)
            .getString("selected_model", "auto")
            ?.trim()
            .orEmpty()
        if (preferredModel.matches(FREE_MODEL_PATTERN) || preferredModel == "openrouter/free") {
            payload.put("selected_model", preferredModel)
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$API_BASE_URL/chat").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 90_000
                doOutput = true
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "close")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                throw IOException(detail?.takeIf { it.isNotBlank() } ?: "BITTU API returned HTTP $code.")
            }
            val response = JSONObject(body)
            if (!response.optBoolean("success", false)) {
                throw IOException(response.optString("answer").ifBlank { "BITTU could not complete the scheduled task." })
            }
            val answer = response.optString("answer").trim()
            if (answer.isBlank()) throw IOException("BITTU returned an empty scheduled-task response.")
            val provider = response.optString("provider").takeIf { it.isNotBlank() } ?: "BITTU"
            return "Provider: $provider\n\n$answer"
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val EXTRA_REMINDER_ID = "com.bittu.ai.extra.SCHEDULED_REMINDER_ID"
        private const val API_BASE_URL = "https://bittu-ai.onrender.com"
        private const val TAG = "BITTU_SCHEDULED_TASK"
        private const val MAX_ATTEMPTS = 3
        private val FREE_MODEL_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._/-]{1,190}:free")

        fun jobIdFor(reminderId: String): Int {
            val id = reminderId.hashCode() and 0x7fffffff
            return if (id == 0) 1 else id
        }
    }
}
