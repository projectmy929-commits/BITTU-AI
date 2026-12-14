package com.bittu.ai

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class FloatingBubbleService : Service(), TextToSpeech.OnInitListener {
    companion object {
        private const val CHANNEL = "bittu_ghost_assistant"
        private const val NOTIFICATION_ID = 48
        private const val API_URL = "https://bittu-ai.onrender.com/chat"
        private const val SESSION_ID = "bittu-android-session"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var ghost: GhostView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var tts: TextToSpeech
    private lateinit var commandRouter: PhoneCommandRouter
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private var startX = 0
    private var startY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var moved = false

    private val blink = object : Runnable {
        override fun run() {
            if (::ghost.isInitialized) ghost.blinkOnce()
            handler.postDelayed(this, 2800)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotification()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "BITTU ko Display over other apps permission dein.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        tts = TextToSpeech(this, this)
        commandRouter = PhoneCommandRouter(this) { speak(it) }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ghost = GhostView(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        params = WindowManager.LayoutParams(100, 100, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 250
        }
        ghost.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = event.rawX; touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    if (moved) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        windowManager.updateViewLayout(ghost, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) listenFromBubble()
                    true
                }
                else -> true
            }
        }
        windowManager.addView(ghost, params)
        handler.post(blink)
    }

    private fun createNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "BITTU Ghost Assistant",
                NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val pending = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("BITTU Ghost active")
            .setContentText("Bubble tap karne par BITTU sunega.")
            .setContentIntent(pending).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun listenFromBubble() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            speak("Microphone permission ke liye BITTU app ek baar kholo.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Speech recognition available nahi hai.")
            return
        }
        ghost.setTalking(true)
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { speak("Haan, boliye.") }
            override fun onResults(results: Bundle?) {
                ghost.setTalking(false)
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (text.isBlank()) speak("Awaaz samajh nahi aayi.")
                else runCommand(text)
            }
            override fun onError(error: Int) {
                ghost.setTalking(false)
                speak("Awaaz clear nahi mili. Ghost par dobara tap karein.")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "BITTU ko command dein")
        }
        recognizer?.startListening(intent)
    }

    private fun runCommand(message: String) {
        val lower = message.lowercase(Locale.ROOT)
        val torch = listOf("torch", "टॉर्च", "flashlight", "flash", "लाइट", "बत्ती")
            .any { lower.contains(it) }
        if (torch && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            speak("Torch ke liye camera permission chahiye. BITTU app ek baar kholkar permission dein.")
            return
        }
        if (!commandRouter.handleCommand(message)) askAI(message)
    }

    private fun askAI(message: String) {
        speak("Ek second, soch raha hoon.")
        network.execute {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().put("message", message)
                    .put("session_id", SESSION_ID).toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) error("HTTP $code")
                val answer = JSONObject(body).optString("answer")
                    .ifBlank { "Mujhe jawab nahi mila." }
                handler.post { speak(answer) }
            } catch (_: Exception) {
                handler.post { speak("AI server se abhi jawab nahi mil paya. Dobara koshish karein.") }
            } finally { conn?.disconnect() }
        }
    }

    private fun speak(text: String) {
        if (::tts.isInitialized) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bittu_ghost")
    }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("hi", "IN")
    }
    override fun onDestroy() {
        handler.removeCallbacks(blink)
        recognizer?.destroy()
        network.shutdownNow()
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        if (::ghost.isInitialized && ghost.parent != null) windowManager.removeView(ghost)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}