package com.bittu.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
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

    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingTorchCommand: String? = null
    private var pendingGhostStart = false
    private val networkExecutor = Executors.newSingleThreadExecutor()

    companion object {
        private const val MIC_REQUEST = 101
        private const val CAMERA_REQUEST = 102
        private const val API_URL = "https://bittu-ai.onrender.com/chat"
        private const val SESSION_ID = "bittu-android-session"
        const val EXTRA_START_LISTENING = "com.bittu.ai.EXTRA_START_LISTENING"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        phoneCommandRouter = PhoneCommandRouter(this) { speak(it) }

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

        val chatScroll = ScrollView(this).apply {
            addView(conversation)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 24, 18, 18)
            addView(status)
            addView(chatScroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            addView(messageInput)
            addView(sendButton)
            addView(listenButton)
            addView(ghostButton)
        }

        setContentView(layout)

        if (intent.getBooleanExtra(EXTRA_START_LISTENING, false)) {
            status.post { requestMicrophoneAndListen() }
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

    private fun startGhostAssistant() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingGhostStart = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
            return
        }
        if (Settings.canDrawOverlays(this)) {
            val serviceIntent = Intent(this, FloatingBubbleService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            Toast.makeText(this, "BITTU Ghost ON — bubble tap karke boliye", Toast.LENGTH_LONG).show()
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

    private fun handleVoiceCommand(message: String) {
        appendChat("Aap: $message")
        status.text = "BITTU soch raha hai..."

        val command = message.lowercase(Locale.ROOT).trim()
        val isTorchCommand = listOf(
            "torch on", "torch off", "torch chalu", "torch band",
            "टॉर्च चालू", "टॉर्च ऑन", "टॉर्च जला", "टॉर्च बंद",
            "टॉर्च ऑफ", "लाइट जला", "लाइट चालू", "लाइट ऑन",
            "बत्ती जला", "बत्ती चालू", "लाइट बंद", "बत्ती बंद",
            "flashlight on", "flashlight off", "flash on", "flash off"
        ).any { command.contains(it) }

        if (isTorchCommand &&
            checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED) {
            pendingTorchCommand = message
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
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
                    put("session_id", SESSION_ID)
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
                    val error = "AI server se connection nahi ho paya. Internet check karke dobara try karein."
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
            MIC_REQUEST -> {
                if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                    if (pendingGhostStart) {
                        pendingGhostStart = false
                        startGhostAssistant()
                    } else {
                        startListening()
                    }
                } else {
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
