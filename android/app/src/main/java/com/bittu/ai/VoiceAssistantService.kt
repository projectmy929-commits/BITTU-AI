package com.bittu.ai

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class VoiceAssistantService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START = "com.bittu.ai.VOICE_START"
        const val ACTION_STOP = "com.bittu.ai.VOICE_STOP"
        const val EXTRA_RETURN_TO_WAKE_WORD = "com.bittu.ai.EXTRA_RETURN_TO_WAKE_WORD"
        private const val CHANNEL_ID = "bittu_voice_session"
        private const val NOTIFICATION_ID = 4102
        private const val API_URL = "https://bittu-ai.onrender.com/chat"
        private const val SESSION_ID = "bittu-android-session"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var stopping = false
    private var singleCommandMode = false
    private lateinit var router: PhoneCommandRouter
    private lateinit var bittuCore: BittuV2Core

    override fun onCreate() {
        super.onCreate()
        router = PhoneCommandRouter(
            context = this,
            speak = { speak(it) },
            requestContactPicker = { action ->
                try {
                    val pickerRequest = Intent(this, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_CONTACT_ACTION, action.name)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    }
                    startActivity(pickerRequest)
                    stopAssistant()
                } catch (_: Exception) {
                    speak("Contact selection ke liye BITTU app kholkar command dobara boliye.")
                }
            }
        )
        bittuCore = BittuV2Core(this)
        tts = TextToSpeech(this, this)
        createNotificationChannel()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAssistant()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            speak("Microphone permission nahi mili. BITTU app kholkar permission dein.")
            stopAssistant()
            return START_NOT_STICKY
        }
        singleCommandMode = intent?.getBooleanExtra(EXTRA_RETURN_TO_WAKE_WORD, false) ?: false
        stopping = false
        if (ready) startRecognition()
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val stopIntent = Intent(this, VoiceAssistantService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 4103, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification: Notification = builder
            .setSmallIcon(R.drawable.ic_bittu_logo)
            .setContentTitle("BITTU voice session active")
            .setContentText("Microphone active. Tap Stop to end listening.")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "Stop listening",
                stopPending
            ).build())
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "BITTU voice session", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Visible notification while BITTU is listening" }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun startRecognition() {
        if (stopping) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Is phone par speech recognition available nahi hai.")
            stopAssistant()
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = broadcastTalking(false)
                override fun onBeginningOfSpeech() = broadcastTalking(true)
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    broadcastTalking(false)
                    // Do not restart Google's recognizer every 900 ms: that creates
                    // repeated start-listening tones when speech times out.
                    if (!stopping) {
                        if (singleCommandMode) returnToWakeWord() else stopAssistant()
                    }
                }
                override fun onResults(results: Bundle?) {
                    broadcastTalking(false)
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (text.isNotBlank()) processCommand(text)
                    else if (!stopping) {
                        if (singleCommandMode) returnToWakeWord() else stopAssistant()
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            }
            recognizer?.startListening(speechIntent)
        } catch (_: Exception) {
            if (!stopping) {
                if (singleCommandMode) returnToWakeWord() else stopAssistant()
            }
        }
    }

    private fun processCommand(message: String) {
        if (message.contains("bittu band", true) ||
            message.contains("stop listening", true) ||
            message.contains("सुनना बंद", true)) {
            speak("Theek hai, listening band kar raha hoon.")
            handler.postDelayed({ stopAssistant() }, 1200)
            return
        }
        if (isTorchCommand(message) &&
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            showCameraPermissionNotification(message)
            stopAssistant()
            return
        }
        if (BittuScreenReaderService.isReadRequest(message)) {
            val reply = if (BittuScreenReaderService.isConnected()) {
                BittuScreenReaderService.readVisibleText().take(1100)
            } else {
                "Screen reading ke liye Android Accessibility settings mein BITTU Screen Reader ko manually ON karein. Yeh permission aapko khud enable karni hogi."
            }
            speak(reply)
            if (!BittuScreenReaderService.isConnected()) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    // The spoken instructions remain available if Android blocks Settings launch.
                }
            }
            return
        }

        // Device actions must be routed before the offline/online AI fallback.
        if (router.handleCommand(message)) {
            if (!singleCommandMode && !stopping) {
                handler.postDelayed({ if (!stopping) startRecognition() }, 1800)
            }
            return
        }
        val offlineReply = bittuCore.handleOffline(message)
        if (offlineReply != null) {
            speak(offlineReply)
            return
        }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 60000
                    readTimeout = 90000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().apply {
                    put("message", message)
                    put("session_id", bittuCore.sessionId)
                    put("memory_context", bittuCore.memoryContext())
                }.toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val answer = JSONObject(body).optString("answer", "")
                    .ifBlank { "Mujhe jawab nahi mila. Dobara poochhiye." }
                handler.post { speak(answer) }
            } catch (e: Exception) {
                val reason = when (e) {
                    is java.net.SocketTimeoutException -> "Server response timeout."
                    is java.net.UnknownHostException -> "Server address nahi mila; internet/DNS check karein."
                    is javax.net.ssl.SSLException -> "Secure connection failed."
                    is java.io.IOException -> "Network connection failed."
                    else -> e.message ?: e.javaClass.simpleName
                }
                handler.post { speak(bittuCore.offlineFallback(reason)) }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun isTorchCommand(message: String): Boolean {
        val command = message.lowercase(Locale.ROOT)
        return listOf(
            "torch on", "torch off", "torch chalu", "torch band",
            "टॉर्च चालू", "टॉर्च ऑन", "टॉर्च जला", "टॉर्च जला दो", "टॉर्च ऑन कर दो", "टॉर्च बंद", "टॉर्च ऑफ",
            "लाइट जला", "लाइट जला दो", "पूरी लाइट जला दो", "सारी लाइट जला दो", "लाइट चालू", "लाइट ऑन",
            "बत्ती जला", "बत्ती जला दो", "बत्ती चालू", "लाइट बंद", "बत्ती बंद", "flashlight on", "flashlight off",
            "flashlight chalu", "flash on", "flash off"
        ).any { command.contains(it) }
    }

    private fun showCameraPermissionNotification(command: String) {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_PENDING_TORCH_COMMAND, command)
        }
        val pending = PendingIntent.getActivity(
            this, 4104, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_bittu_logo)
            .setContentTitle("BITTU needs camera permission")
            .setContentText("Tap here to grant permission and retry the Torch command.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(4104, notification)
    }

    private fun speak(text: String) {
        val engine = tts
        if (engine == null || !ready || stopping) return
        broadcastTalking(true)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bittu_voice_reply")
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ready = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    handler.post {
                        broadcastTalking(false)
                        if (!stopping) {
                            if (singleCommandMode) returnToWakeWord() else startRecognition()
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handler.post {
                        if (!stopping) {
                            if (singleCommandMode) returnToWakeWord() else startRecognition()
                        }
                    }
                }
            })
            if (!stopping) startRecognition()
        }
    }

    private fun broadcastTalking(talking: Boolean) {
        sendBroadcast(Intent(
            if (talking) FloatingBubbleService.ACTION_TALK_START
            else FloatingBubbleService.ACTION_TALK_END
        ).setPackage(packageName))
    }

    private fun returnToWakeWord() {
        if (stopping) return
        stopping = true
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.stopListening() } catch (_: Exception) {}
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        broadcastTalking(false)

        val wakeIntent = Intent(this, WakeWordService::class.java).apply {
            action = WakeWordService.ACTION_START
        }
        try {
            // Start the replacement microphone foreground service only after releasing
            // SpeechRecognizer, while this service is still foreground.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(wakeIntent)
            else startService(wakeIntent)
        } catch (_: Exception) {
            // The voice session still stops cleanly if Android blocks the restart.
        }
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    private fun stopAssistant() {
        if (stopping) return
        stopping = true
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.stopListening() } catch (_: Exception) {}
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        broadcastTalking(false)
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
