package com.bittu.ai

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

class VoiceAssistantService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START = "com.bittu.ai.VOICE_START"
        const val ACTION_STOP = "com.bittu.ai.VOICE_STOP"
        const val ACTION_STOP_SPEECH = "com.bittu.ai.VOICE_STOP_SPEECH"
        const val ACTION_TOGGLE_MUTE = "com.bittu.ai.VOICE_TOGGLE_MUTE"
        const val EXTRA_RETURN_TO_WAKE_WORD = "com.bittu.ai.EXTRA_RETURN_TO_WAKE_WORD"
        const val ACTION_CHAT_TRANSCRIPT = "com.bittu.ai.VOICE_CHAT_TRANSCRIPT"
        const val ACTION_CHAT_THINKING = "com.bittu.ai.VOICE_CHAT_THINKING"
        const val ACTION_CHAT_LISTENING = "com.bittu.ai.VOICE_CHAT_LISTENING"
        const val EXTRA_CHAT_SPEAKER = "com.bittu.ai.EXTRA_CHAT_SPEAKER"
        const val EXTRA_CHAT_TEXT = "com.bittu.ai.EXTRA_CHAT_TEXT"
        const val EXTRA_CHAT_THINKING = "com.bittu.ai.EXTRA_CHAT_THINKING"
        const val EXTRA_CHAT_LISTENING = "com.bittu.ai.EXTRA_CHAT_LISTENING"
        private const val CHANNEL_ID = "bittu_voice_session"
        private const val NOTIFICATION_ID = 4102
        private const val API_URL = "https://bittu-ai.onrender.com/chat/stream"
    }

    private val handler = Handler(Looper.getMainLooper())
    // Keep voice turns from waiting behind session restore and memory sync work.
    private val executor = Executors.newFixedThreadPool(3)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var stopping = false
    private var singleCommandMode = false
    private var explicitStopRequested = false
    private var speechMuted = false
    private var recognitionGeneration = 0
    private var recognizerListenerInstalled = false
    private var recognitionInProgress = false
    private var recognitionRetryAttempt = 0
    private var detectedSpeechLanguageTag = BittuSpeechLanguage.DEFAULT_TAG
    private var forceSystemRecognizer = false
    private var usingOnDeviceRecognizer = false
    private var speechGeneration = 0
    private var activeUtteranceId: String? = null
    private val pendingStreamUtterances = linkedSetOf<String>()
    private var streamResponseActive = false
    private var streamResponseFinished = false
    private var streamSpeechCancelled = false
    private var streamStartedAtNs = 0L
    private var firstAudioStartedLogged = false
    private var speechEndAtNs = 0L
    private lateinit var router: PhoneCommandRouter
    private lateinit var bittuCore: BittuV2Core
    private lateinit var authRepository: SupabaseAuthRepository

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
        authRepository = SupabaseAuthRepository(this)
        if (!bittuCore.isGuestAccount()) {
            executor.execute {
                try {
                    val session = authRepository.restoreSession()
                    if (session != null) {
                        bittuCore.setAccountId(session.userId)
                        restoreCloudMemorySnapshot()
                    }
                } catch (_: Exception) {
                    // The command path reports auth/network failures when the user speaks.
                }
            }
        }
        tts = TextToSpeech(this, this)
        createNotificationChannel()
        startAsForeground()
        val controls = IntentFilter().apply {
            addAction(ACTION_STOP_SPEECH)
            addAction(ACTION_TOGGLE_MUTE)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(voiceControlReceiver, controls, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(voiceControlReceiver, controls)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SPEECH) {
            streamSpeechCancelled = true
            pendingStreamUtterances.clear()
            tts?.stop()
            finishStreamIfReady()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            disableWakeWordAutoResume()
            stopAssistant()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            disableWakeWordAutoResume()
            speak("Microphone permission nahi mili. BITTU app kholkar permission dein.")
            stopAssistant()
            return START_NOT_STICKY
        }
        singleCommandMode = intent?.getBooleanExtra(EXTRA_RETURN_TO_WAKE_WORD, false) ?: false
        explicitStopRequested = false
        stopping = false
        updateVoiceNotification()
        if (ready) startRecognition()
        return START_NOT_STICKY
    }

    private val voiceControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_STOP_SPEECH -> {
                    tts?.stop()
                }
                ACTION_TOGGLE_MUTE -> {
                    speechMuted = !speechMuted
                    if (speechMuted) {
                        tts?.stop()
                    }
                    updateVoiceNotification()
                }
            }
        }
    }

    private fun updateVoiceNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val text = when {
            speechMuted -> "Voice output muted. Microphone session is still active."
            singleCommandMode -> "Listening for one command. Wake word will resume after reply."
            else -> "Live Talk active. Speak after each reply; tap Stop to end."
        }
        manager.notify(NOTIFICATION_ID, buildVoiceNotification(text))
    }

    private fun startAsForeground() {
        startForeground(NOTIFICATION_ID, buildVoiceNotification(
            if (speechMuted) "Voice output muted. Microphone session is still active."
            else "Microphone active. Tap Stop to end listening."
        ))
    }

    private fun buildVoiceNotification(message: String): Notification {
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
        val stopSpeechIntent = Intent(this, VoiceAssistantService::class.java)
            .setAction(ACTION_STOP_SPEECH)
        val stopSpeechPending = PendingIntent.getService(
            this, 4105, stopSpeechIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = builder
            .setSmallIcon(R.drawable.ic_bittu_logo)
            .setContentTitle("BITTU voice session active")
            .setContentText(message)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "Stop listening",
                stopPending
            ).build())
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_lock_silent_mode),
                "Stop speaking",
                stopSpeechPending
            ).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return notification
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

    /**
     * Creates exactly one SpeechRecognizer per Live Talk service instance.
     * The same listener and recognizer are reused after every onResults/onError.
     * A one-time switch to the system recognizer is allowed only when an
     * on-device language model is missing or unsupported.
     */
    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { existing ->
            if (recognizerListenerInstalled) return existing
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return null

        val created = if (
            !forceSystemRecognizer &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        ) {
            usingOnDeviceRecognizer = true
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            usingOnDeviceRecognizer = false
            SpeechRecognizer.createSpeechRecognizer(this)
        }

        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (recognizer !== created || stopping) return
                publishChatListening(true)
            }

            override fun onBeginningOfSpeech() {
                if (recognizer !== created || stopping) return
                publishChatListening(true)
            }

            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (recognizer !== created || stopping) return
                speechEndAtNs = System.nanoTime()
            }

            override fun onError(error: Int) {
                if (recognizer !== created || stopping || !recognitionInProgress) return
                recognitionInProgress = false
                publishChatListening(false)
                handleRecognitionError(error)
            }

            override fun onResults(results: Bundle?) {
                if (recognizer !== created || stopping || !recognitionInProgress) return
                recognitionInProgress = false
                publishChatListening(false)

                if (speechEndAtNs > 0L) {
                    val asrFinalizationMs =
                        (System.nanoTime() - speechEndAtNs) / 1_000_000L
                    android.util.Log.i(
                        "BITTU_VOICE",
                        "asr_finalization_ms=$asrFinalizationMs"
                    )
                }

                recognitionRetryAttempt = 0
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty().trim()

                if (text.isNotBlank()) {
                    android.util.Log.i(
                        "BITTU_VOICE",
                        "speech_language=" + detectedSpeechLanguageTag
                    )
                    processCommand(text)
                } else if (!stopping) {
                    if (singleCommandMode) {
                        returnToWakeWord()
                    } else {
                        handler.postDelayed({ startRecognition() }, 180L)
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (recognizer !== created || stopping || !recognitionInProgress) return
                val partialText = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (partialText.isNotBlank()) publishChatListening(true)
            }

            override fun onLanguageDetection(results: Bundle?) {
                if (
                    Build.VERSION.SDK_INT < 34 ||
                    recognizer !== created ||
                    stopping
                ) return

                val tag = results?.getString(SpeechRecognizer.DETECTED_LANGUAGE)
                val confidence = results?.getInt(
                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL,
                    SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_UNKNOWN
                ) ?: SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_UNKNOWN

                if (
                    !tag.isNullOrBlank() &&
                    confidence >= SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL_CONFIDENT
                ) {
                    detectedSpeechLanguageTag =
                        BittuSpeechLanguage.normalizeTag(tag, detectedSpeechLanguageTag)
                    android.util.Log.i(
                        "BITTU_VOICE",
                        "language_detected=" + detectedSpeechLanguageTag +
                            " confidence=" + confidence
                    )
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        recognizer = created
        recognizerListenerInstalled = true
        recognitionInProgress = false
        android.util.Log.i(
            "BITTU_VOICE",
            "speech_recognizer_created=" +
                if (usingOnDeviceRecognizer) "on_device" else "system_default"
        )
        return created
    }

    private fun handleRecognitionError(error: Int) {
        if (stopping) return

        val languageModelMissing =
            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE

        if (usingOnDeviceRecognizer && languageModelMissing && !forceSystemRecognizer) {
            // One engine fallback for an unavailable offline model, not per turn.
            forceSystemRecognizer = true
            usingOnDeviceRecognizer = false
            android.util.Log.w(
                "BITTU_VOICE",
                "on_device_language_unavailable; switching_once_to_system_recognizer"
            )
            try { recognizer?.cancel() } catch (_: Exception) {}
            recognizer?.destroy()
            recognizer = null
            recognizerListenerInstalled = false
            recognitionInProgress = false
            handler.postDelayed({ if (!stopping) startRecognition() }, 120L)
            return
        }

        if (singleCommandMode) {
            returnToWakeWord()
            return
        }

        val noSpeech = error == SpeechRecognizer.ERROR_NO_MATCH ||
            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        val transient = noSpeech ||
            error == SpeechRecognizer.ERROR_NETWORK ||
            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
            error == SpeechRecognizer.ERROR_SERVER ||
            error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
            error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS

        recognitionRetryAttempt = if (noSpeech) {
            0
        } else {
            (recognitionRetryAttempt + 1).coerceAtMost(5)
        }

        val retryDelayMs = when {
            noSpeech -> 220L
            recognitionRetryAttempt <= 1 -> 450L
            recognitionRetryAttempt == 2 -> 900L
            recognitionRetryAttempt == 3 -> 1600L
            transient -> 3500L
            else -> 5000L
        }

        if (!transient) {
            android.util.Log.e(
                "BITTU_VOICE",
                "speech_recognition_error=" + error +
                    "; keeping_session_recognizer_alive"
            )
        } else {
            android.util.Log.w(
                "BITTU_VOICE",
                "speech_recognition_retry error=" + error +
                    " delay_ms=" + retryDelayMs
            )
        }

        val generationAtFailure = recognitionGeneration
        handler.postDelayed({
            if (
                !stopping &&
                !recognitionInProgress &&
                generationAtFailure == recognitionGeneration
            ) {
                startRecognition(recognitionRetryAttempt)
            }
        }, retryDelayMs)
    }

    private fun startRecognition(retryAttempt: Int = 0) {
        if (stopping || recognitionInProgress) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Is phone par speech recognition available nahi hai.")
            stopAssistant()
            return
        }

        try {
            val activeRecognizer = ensureRecognizer()
            if (activeRecognizer == null) {
                speak("Speech recognition service available nahi hai.")
                stopAssistant()
                return
            }

            recognitionGeneration++
            recognitionRetryAttempt = retryAttempt.coerceAtMost(5)
            speechEndAtNs = 0L
            recognitionInProgress = true

            val speechIntent = BittuSpeechLanguage.recognizerIntent(
                languageTag = detectedSpeechLanguageTag,
                maxResults = 3
            )
            activeRecognizer.startListening(speechIntent)
        } catch (error: Exception) {
            recognitionInProgress = false
            android.util.Log.w(
                "BITTU_VOICE",
                "speech_start_failed=" + error.javaClass.simpleName +
                    "; retaining_recognizer"
            )
            handleRecognitionError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
        }
    }

    private fun processCommand(message: String) {
        publishChatTranscript("YOU", message)
        if (message.contains("bittu band", true) ||
            message.contains("stop listening", true) ||
            message.contains("सुनना बंद", true)) {
            explicitStopRequested = true
            disableWakeWordAutoResume()
            speak("Theek hai, listening band kar raha hoon.")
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
        if (router.handleCommand(message)) return
        val offlineReply = bittuCore.handleOffline(message)
        if (offlineReply != null) {
            if (isMemoryClearCommand(message)) {
                executor.execute { clearCloudMemorySnapshot() }
            } else if (isMemorySaveCommand(message)) {
                executor.execute { syncCloudMemorySnapshot() }
            }
            speak(offlineReply)
            return
        }
        publishChatThinking(true)
        executor.execute { streamChatReply(message) }
    }

    private fun streamChatReply(message: String) {
        var connection: HttpURLConnection? = null
        val answer = StringBuilder()
        val speechBuffer = StringBuilder()
        var remoteError: String? = null
        var streamCompleted = false
        var eventName = ""
        val startedAt = System.nanoTime()
        var firstTokenMs = -1L

        handler.post {
            streamResponseActive = true
            streamResponseFinished = false
            streamSpeechCancelled = false
            streamStartedAtNs = startedAt
            firstAudioStartedLogged = false
            pendingStreamUtterances.clear()
            activeUtteranceId = null
        }

        try {
            if (bittuCore.isGuestAccount()) {
                throw SecurityException("BITTU cloud chat ke liye pehle app mein sign in karein.")
            }
            val token = authRepository.validAccessToken()
            val requestId = UUID.randomUUID().toString()
            connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 180000
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Connection", "keep-alive")
            }
            val payload = JSONObject().apply {
                put("message", message)
                put("session_id", bittuCore.sessionId)
                put("request_id", requestId)
                put("memory_context", bittuCore.memoryContext())
                put("voice_mode", true)
                put("input_language", detectedSpeechLanguageTag)
                val hubPrefs = getSharedPreferences("bittu_ai_hub_v1", MODE_PRIVATE)
                val selectedVoiceModel = hubPrefs.getString("selected_model", "auto")?.trim()
                if (!selectedVoiceModel.isNullOrBlank() &&
                    !selectedVoiceModel.equals("auto", ignoreCase = true)
                ) {
                    put("selected_model", selectedVoiceModel)
                }
            }.toString()
            connection.outputStream.use {
                it.write(payload.toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode
            if (code == 401) {
                throw SecurityException("BITTU sign-in session expire ho gaya. App kholkar dobara sign in karein.")
            }
            if (code !in 200..299) {
                connection.errorStream?.close()
                throw java.io.IOException("BITTU server returned HTTP $code.")
            }

            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> {
                            eventName = line.substringAfter("event:").trim()
                        }
                        line.startsWith("data:") -> {
                            val data = JSONObject(line.substringAfter("data:").trim())
                            when (eventName) {
                                "token" -> {
                                    val delta = data.optString("text", "")
                                    if (delta.isNotEmpty()) {
                                        if (firstTokenMs < 0L) {
                                            firstTokenMs = (System.nanoTime() - startedAt) / 1_000_000L
                                            android.util.Log.i(
                                                "BITTU_VOICE",
                                                "first_token_ms=$firstTokenMs"
                                            )
                                        }
                                        answer.append(delta)
                                        speechBuffer.append(delta)

                                        val buffered = speechBuffer.toString()
                                        val sourceStart = Regex("(?im)^Sources\\s*:").find(buffered)?.range?.first
                                            ?: buffered.length
                                        val speakable = buffered.substring(0, sourceStart)
                                        val sentenceReady = Regex("[.!?।][\"'”’)]?\\s*$")
                                            .containsMatchIn(speakable)
                                        if (speakable.isNotBlank() &&
                                            ((sentenceReady && speakable.length >= 20) ||
                                                speakable.length >= 100 ||
                                                sourceStart < buffered.length)
                                        ) {
                                            handler.post { enqueueStreamSpeechChunk(speakable) }
                                            speechBuffer.setLength(0)
                                        }
                                    }
                                }
                                "done" -> {
                                    streamCompleted = data.optBoolean("success", false)
                                    val provider = data.optString("provider", "BITTU AI")
                                    android.util.Log.i(
                                        "BITTU_VOICE",
                                        "stream_done provider=$provider first_token_ms=$firstTokenMs"
                                    )
                                }
                                "error" -> {
                                    remoteError = data.optString(
                                        "message",
                                        "BITTU AI response stream ruk gaya. Dobara poochhiye."
                                    )
                                }
                            }
                            if (eventName == "error") break
                        }
                    }
                    if (line.isEmpty()) eventName = ""
                }
            }
            if (!streamCompleted && remoteError == null) {
                remoteError = "BITTU response stream beech mein disconnect ho gayi. Dobara try karein."
            }
        } catch (error: SecurityException) {
            authRepository.clearSession()
            bittuCore.setAccountId(null)
            remoteError = error.message ?: "BITTU sign-in session expire ho gaya."
        } catch (error: Exception) {
            remoteError = when (error) {
                is java.net.SocketTimeoutException ->
                    "BITTU response mein timeout hua. Network ya AI server slow ho sakta hai."
                is java.net.UnknownHostException ->
                    "BITTU server address nahi mila. Internet ya DNS check karein."
                else -> error.message ?: "BITTU AI server se response nahi mila."
            }
        } finally {
            connection?.disconnect()
        }

        val finalAnswer = answer.toString().trim()
        val finalBuffer = speechBuffer.toString()
        handler.post {
            publishChatThinking(false)
            if (finalAnswer.isNotBlank()) {
                publishChatTranscript("BITTU", finalAnswer)
                val sourceStart = Regex("(?im)^Sources\\s*:").find(finalBuffer)?.range?.first
                    ?: finalBuffer.length
                val safeTail = finalBuffer.substring(0, sourceStart).trim()
                if (safeTail.isNotBlank()) enqueueStreamSpeechChunk(safeTail)
                finishStreamResponse()
            } else {
                streamResponseActive = false
                streamResponseFinished = false
                pendingStreamUtterances.clear()
                speak(
                    remoteError
                        ?: "Mujhe abhi jawab nahi mila. Dobara poochhiye."
                )
            }
        }
    }

    private fun enqueueStreamSpeechChunk(text: String) {
        val spokenText = text.trim()
        if (spokenText.isBlank() || stopping || speechMuted || streamSpeechCancelled) return
        val engine = tts ?: return
        if (!ready) return

        val language = BittuSpeechLanguage.ttsLocale(
            spokenText,
            detectedSpeechLanguageTag
        )
        if (engine.isLanguageAvailable(language) >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = language
        } else {
            val baseLanguage = Locale.forLanguageTag(language.language)
            if (engine.isLanguageAvailable(baseLanguage) >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = baseLanguage
            }
        }

        val utteranceId = "bittu_stream_" + (++speechGeneration)
        pendingStreamUtterances.add(utteranceId)
        val result = engine.speak(
            spokenText,
            TextToSpeech.QUEUE_ADD,
            null,
            utteranceId
        )
        if (result == TextToSpeech.ERROR) {
            pendingStreamUtterances.remove(utteranceId)
            finishStreamIfReady()
        }
    }

    private fun finishStreamResponse() {
        streamResponseFinished = true
        finishStreamIfReady()
    }

    private fun finishStreamUtterance(utteranceId: String?) {
        if (utteranceId == null) return
        handler.post {
            pendingStreamUtterances.remove(utteranceId)
            finishStreamIfReady()
        }
    }

    private fun finishStreamIfReady() {
        if (streamResponseActive && streamResponseFinished && pendingStreamUtterances.isEmpty()) {
            streamResponseActive = false
            streamSpeechCancelled = false
            resumeAfterSpeech()
        }
    }

    private fun restoreCloudMemorySnapshot() {
        var connection: HttpURLConnection? = null
        try {
            val token = authRepository.validAccessToken()
            val url = "https://bittu-ai.onrender.com/memory?session_id=" +
                Uri.encode(bittuCore.sessionId)
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode in 200..299) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val cloudContent = JSONObject(body).optString("content", "")
                bittuCore.restoreMemoryContext(cloudContent)
                val mergedContent = bittuCore.memoryContext()
                if (mergedContent.isNotBlank() && mergedContent != cloudContent) {
                    connection.disconnect()
                    syncCloudMemorySnapshot()
                }
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun syncCloudMemorySnapshot() {
        if (bittuCore.isGuestAccount()) return
        var connection: HttpURLConnection? = null
        try {
            val token = authRepository.validAccessToken()
            val url = "https://bittu-ai.onrender.com/memory"
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject()
                .put("session_id", bittuCore.sessionId)
                .put("content", bittuCore.memoryContext())
                .toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) {
                handler.post { speak("Cloud memory sync nahi ho payi. Internet dobara check karein.") }
            }
        } catch (_: Exception) {
            handler.post { speak("Cloud memory abhi sync nahi ho paayi. Internet check karein.") }
        } finally {
            connection?.disconnect()
        }
    }

    private fun clearCloudMemorySnapshot() {
        if (bittuCore.isGuestAccount()) return
        var connection: HttpURLConnection? = null
        try {
            val token = authRepository.validAccessToken()
            val url = "https://bittu-ai.onrender.com/memory?session_id=" +
                Uri.encode(bittuCore.sessionId)
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (connection.responseCode !in 200..299) {
                handler.post { speak("Cloud memory clear nahi ho paayi.") }
            }
        } catch (_: Exception) {
            handler.post { speak("Cloud memory clear ke liye internet chahiye.") }
        } finally {
            connection?.disconnect()
        }
    }

    private fun isMemoryClearCommand(message: String): Boolean {
        val text = message.lowercase(Locale.ROOT)
        return listOf(
            "sab bhool jao", "memory clear", "clear my memory",
            "forget everything", "meri memory mita", "यादें मिटा", "सब भूल जाओ"
        ).any { text.contains(it) }
    }

    private fun isMemorySaveCommand(message: String): Boolean {
        val text = message.lowercase(Locale.ROOT).trim()
        return listOf(
            "bittu yaad rakhna", "bittu yaad rakh lo",
            "please remember that", "remember this", "remember that",
            "yaad rakhna", "yaad rakh lo", "ye baat yaad rakhna",
            "इसे याद रखना", "यह याद रखना", "याद रखना", "याद रख लो"
        ).any { text.startsWith(it) }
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
        val sourceHeading = Regex("(?im)^Sources\\s*:").find(text)
        val spokenText = sourceHeading?.let { text.substring(0, it.range.first).trim() }
            ?: text
        val engine = tts
        if (stopping || spokenText.isBlank()) return
        publishChatTranscript("BITTU", spokenText)
        if (engine == null || !ready || speechMuted) {
            resumeAfterSpeech()
            return
        }
        val language = if (spokenText.any { it in '\u0900'..'\u097F' }) {
            Locale("hi", "IN")
        } else {
            Locale("en", "IN")
        }
        if (engine.isLanguageAvailable(language) >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = language
        }
        val utteranceId = "bittu_voice_reply_" + (++speechGeneration)
        activeUtteranceId = utteranceId
        val result = engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) finishUtterance(utteranceId)
    }

    private fun publishChatTranscript(speaker: String, text: String) {
        // Queue recent voice turns so they can be restored when the chat Activity resumes.
        // This is local transcript UI state; cloud conversation storage remains on /chat.
        val prefs = getSharedPreferences("bittu_voice_chat", MODE_PRIVATE)
        val pending = try {
            JSONArray(prefs.getString("pending_events", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        pending.put(
            JSONObject()
                .put("speaker", speaker)
                .put("text", text.take(8000))
        )
        val bounded = JSONArray()
        for (i in (pending.length() - 80).coerceAtLeast(0) until pending.length()) {
            bounded.put(pending.getJSONObject(i))
        }
        prefs.edit().putString("pending_events", bounded.toString()).apply()

        sendBroadcast(
            Intent(ACTION_CHAT_TRANSCRIPT)
                .setPackage(packageName)
                .putExtra(EXTRA_CHAT_SPEAKER, speaker)
                .putExtra(EXTRA_CHAT_TEXT, text)
        )
    }

    private fun publishChatListening(isListening: Boolean) {
        sendBroadcast(
            Intent(ACTION_CHAT_LISTENING)
                .setPackage(packageName)
                .putExtra(EXTRA_CHAT_LISTENING, isListening)
        )
    }

    private fun publishChatThinking(isThinking: Boolean) {
        sendBroadcast(
            Intent(ACTION_CHAT_THINKING)
                .setPackage(packageName)
                .putExtra(EXTRA_CHAT_THINKING, isThinking)
        )
    }

    private fun resumeAfterSpeech() {
        handler.post {
            if (!stopping) {
                when {
                    explicitStopRequested -> stopAssistant()
                    singleCommandMode -> returnToWakeWord()
                    else -> startRecognition()
                }
            }
        }
    }

    private fun disableWakeWordAutoResume() {
        getSharedPreferences("bittu_wake_word_status", MODE_PRIVATE).edit()
            .putString("message", "Listening stopped. Microphone released.")
            .putBoolean("active", false)
            .putBoolean("enabled", false)
            .apply()
    }

    private fun finishUtterance(utteranceId: String?) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        activeUtteranceId = null
        resumeAfterSpeech()
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ready = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId?.startsWith("bittu_stream_") == true &&
                        !firstAudioStartedLogged && streamStartedAtNs > 0L
                    ) {
                        firstAudioStartedLogged = true
                        val firstAudioMs = (System.nanoTime() - streamStartedAtNs) / 1_000_000L
                        android.util.Log.i("BITTU_VOICE", "first_audio_started_ms=$firstAudioMs")
                        if (speechEndAtNs > 0L) {
                            val endToAudioMs = (System.nanoTime() - speechEndAtNs) / 1_000_000L
                            android.util.Log.i("BITTU_VOICE", "speech_end_to_first_audio_ms=$endToAudioMs")
                        }
                    }
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId?.startsWith("bittu_stream_") == true) {
                        finishStreamUtterance(utteranceId)
                    } else {
                        finishUtterance(utteranceId)
                    }
                }
                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    if (utteranceId?.startsWith("bittu_stream_") == true) {
                        finishStreamUtterance(utteranceId)
                    } else {
                        finishUtterance(utteranceId)
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId?.startsWith("bittu_stream_") == true) {
                        finishStreamUtterance(utteranceId)
                    } else {
                        finishUtterance(utteranceId)
                    }
                }
            })
            if (!stopping) startRecognition()
        }
    }

    private fun returnToWakeWord() {
        if (stopping) return
        stopping = true
        recognitionGeneration++
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.stopListening() } catch (_: Exception) {}
        recognizer?.destroy()
        recognizer = null
        recognizerListenerInstalled = false
        recognitionInProgress = false
        tts?.stop()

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
        pendingStreamUtterances.clear()
        streamResponseActive = false
        streamResponseFinished = false
        streamSpeechCancelled = false
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        try { unregisterReceiver(voiceControlReceiver) } catch (_: Exception) {}
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        recognizerListenerInstalled = false
        recognitionInProgress = false
        tts?.stop()
        pendingStreamUtterances.clear()
        streamResponseActive = false
        streamResponseFinished = false
        streamSpeechCancelled = false
        tts?.shutdown()
        recognitionGeneration++
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
