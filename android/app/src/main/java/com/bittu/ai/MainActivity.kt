package com.bittu.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var status: TextView
    private lateinit var conversation: TextView
    private lateinit var messageInput: EditText
    private lateinit var tts: TextToSpeech
    private lateinit var phoneCommandRouter: PhoneCommandRouter
    private lateinit var bittuCore: BittuV2Core

    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingTorchCommand: String? = null
    private var pendingWakeWordStart = false
    private var pendingGhostStart = false
    private val networkExecutor = Executors.newSingleThreadExecutor()

    companion object {
        private const val MIC_REQUEST = 101
        private const val CAMERA_REQUEST = 102
        private const val LOCATION_REQUEST = 103
        private const val NOTIFICATION_REQUEST = 104
        private const val API_URL = "https://bittu-ai.onrender.com/chat"
        private const val SESSION_ID = "bittu-android-session"
        const val EXTRA_START_LISTENING = "com.bittu.ai.EXTRA_START_LISTENING"
        const val EXTRA_PENDING_TORCH_COMMAND = "com.bittu.ai.EXTRA_PENDING_TORCH_COMMAND"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        phoneCommandRouter = PhoneCommandRouter(this) { speak(it) }
        bittuCore = BittuV2Core(this)

        val logoView = ImageView(this).apply {
            setImageResource(R.drawable.ic_bittu_logo)
            contentDescription = "BITTU AI logo"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        status = TextView(this).apply {
            text = "BITTU AI ready hai."
            textSize = 18f
            setPadding(12, 16, 12, 12)
        }

        conversation = TextView(this).apply {
            text = "BITTU: Namaste! Mujhse kuch bhi poochhiye ya phone ka command dijiye.\n"
            textSize = 16f
            setPadding(12, 12, 12, 12)
        }

        messageInput = EditText(this).apply {
            hint = "Yahan likhein..."
            textSize = 16f
            setSingleLine(false)
        }

        val sendButton = Button(this).apply {
            text = "Send"
            setOnClickListener {
                val message = messageInput.text.toString().trim()
                if (message.isNotEmpty()) {
                    messageInput.setText("")
                    handleVoiceCommand(message)
                }
            }
        }

        val listenButton = Button(this).apply {
            text = "Bittu se baat karo"
            setOnClickListener { requestMicrophoneAndListen() }
        }

        val ghostButton = Button(this).apply {
            text = "Ghost Assistant ON"
            setOnClickListener { startGhostAssistant() }
        }

        val wakeWordButton = Button(this).apply {
            text = "Hey Bittu / Bittu suno — Offline ON"
            setOnClickListener { startWakeWordAssistant() }
        }

        val chatScroll = ScrollView(this).apply {
            addView(conversation)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 24, 18, 18)
            addView(logoView, LinearLayout.LayoutParams(72, 72).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = 8
            })
            addView(status)
            addView(chatScroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            addView(messageInput)
            addView(sendButton)
            addView(listenButton)
            addView(ghostButton)
            addView(wakeWordButton)
            addView(Button(this@MainActivity).apply {
                text = "Switch private profile"
                setOnClickListener {
                    bittuCore.showProfilePicker(this@MainActivity) { selected ->
                        appendChat("BITTU: $selected active. Memory alag rahegi.")
                        speak("$selected active kar diya.")
                    }
                }
            })
            addView(Button(this@MainActivity).apply {
                text = "Location / Maps permission"
                setOnClickListener { requestLocationPermission() }
            })
            addView(Button(this@MainActivity).apply {
                text = "Notifications permission"
                setOnClickListener { requestOptionalNotificationPermission() }
            })
        }

        setContentView(layout)

        if (intent.getBooleanExtra(EXTRA_START_LISTENING, false)) {
            status.post { requestMicrophoneAndListen() }
        }

        intent.getStringExtra(EXTRA_PENDING_TORCH_COMMAND)?.let { command ->
            status.post {
                pendingTorchCommand = command
                if (checkSelfPermission(Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED) {
                    pendingTorchCommand = null
                    handleVoiceCommand(command)
                } else {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
                }
            }
        }
    }

    private fun appendChat(line: String) {
        conversation.append("\n$line\n")
    }

    private fun requestMicrophoneAndListen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
        }
    }

    private fun startWakeWordAssistant() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeWordStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingWakeWordStart = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
            return
        }
        startWakeWordService()
    }

    private fun startWakeWordService() {
        pendingWakeWordStart = false
        try {
            val intent = Intent(this, WakeWordService::class.java).apply {
                action = WakeWordService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            status.text = "BITTU offline wake-word active hai."
        } catch (_: Exception) {
            status.text = "Wake-word start nahi hua. BITTU dobara kholkar try karein."
            Toast.makeText(this, "Wake-word service start nahi hui.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startGhostAssistant() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingGhostStart = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
            return
        }
        if (Settings.canDrawOverlays(this)) {
            startService(Intent(this, FloatingBubbleService::class.java))
            Toast.makeText(this, "BITTU Ghost ON", Toast.LENGTH_SHORT).show()
        } else {
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")
            ))
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition available nahi hai."
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
        }

        speechRecognizer?.setRecognitionListener(
            object : android.speech.RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    status.text = "BITTU sun raha hai..."
                }

                override fun onResults(results: Bundle?) {
                    val message = results?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )?.firstOrNull() ?: ""
                    if (message.isNotBlank()) handleVoiceCommand(message)
                    else status.text = "Awaaz samajh nahi aayi."
                }

                override fun onError(error: Int) {
                    status.text = "Voice error: $error"
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )
        speechRecognizer?.startListening(intent)
    }

    private fun requestLocationPermission() {
        requestPermissions(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ), LOCATION_REQUEST)
    }

    private fun requestOptionalNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
        }
    }

    private fun handleLocationCommand(message: String): Boolean {
        val command = message.lowercase(Locale.ROOT)
        val current = listOf("meri location", "my location", "where am i", "मेरी लोकेशन", "मैं कहाँ").any { command.contains(it) }
        val maps = listOf("maps kholo", "map kholo", "google maps", "मैप खोलो", "नक्शा खोलो").any { command.contains(it) }
        if (!current && !maps) return false

        if (current &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermission()
            speak("Location permission dein, phir command dobara boliye.")
            return true
        }

        try {
            var query = "near me"
            if (current) {
                val manager = getSystemService(LOCATION_SERVICE) as LocationManager
                val location = manager.getProviders(true).asSequence().mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }.maxByOrNull { it.time }
                if (location != null) {
                    query = "${location.latitude},${location.longitude}"
                    speak("Aapki recent location Maps mein khol raha hoon.")
                } else {
                    speak("Location abhi nahi mili. Nearby Maps search khol raha hoon.")
                }
            } else {
                speak("Google Maps khol raha hoon.")
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
            intent.setPackage("com.google.android.apps.maps")
            if (intent.resolveActivity(packageManager) == null) intent.setPackage(null)
            startActivity(intent)
        } catch (_: Exception) {
            speak("Maps nahi khul paya.")
        }
        return true
    }

    private fun handleVoiceCommand(message: String) {
        appendChat("Aap: $message")
        status.text = "BITTU soch raha hai..."
        if (handleLocationCommand(message)) return

        val command = message.lowercase(Locale.ROOT).trim()
        val isTorchCommand = listOf(
            "torch on", "torch off", "torch chalu", "torch band",
            "टॉर्च चालू", "टॉर्च ऑन", "टॉर्च जला", "टॉर्च जला दो", "टॉर्च ऑन कर दो", "टॉर्च बंद",
            "टॉर्च ऑफ", "लाइट जला", "लाइट जला दो", "पूरी लाइट जला दो", "सारी लाइट जला दो",
            "लाइट चालू", "लाइट ऑन", "बत्ती जला", "बत्ती जला दो", "बत्ती चालू", "लाइट बंद", "बत्ती बंद",
            "flashlight on", "flashlight chalu", "flashlight off", "flash on", "flash off"
        ).any { command.contains(it) }

        if (isTorchCommand &&
            checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED) {
            pendingTorchCommand = message
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
            return
        }

        val offlineReply = bittuCore.handleOffline(message)
        if (offlineReply != null) {
            appendChat("BITTU: $offlineReply")
            status.text = "BITTU offline ready hai."
            speak(offlineReply)
            return
        }

        if (phoneCommandRouter.handleCommand(message)) {
            status.text = "Phone command process ho gayi."
        } else {
            askBittuAI(message)
        }
    }

    private fun askBittuAI(message: String) {
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }

                val payload = JSONObject().apply {
                    put("message", message)
                    put("session_id", bittuCore.sessionId)
                    put("memory_context", bittuCore.memoryContext())
                }.toString()

                connection.outputStream.use {
                    it.write(payload.toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream
                    else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

                if (code !in 200..299) {
                    throw IllegalStateException("Server error $code")
                }

                val answer = JSONObject(body).optString("answer", "")
                    .ifBlank { "Mujhe jawab nahi mila. Dobara poochhiye." }

                runOnUiThread {
                    appendChat("BITTU: $answer")
                    status.text = "BITTU ready hai."
                    speak(answer)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    val error = bittuCore.offlineFallback()
                    appendChat("BITTU: $error")
                    status.text = "Connection error"
                    speak(error)
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun speak(message: String) {
        if (::tts.isInitialized) {
            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "bittu_reply")
        }
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            tts.language = Locale("hi", "IN")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        when (requestCode) {
            LOCATION_REQUEST -> {
                speak(if (grantResults.any { it == PackageManager.PERMISSION_GRANTED })
                    "Location permission mil gayi. Ab dobara poochhiye."
                else "Location permission nahi di gayi.")
            }
            NOTIFICATION_REQUEST -> {
                if (pendingWakeWordStart) {
                    if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                        startWakeWordAssistant()
                    } else {
                        pendingWakeWordStart = false
                        speak("Wake-word chalane ke liye notification permission zaroori hai.")
                    }
                } else {
                    status.text = "Notification permission choice saved."
                }
            }
            MIC_REQUEST -> {
                if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                    when {
                        pendingWakeWordStart -> startWakeWordService()
                        pendingGhostStart -> {
                            pendingGhostStart = false
                            startGhostAssistant()
                        }
                        else -> startListening()
                    }
                } else {
                    pendingWakeWordStart = false
                    pendingGhostStart = false
                    Toast.makeText(this, "Microphone permission zaroori hai.",
                        Toast.LENGTH_SHORT).show()
                }
            }
            CAMERA_REQUEST -> {
                val command = pendingTorchCommand
                pendingTorchCommand = null
                if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                    if (command != null) handleVoiceCommand(command)
                } else {
                    speak("Torch ke liye camera permission zaroori hai.")
                }
            }
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        networkExecutor.shutdownNow()
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}
