package com.bittu.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.util.Linkify
import android.webkit.ValueCallback
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var status: TextView
    private lateinit var conversation: TextView
    private lateinit var messageInput: EditText
    private lateinit var tts: TextToSpeech
    private lateinit var phoneCommandRouter: PhoneCommandRouter
    private lateinit var bittuCore: BittuV2Core
    private lateinit var authRepository: SupabaseAuthRepository
    private var dashboard: BittuDashboard? = null
    private var authScreen: BittuAuthScreen? = null
    private var dashboardCreated = false
    private var speechMuted = false
    private var speechGeneration = 0
    @Volatile private var speakPhoneCommandReplies = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingTorchCommand: String? = null
    private var pendingContactAction: String = PhoneCommandRouter.ContactAction.CALL.name
    private var pendingWakeWordStart = false
    private var pendingLiveTalkStart = false
    private var pendingAssistantListen = false
    private var assistantInvocationPending = false
    private var sessionRestoreComplete = false
    private var pendingVisionQuestion = "Is photo mein kya dikh raha hai? Simple Hindi mein samjhao."
    private var pendingCameraUri: Uri? = null
    private var pendingSharedYoutubeUrl: String? = null
    private var pendingBhashaXFileCallback: ValueCallback<Array<Uri>>? = null
    private val networkExecutor = Executors.newSingleThreadExecutor()
    // Health probes must never queue ahead of a real chat request on the same executor.
    private val healthExecutor = Executors.newSingleThreadExecutor()
    private val pendingAiMessages = ConcurrentHashMap.newKeySet<String>()
    private val serverHealthCheckInFlight = AtomicBoolean(false)
    @Volatile private var lastServerHealthCheckAt = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var voiceChatReceiverRegistered = false
    private var voiceRequestThinking = false
    private var voiceListening = false

    private val voiceChatReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                VoiceAssistantService.ACTION_CHAT_TRANSCRIPT -> {
                    drainPendingVoiceTranscript()
                }
                VoiceAssistantService.ACTION_CHAT_THINKING -> {
                    voiceRequestThinking = intent.getBooleanExtra(
                        VoiceAssistantService.EXTRA_CHAT_THINKING, false
                    )
                    val isThinking = voiceRequestThinking || pendingAiMessages.isNotEmpty()
                    dashboard?.setThinking(isThinking)
                    if (::status.isInitialized) {
                        status.text = when {
                            voiceListening -> "BITTU सुन रहा है…"
                            isThinking -> "BITTU जवाब तैयार कर रहा है…"
                            else -> "BITTU ready hai."
                        }
                    }
                }
                VoiceAssistantService.ACTION_CHAT_LISTENING -> {
                    voiceListening = intent.getBooleanExtra(
                        VoiceAssistantService.EXTRA_CHAT_LISTENING, false
                    )
                    if (::status.isInitialized) {
                        status.text = when {
                            voiceListening -> "BITTU सुन रहा है…"
                            voiceRequestThinking || pendingAiMessages.isNotEmpty() -> "BITTU जवाब तैयार कर रहा है…"
                            else -> "BITTU ready hai."
                        }
                    }
                }
            }
        }
    }

    private fun registerVoiceChatReceiver() {
        if (voiceChatReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(VoiceAssistantService.ACTION_CHAT_TRANSCRIPT)
            addAction(VoiceAssistantService.ACTION_CHAT_THINKING)
            addAction(VoiceAssistantService.ACTION_CHAT_LISTENING)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(voiceChatReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(voiceChatReceiver, filter)
        }
        voiceChatReceiverRegistered = true
    }

    companion object {
        private val SEARCH_SERVICE_WAKE_REQUESTED = AtomicBoolean(false)
        private const val MIC_REQUEST = 101
        private const val CAMERA_REQUEST = 102
        private const val LOCATION_REQUEST = 103
        private const val NOTIFICATION_REQUEST = 104
        private const val ASSISTANT_ROLE_REQUEST = 106
        private const val IMAGE_PICK_REQUEST = 107
        private const val BHASHAX_PDF_PICK_REQUEST = 108
        private const val CAMERA_CAPTURE_REQUEST = 109
        private const val GALLERY_ATTACHMENT_REQUEST = 110
        private const val PDF_ANALYZE_REQUEST = 111
        private const val KNOWLEDGE_UPLOAD_REQUEST = 112
        private const val API_BASE_URL = "https://bittu-ai.onrender.com"
        private const val API_URL = "$API_BASE_URL/chat"
        private const val PRIVACY_POLICY_URL = "https://bittu-ai-web.onrender.com/privacy.html"
        private const val BHASHAX_URL = "https://bittu-ai-web.onrender.com/bhashax/"
        const val EXTRA_START_LISTENING = "com.bittu.ai.EXTRA_START_LISTENING"
        const val EXTRA_ASSISTANT_INVOCATION = "com.bittu.ai.EXTRA_ASSISTANT_INVOCATION"
        const val EXTRA_PENDING_TORCH_COMMAND = "com.bittu.ai.EXTRA_PENDING_TORCH_COMMAND"
        const val EXTRA_CONTACT_ACTION = "com.bittu.ai.EXTRA_CONTACT_ACTION"
        private const val CONTACT_PICK_REQUEST = 105
        private const val STATE_PENDING_CONTACT_ACTION = "state_pending_contact_action"
        private const val STATE_PENDING_CAMERA_URI = "state_pending_camera_uri"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wakeSearchServiceOnOpen()
        pendingContactAction = savedInstanceState?.getString(STATE_PENDING_CONTACT_ACTION)
            ?: PhoneCommandRouter.ContactAction.CALL.name
        pendingCameraUri = savedInstanceState?.getString(STATE_PENDING_CAMERA_URI)?.let(Uri::parse)
        pendingSharedYoutubeUrl = youtubeUrlFromShareIntent(intent)
        assistantInvocationPending = isAssistantInvocation(intent)

        bittuCore = BittuV2Core(this)
        authRepository = SupabaseAuthRepository(this)
        tts = TextToSpeech(this, this)
        showAuthScreen("Checking your BITTU account…")
        if (handlePasswordRecoveryIntent(intent)) return

        networkExecutor.execute {
            try {
                val session = authRepository.restoreSession()
                var cloudMemorySynced = false
                if (session != null) {
                    bittuCore.setAccountId(session.userId)
                    cloudMemorySynced = restoreCloudMemorySnapshot()
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    sessionRestoreComplete = true
                    if (session != null) {
                        createAssistantDashboard()
                        status.text = if (cloudMemorySynced) {
                            "BITTU signed in. Personal memory synced."
                        } else {
                            "BITTU signed in. Local memory kept; cloud sync pending."
                        }
                        if (assistantInvocationPending) consumeAssistantInvocation()
                    } else if (assistantInvocationPending) {
                        // The system assistant must still be useful without an account:
                        // allow local phone commands, but keep cloud AI/auth gated.
                        bittuCore.setAccountId(null)
                        createAssistantDashboard()
                        status.text = "Guest assistant ready. Sign in for cloud AI and memory."
                    } else {
                        showAuthScreen("Sign in to use AI chat and permanent cloud memory.")
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        sessionRestoreComplete = true
                        if (assistantInvocationPending) {
                            bittuCore.setAccountId(null)
                            createAssistantDashboard()
                            status.text = "Offline guest assistant ready. Cloud AI needs sign-in and internet."
                        } else {
                            showAuthScreen("Sign-in check needs internet. You can use local commands offline.")
                        }
                    }
                }
            }
        }
    }

    private fun wakeSearchServiceOnOpen() {
        if (!SEARCH_SERVICE_WAKE_REQUESTED.compareAndSet(false, true)) return
        healthExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://bittu-search.onrender.com/").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 70000
                    useCaches = false
                    setRequestProperty("Connection", "close")
                }
                val code = connection.responseCode
                android.util.Log.i("BITTU_SEARCH_WAKE", "startup_get status_code=$code")
            } catch (error: Exception) {
                android.util.Log.w(
                    "BITTU_SEARCH_WAKE",
                    "startup_get failed error_type=${error.javaClass.simpleName}"
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun showAuthScreen(message: String) {
        dashboardCreated = false
        authScreen = BittuAuthScreen(
            this,
            onSignIn = { email, password -> submitAuth(email, password, false) },
            onSignUp = { email, password -> submitAuth(email, password, true) },
            onForgotPassword = { email -> requestPasswordReset(email) },
            onOffline = {
                bittuCore.setAccountId(null)
                createAssistantDashboard()
                status.text = "Guest offline mode — sign in for AI chat and cloud memory."
            }
        )
        setContentView(authScreen!!.create())
        authScreen?.showMessage(message)
    }

    private fun requestPasswordReset(email: String) {
        authScreen?.setBusy(true)
        authScreen?.showMessage("Password reset email request bhej rahe hain…")
        networkExecutor.execute {
            try {
                val message = authRepository.requestPasswordReset(email)
                runOnUiThread {
                    authScreen?.setBusy(false)
                    authScreen?.showMessage(
                        "$message Agar email registered hai to reset instructions milengi."
                    )
                }
            } catch (error: Exception) {
                runOnUiThread {
                    authScreen?.setBusy(false)
                    authScreen?.showMessage(
                        error.message?.take(240)
                            ?: "Password reset request fail hui. Internet check karke retry karein."
                    )
                }
            }
        }
    }

    /**
     * Consume Supabase's implicit-flow recovery redirect. The URI fragment is
     * intentionally parsed locally because access tokens must not go to a server.
     */
    private fun handlePasswordRecoveryIntent(source: Intent?): Boolean {
        val callback = source?.data ?: return false
        if (callback.scheme != "com.bittu.ai" ||
            callback.host != "auth" ||
            callback.path != "/callback"
        ) return false

        val fragment = callback.encodedFragment.orEmpty()
        val params = Uri.parse("https://bittu-auth.invalid/callback?$fragment")
        val recoveryType = params.getQueryParameter("type")
        if (recoveryType != "recovery") {
            val reason = params.getQueryParameter("error_description")
            showAuthScreen(
                reason?.take(180) ?: "Password reset link valid nahi hai. Naya reset email mangayein."
            )
            return true
        }

        val accessToken = params.getQueryParameter("access_token")
        if (accessToken.isNullOrBlank()) {
            showAuthScreen("Password reset session missing hai. Naya reset email mangayein.")
            return true
        }

        showAuthScreen("Email verified. Apna naya password set karein.")
        showPasswordUpdateDialog(accessToken)
        return true
    }

    private fun showPasswordUpdateDialog(accessToken: String) {
        val newPassword = EditText(this).apply {
            hint = "New password (minimum 6 characters)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod =
                android.text.method.PasswordTransformationMethod.getInstance()
            setSingleLine(true)
        }
        val confirmPassword = EditText(this).apply {
            hint = "Confirm new password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod =
                android.text.method.PasswordTransformationMethod.getInstance()
            setSingleLine(true)
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
            addView(newPassword)
            addView(confirmPassword)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Set a new BITTU password")
            .setMessage("Password reset complete karne ke liye naya password enter karein.")
            .setView(form)
            .setNegativeButton("Cancel") { _, _ ->
                showAuthScreen("Password reset cancel hua. Aap baad mein dobara try kar sakte hain.")
            }
            .setPositiveButton("UPDATE PASSWORD", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val first = newPassword.text.toString()
                val second = confirmPassword.text.toString()
                when {
                    first.length < 6 ->
                        newPassword.error = "Password kam se kam 6 characters ka hona chahiye."
                    first.length > 128 ->
                        newPassword.error = "Password bahut lamba hai."
                    first != second ->
                        confirmPassword.error = "Dono password match nahi karte."
                    else -> {
                        val updateButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        updateButton.isEnabled = false
                        networkExecutor.execute {
                            try {
                                authRepository.updatePassword(accessToken, first)
                                runOnUiThread {
                                    if (!isFinishing && !isDestroyed) {
                                        dialog.dismiss()
                                        showAuthScreen("Password update ho gaya. Ab naye password se Sign In karein.")
                                    }
                                }
                            } catch (error: Exception) {
                                runOnUiThread {
                                    if (!isFinishing && !isDestroyed) {
                                        updateButton.isEnabled = true
                                        confirmPassword.error = error.message?.take(180)
                                            ?: "Password update fail hua. Reset link dobara request karein."
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun submitAuth(email: String, password: String, createAccount: Boolean) {
        authScreen?.setBusy(true)
        authScreen?.showMessage(if (createAccount) "Creating your BITTU account…" else "Signing in…")
        networkExecutor.execute {
            try {
                val result = if (createAccount) authRepository.signUp(email, password)
                    else authRepository.signIn(email, password)
                var cloudMemorySynced = false
                if (result.session != null) {
                    bittuCore.setAccountId(result.session.userId)
                    cloudMemorySynced = restoreCloudMemorySnapshot()
                }
                runOnUiThread {
                    authScreen?.setBusy(false)
                    val session = result.session
                    if (session != null) {
                        authScreen = null
                        createAssistantDashboard()
                        status.text = if (cloudMemorySynced) {
                            "Signed in. Personal memory synced."
                        } else {
                            "Signed in. Local memory kept; cloud sync pending."
                        }
                    } else {
                        authScreen?.showMessage(result.message)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    authScreen?.setBusy(false)
                    authScreen?.showMessage(error.message?.take(240)
                        ?: "Sign in failed. Check internet and try again.")
                }
            }
        }
    }

    private fun createAssistantDashboard() {
        if (dashboardCreated) return
        dashboardCreated = true
        phoneCommandRouter = PhoneCommandRouter(
            context = this,
            speak = { reply ->
                appendChat("BITTU: $reply")
                status.text = "BITTU ready hai."
                if (speakPhoneCommandReplies) speak(reply)
            },
            requestContactPicker = { action -> launchContactPicker(action) }
        )
        status = TextView(this)
        conversation = TextView(this).apply {
            text = bittuCore.activeChatTranscript().ifBlank { "BITTU: Namaste! Mujhse kuch bhi poochhiye.\n" }
            textSize = 16f
            autoLinkMask = Linkify.WEB_URLS
            linksClickable = true
            setPadding(12, 12, 12, 12)
        }

        dashboard = BittuDashboard(
            activity = this,
            currentUserId = authRepository.currentUserId(),
            onLoadFreeModels = { callback -> loadFreeModels(callback) },
            onCheckAdminStatus = { callback -> checkAdminStatus(callback) },
            onLoadAdminOverview = { callback -> loadAdminOverview(callback) },
            statusView = status,
            conversationView = conversation,
            onSend = { message -> handleVoiceCommand(message, shouldSpeak = false) },
            onSendWithModel = { message, modelId ->
                handleVoiceCommand(message, shouldSpeak = false, selectedModelOverride = modelId)
            },
            onShowChatHistory = { showChatHistory() },
            onStartNewChat = { startNewChat() },
            agentStorageScope = bittuCore.localAgentScope,
            onBhashaX = { openBhashaX() },
            onChooseBhashaXPdf = { callback -> launchBhashaXPdfPicker(callback) },
            onChooseImage = { question -> requestImageAnalysis(question) },
            onCapturePhoto = { launchCameraCapture() },
            onPickGalleryPhoto = { launchGalleryAttachmentPicker() },
            onPickPdf = { launchPdfAnalyzePicker() },
            onSearchPosters = { title -> searchMoviePosters(title) },
            onListen = { requestMicrophoneAndListen() },
            onLiveTalk = { startLiveTalkSession() },
            onWakeWord = { startWakeWordAssistant() },
            onAssistantSetup = { requestAssistantRole() },
            onProfile = {
                bittuCore.showProfilePicker(this) { selected ->
                    appendChat("BITTU: $selected active. Memory alag rahegi.")
                    speak("$selected active kar diya.")
                }
            },
            onLocation = { requestLocationPermission() },
            onNotifications = { requestOptionalNotificationPermission() },
            onDiagnostics = { showDiagnostics() },
            onStopListening = { stopListening() },
            onStopSpeech = { stopSpeech() },
            onSpeakLastReply = { speakLastAssistantReply() },
            onToggleMute = { toggleSpeechMute() },
            onLogout = { confirmSignOut() },
            onPrivacyPolicy = { openPrivacyPolicy() },
            onDeleteAccount = { confirmDeleteAccount() },
            onLoadMemory = { bittuCore.memoryItems() },
            onDeleteMemory = { note, callback -> deleteMemoryItem(note, callback) },
            onSignIn = { showAuthScreen("Sign in to unlock BITTU cloud AI and memory.") },
            onLoadAdvancedMemories = { callback -> loadAdvancedMemoryItems(callback) },
            onSaveAdvancedMemory = { note, projectTag, callback ->
                saveAdvancedMemoryItem(note, projectTag, callback)
            },
            onDeleteAdvancedMemoryItem = { itemId, callback ->
                deleteAdvancedMemoryItem(itemId, callback)
            },
            onSearchAdvancedMemory = { query, projectTag, callback ->
                searchAdvancedMemoryItems(query, projectTag, callback)
            }
        )
        bittuCore.saveChatTranscript(conversation.text.toString())
        setContentView(dashboard!!.create())
        registerVoiceChatReceiver()
        drainPendingVoiceTranscript()
        registerNetworkMonitor()
        handleContactPickerIntent(intent)
        consumePendingSharedYoutube()

        if (assistantInvocationPending || isAssistantInvocation(intent)) {
            consumeAssistantInvocation()
        }
        intent.getStringExtra(EXTRA_PENDING_TORCH_COMMAND)?.let { command ->
            status.post {
                pendingTorchCommand = command
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    pendingTorchCommand = null
                    handleVoiceCommand(command)
                } else {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
                }
            }
        }
        restoreWakeWordIfEnabled()
    }

    private fun restoreWakeWordIfEnabled() {
        val prefs = getSharedPreferences("bittu_wake_word_status", MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", false)) return

        val microphoneGranted =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!microphoneGranted || !notificationsGranted) {
            prefs.edit()
                .putString("message", "Hey Bittu paused. Microphone and notification permissions are required.")
                .putBoolean("active", false)
                .putBoolean("enabled", false)
                .apply()
            if (::status.isInitialized) {
                status.text = "Hey Bittu paused — permissions required."
            }
            return
        }
        startWakeWordService()
    }


    private fun restoreCloudMemorySnapshot(): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val token = authRepository.validAccessToken()
            val sessionId = bittuCore.sessionId
            val url = API_URL.substringBefore("/chat") + "/memory?session_id=" + Uri.encode(sessionId)
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            val getCode = connection.responseCode
            android.util.Log.i("BITTU_MEMORY", "cloud_memory_get status_code=$getCode")
            if (getCode !in 200..299) return false
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val cloudContent = JSONObject(body).optString("content", "")
            bittuCore.restoreMemoryContext(cloudContent)

            // Upload a merged snapshot when the device contains notes the cloud lacks.
            val mergedContent = bittuCore.memoryContext()
            if (mergedContent.isNotBlank() && mergedContent != cloudContent) {
                connection.disconnect()
                connection = (URL(API_URL.substringBefore("/chat") + "/memory")
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    connectTimeout = 10000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                val payload = JSONObject()
                    .put("session_id", sessionId)
                    .put("content", mergedContent)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val putCode = connection.responseCode
                android.util.Log.i(
                    "BITTU_MEMORY",
                    "restore_merge_put status_code=$putCode content_chars=${mergedContent.length}"
                )
                return putCode in 200..299
            }
            true
        } catch (_: Exception) {
            // Local memory is preserved and the dashboard reports cloud sync as pending.
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun syncCloudMemorySnapshot() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) return
        val sessionId = bittuCore.sessionId
        val content = bittuCore.memoryContext().take(4000)
        if (content.isBlank()) {
            statusOrNull("Abhi save karne ke liye koi personal memory nahi hai.")
            return
        }
        android.util.Log.i("BITTU_MEMORY", "cloud_memory_put_start content_chars=" + content.length)
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                val url = API_URL.substringBefore("/chat") + "/memory"
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    connectTimeout = 10000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $token")
                }
                val payload = JSONObject()
                    .put("session_id", sessionId)
                    .put("content", content)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                android.util.Log.i(
                    "BITTU_MEMORY",
                    "cloud_memory_put status_code=$code content_chars=${content.length}"
                )
                if (code !in 200..299) {
                    runOnUiThread { statusOrNull("Cloud memory sync failed (HTTP $code). Check your connection.") }
                }
            } catch (_: Exception) {
                runOnUiThread { statusOrNull("Cloud memory is not synced yet. Try again online.") }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun clearCloudMemorySnapshot() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) return
        val sessionId = bittuCore.sessionId
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                val url = API_URL.substringBefore("/chat") +
                    "/memory?session_id=" + Uri.encode(sessionId)
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                    connectTimeout = 10000
                    readTimeout = 12000
                    setRequestProperty("Authorization", "Bearer $token")
                }
                if (connection.responseCode !in 200..299) {
                    runOnUiThread { statusOrNull("Cloud memory could not be cleared. Retry while online.") }
                }
            } catch (_: Exception) {
                runOnUiThread { statusOrNull("Cloud memory clear is waiting for internet.") }
            } finally {
                connection?.disconnect()
            }
        }
    }


    private fun advancedMemoryRequest(
        method: String,
        path: String,
        payload: JSONObject? = null
    ): JSONObject {
        var connection: HttpURLConnection? = null
        try {
            val token = authRepository.validAccessToken()
            connection = (URL(API_BASE_URL + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10000
                readTimeout = 15000
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (payload != null) {
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val safeDetail = runCatching {
                    JSONObject(responseText).optString("detail").take(180)
                }.getOrDefault("")
                throw IllegalStateException(
                    safeDetail.ifBlank { "BITTU memory service returned HTTP $code." }
                )
            }
            return if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseAdvancedMemoryItems(response: JSONObject): List<BittuAdvancedMemoryItem> {
        val rows = response.optJSONArray("items") ?: response.optJSONArray("results") ?: JSONArray()
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            BittuAdvancedMemoryItem(
                id = id,
                content = row.optString("content"),
                memoryType = row.optString("memory_type", "fact"),
                projectTag = row.optString("project_tag", "default"),
                importance = row.optDouble("importance", 0.5)
            )
        }
    }

    private fun loadAdvancedMemoryItems(callback: AdvancedMemoryLoadCallback) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            callback(emptyList(), "Advanced cloud memory ke liye sign in karein.")
            return
        }
        networkExecutor.execute {
            try {
                val response = advancedMemoryRequest("GET", "/memory/items?limit=50")
                val items = parseAdvancedMemoryItems(response)
                runOnUiThread { callback(items, null) }
            } catch (error: Exception) {
                runOnUiThread {
                    callback(emptyList(), error.message ?: "Saved memories load nahi hui.")
                }
            }
        }
    }

    private fun saveAdvancedMemoryItem(
        content: String,
        projectTag: String,
        callback: (Boolean, String?) -> Unit
    ) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            callback(false, "Cloud long-term memory ke liye sign in karein.")
            return
        }
        networkExecutor.execute {
            try {
                val payload = JSONObject()
                    .put("content", content.take(8000))
                    .put("project_tag", projectTag.take(80).ifBlank { "default" })
                    .put("memory_type", "fact")
                    .put("importance", 0.7)
                    .put("source", "user")
                advancedMemoryRequest("POST", "/memory/items", payload)
                runOnUiThread { callback(true, null) }
            } catch (error: Exception) {
                runOnUiThread {
                    callback(false, error.message ?: "Memory save nahi hui.")
                }
            }
        }
    }

    private fun deleteAdvancedMemoryItem(
        itemId: String,
        callback: (Boolean) -> Unit
    ) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            callback(false)
            return
        }
        networkExecutor.execute {
            val deleted = runCatching {
                val safeId = Uri.encode(itemId)
                advancedMemoryRequest("DELETE", "/memory/items/$safeId")
                true
            }.getOrDefault(false)
            runOnUiThread { callback(deleted) }
        }
    }

    private fun searchAdvancedMemoryItems(
        query: String,
        projectTag: String,
        callback: AdvancedMemoryLoadCallback
    ) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            callback(emptyList(), "Search ke liye sign in karein.")
            return
        }
        networkExecutor.execute {
            try {
                val payload = JSONObject()
                    .put("query", query.take(500))
                    .put("project_tag", projectTag.take(80).ifBlank { "default" })
                    .put("limit", 30)
                val response = advancedMemoryRequest("POST", "/memory/search", payload)
                runOnUiThread { callback(parseAdvancedMemoryItems(response), null) }
            } catch (error: Exception) {
                runOnUiThread {
                    callback(emptyList(), error.message ?: "Memory search nahi ho paayi.")
                }
            }
        }
    }

    private fun deleteMemoryItem(note: String, callback: (Boolean) -> Unit) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            callback(bittuCore.removeMemory(note))
            return
        }
        val sessionId = bittuCore.sessionId
        val remaining = bittuCore.memoryItems().filterNot { it.equals(note, ignoreCase = true) }
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            var deleted = false
            try {
                val token = authRepository.validAccessToken()
                val baseUrl = API_URL.substringBefore("/chat") + "/memory"
                val url = if (remaining.isEmpty()) {
                    baseUrl + "?session_id=" + Uri.encode(sessionId)
                } else baseUrl
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = if (remaining.isEmpty()) "DELETE" else "PUT"
                    connectTimeout = 10000
                    readTimeout = 15000
                    useCaches = false
                    setRequestProperty("Authorization", "Bearer $token")
                    if (remaining.isNotEmpty()) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                }
                if (remaining.isNotEmpty()) {
                    val payload = JSONObject()
                        .put("session_id", sessionId)
                        .put("content", remaining.joinToString("\n").take(4000))
                        .toString()
                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                android.util.Log.i(
                    "BITTU_MEMORY",
                    "single_note_delete status_code=$code remaining_count=${remaining.size}"
                )
                if (code in 200..299) deleted = bittuCore.removeMemory(note)
            } catch (error: Exception) {
                android.util.Log.w(
                    "BITTU_MEMORY",
                    "single_note_delete failed error_type=${error.javaClass.simpleName}"
                )
            } finally {
                connection?.disconnect()
            }
            runOnUiThread { callback(deleted) }
        }
    }

    private fun isMemoryClearCommand(message: String): Boolean =
        bittuCore.isMemoryClearCommand(message)

    private fun isMemorySaveCommand(message: String): Boolean =
        bittuCore.isMemorySaveCommand(message)

    private fun openPrivacyPolicy() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL)))
        } catch (_: Exception) {
            Toast.makeText(this, "Privacy Policy page could not be opened.", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDeleteAccount() {
        AlertDialog.Builder(this)
            .setTitle("Permanently delete BITTU account?")
            .setMessage(
                "This permanently deletes your BITTU sign-in account, cloud chat history, " +
                    "saved cloud memory and request records. This cannot be undone. " +
                    "Your local account memory and saved sign-in session on this phone will also be cleared."
            )
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("DELETE ACCOUNT") { _, _ -> deleteAccountPermanently() }
            .show()
    }

    private fun deleteAccountPermanently() {
        stopService(Intent(this, VoiceAssistantService::class.java))
        stopService(Intent(this, WakeWordService::class.java))
        speechRecognizer?.destroy()
        speechRecognizer = null
        statusOrNull("Deleting your BITTU account securely…")
        networkExecutor.execute {
            try {
                authRepository.deleteAccount()
                bittuCore.clearDeletedAccountData()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        dashboardCreated = false
                        showAuthScreen("Your BITTU account and associated cloud data were deleted.")
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val message = error.message?.take(200)
                            ?: "Account deletion failed. Check internet and retry."
                        statusOrNull(message)
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun confirmSignOut() {
        AlertDialog.Builder(this)
            .setTitle("Sign out of BITTU?")
            .setMessage("AI chat and cloud memory will require sign-in again. Local guest mode remains available.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sign out") { _, _ -> signOut() }
            .show()
    }

    private fun signOut() {
        stopService(Intent(this, VoiceAssistantService::class.java))
        stopService(Intent(this, WakeWordService::class.java))
        speechRecognizer?.destroy()
        speechRecognizer = null
        stopSpeech()
        networkExecutor.execute {
            try { authRepository.signOut() } catch (_: Exception) { authRepository.clearSession() }
            bittuCore.setAccountId(null)
            runOnUiThread {
                dashboardCreated = false
                showAuthScreen("You have signed out. Sign in again for cloud chat.")
            }
        }
    }

    private fun stopListening() {
        speechGeneration++
        try { speechRecognizer?.stopListening() } catch (_: Exception) {}
        speechRecognizer?.destroy()
        speechRecognizer = null
        getSharedPreferences("bittu_wake_word_status", MODE_PRIVATE).edit()
            .putString("message", "Listening stopped. Microphone released.")
            .putBoolean("active", false)
            .putBoolean("enabled", false)
            .apply()
        stopService(Intent(this, VoiceAssistantService::class.java))
        stopService(Intent(this, WakeWordService::class.java))
        statusOrNull("Listening stopped. Microphone released.")
    }

    private fun stopSpeech() {
        if (::tts.isInitialized) tts.stop()
        sendBroadcast(Intent(VoiceAssistantService.ACTION_STOP_SPEECH).setPackage(packageName))
        statusOrNull("Speech stopped.")
    }

    private fun toggleSpeechMute() {
        speechMuted = !speechMuted
        if (speechMuted && ::tts.isInitialized) tts.stop()
        sendBroadcast(Intent(VoiceAssistantService.ACTION_TOGGLE_MUTE).setPackage(packageName))
        statusOrNull(if (speechMuted) "Voice output muted." else "Voice output unmuted.")
    }

    private fun statusOrNull(message: String) {
        if (dashboardCreated && ::status.isInitialized) status.text = message
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_PENDING_CONTACT_ACTION, pendingContactAction)
        outState.putString(STATE_PENDING_CAMERA_URI, pendingCameraUri?.toString())
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            setIntent(intent)
            if (handlePasswordRecoveryIntent(intent)) return
            val sharedVideo = youtubeUrlFromShareIntent(intent)
            if (sharedVideo != null) {
                pendingSharedYoutubeUrl = sharedVideo
                if (dashboardCreated) consumePendingSharedYoutube()
                return
            }
            if (isAssistantInvocation(intent)) {
                assistantInvocationPending = true
                if (sessionRestoreComplete && !dashboardCreated) {
                    bittuCore.setAccountId(null)
                    createAssistantDashboard()
                }
                if (dashboardCreated) consumeAssistantInvocation()
            } else if (dashboardCreated) {
                handleContactPickerIntent(intent)
            }
        }
    }

    private fun isAssistantInvocation(source: Intent?): Boolean {
        return BittuAssistantIntentPolicy.shouldStartListening(
            action = source?.action,
            startListeningExtra = source?.getBooleanExtra(EXTRA_START_LISTENING, false) == true,
            assistantInvocationExtra = source?.getBooleanExtra(EXTRA_ASSISTANT_INVOCATION, false) == true
        )
    }

    /** Consume one system assistant invocation and start one user-requested voice turn. */
    private fun consumeAssistantInvocation() {
        if (!assistantInvocationPending && !isAssistantInvocation(intent)) return
        assistantInvocationPending = false
        intent?.removeExtra(EXTRA_START_LISTENING)
        intent?.removeExtra(EXTRA_ASSISTANT_INVOCATION)
        if (intent?.action == Intent.ACTION_ASSIST) intent.action = null
        dashboard?.showVoiceWorkspace()
        status.post {
            if (!isFinishing && !isDestroyed) startAssistantListening()
        }
    }

    private fun startAssistantListening() {
        stopListening()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition is unavailable on this phone."
            speak("Is phone par speech recognition available nahi hai. Google speech services check karein.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) {
            status.text = "BITTU sun raha hai..."
            startListening()
        } else {
            pendingAssistantListen = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
        }
    }

    private fun handleContactPickerIntent(source: Intent?) {
        val actionName = source?.getStringExtra(EXTRA_CONTACT_ACTION) ?: return
        source.removeExtra(EXTRA_CONTACT_ACTION)
        val action = PhoneCommandRouter.ContactAction.values()
            .firstOrNull { it.name == actionName } ?: return
        status.post { launchContactPicker(action) }
    }

    private fun launchContactPicker(action: PhoneCommandRouter.ContactAction) {
        pendingContactAction = action.name
        try {
            val picker = Intent(
                Intent.ACTION_PICK,
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            )
            startActivityForResult(picker, CONTACT_PICK_REQUEST)
            val message = if (action == PhoneCommandRouter.ContactAction.CALL) {
                "Call ke liye contact select karein. Agli screen par Dialer khulega; call aap confirm karenge."
            } else {
                "Message ke liye contact select karein. SMS app mein message likhkar Send aap khud dabayenge."
            }
            appendChat("BITTU: $message")
            speak(message)
        } catch (_: Exception) {
            val message = "Android Contacts picker nahi khul paya. Phone app se contact select karke dobara try karein."
            appendChat("BITTU: $message")
            speak(message)
        }
    }

    private fun handlePickedPhoneContact(data: Intent?) {
        val contactUri = data?.data
        if (contactUri == null) {
            speak("Contact select nahi hua.")
            return
        }

        var displayName = "Selected contact"
        var phoneNumber = ""
        try {
            contentResolver.query(
                contactUri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                    )
                    val numberIndex = cursor.getColumnIndex(
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    )
                    if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                    if (numberIndex >= 0) phoneNumber = cursor.getString(numberIndex).orEmpty()
                }
            }
        } catch (_: SecurityException) {
            speak("Android ne selected contact ka number dene ki permission nahi di.")
            return
        } catch (_: Exception) {
            speak("Selected contact ka number read nahi ho paya.")
            return
        }

        if (phoneNumber.isBlank()) {
            speak("Is contact ke liye phone number nahi mila.")
            return
        }

        if (pendingContactAction == PhoneCommandRouter.ContactAction.CALL.name) {
            AlertDialog.Builder(this)
                .setTitle("Call $displayName?")
                .setMessage("Number: $phoneNumber\nDialer khulega. Call lagane se pehle number check karein.")
                .setPositiveButton("Open Dialer") { _, _ ->
                    try {
                        startActivity(Intent(
                            Intent.ACTION_DIAL,
                            Uri.fromParts("tel", phoneNumber, null)
                        ))
                    } catch (_: Exception) {
                        speak("Phone dialer nahi khul paya.")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            try {
                startActivity(Intent(
                    Intent.ACTION_SENDTO,
                    Uri.fromParts("smsto", phoneNumber, null)
                ))
                speak("$displayName ke liye SMS composer khol diya. Message check karke Send aap khud dabayein.")
            } catch (_: Exception) {
                speak("SMS composer nahi khul paya.")
            }
        }
    }

    private fun showDiagnostics() {
        val report = BittuDiagnostics.buildReport(this)
        status.text = "BITTU self-check complete."
        AlertDialog.Builder(this)
            .setTitle("BITTU SELF CHECK")
            .setMessage(report)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun startNewChat() {
        if (!::conversation.isInitialized) return
        val greeting = "BITTU: Namaste! Main BITTU hoon. Aaj aapki kya madad kar sakta hoon?\n"
        bittuCore.startNewChatSession(greeting)
        conversation.text = greeting
        bittuCore.saveChatTranscript(greeting)
        dashboard?.openPage("chat")
        statusOrNull("Naya chat session shuru ho gaya.")
    }

    private fun showChatHistory() {
        val sessions = bittuCore.chatSessions()
        val formatter = java.text.SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault())
        val labels = sessions.map { session ->
            session.title + "\n" + formatter.format(java.util.Date(session.updatedAt))
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("BITTU Chat History")
            .setItems(labels) { _, index -> showChatSessionActions(sessions[index]) }
            .setNeutralButton("＋ New chat") { _, _ -> startNewChat() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showChatSessionActions(session: BittuChatSession) {
        AlertDialog.Builder(this)
            .setTitle(session.title)
            .setItems(arrayOf("Open chat", "Delete chat")) { _, action ->
                if (action == 0) {
                    val transcript = bittuCore.switchChatSession(session.id) ?: return@setItems
                    conversation.text = transcript.ifBlank {
                        "BITTU: Namaste! Main BITTU hoon. Aaj aapki kya madad kar sakta hoon?\n"
                    }
                    bittuCore.saveChatTranscript(conversation.text.toString())
                    dashboard?.openPage("chat")
                    statusOrNull("Purana chat khol diya gaya.")
                } else {
                    confirmDeleteChatSession(session)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmDeleteChatSession(session: BittuChatSession) {
        AlertDialog.Builder(this)
            .setTitle("Delete this chat?")
            .setMessage(
                "This removes this chat's local transcript and its cloud messages, saved session memory, and request copies. This cannot be undone."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> deleteChatSessionFromStorage(session) }
            .show()
    }

    private fun deleteChatSessionFromStorage(session: BittuChatSession) {
        val wasActive = bittuCore.sessionId == session.id
        if (bittuCore.isGuestAccount()) {
            finishLocalChatDelete(session, wasActive)
            return
        }
        if (authRepository.currentUserId().isNullOrBlank()) {
            statusOrNull("Cloud chat delete ke liye sign in karein. Local copy safe rakhi hai.")
            showAuthScreen("Sign in to delete this cloud chat.")
            return
        }

        statusOrNull("Chat aur uske cloud records delete ho rahe hain…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                val url = API_URL.substringBefore("/chat") +
                    "/chat/session?session_id=" + Uri.encode(session.id)
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                    connectTimeout = 10000
                    readTimeout = 15000
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                }
                val code = connection.responseCode
                runOnUiThread {
                    if (code in 200..299) {
                        finishLocalChatDelete(session, wasActive)
                    } else {
                        statusOrNull("Cloud chat delete nahi hui (HTTP $code). Local copy safe rakhi hai.")
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    statusOrNull("Cloud delete confirm nahi hua. Local chat ko safe rakha hai.")
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun finishLocalChatDelete(session: BittuChatSession, wasActive: Boolean) {
        if (!bittuCore.deleteChatSession(session.id)) return
        if (wasActive) {
            val nextId = bittuCore.sessionId
            val transcript = bittuCore.switchChatSession(nextId).orEmpty()
            conversation.text = transcript.ifBlank {
                "BITTU: Namaste! Main BITTU hoon. Aaj aapki kya madad kar sakta hoon?\n"
            }
            bittuCore.saveChatTranscript(conversation.text.toString())
        }
        statusOrNull("Chat aur uske saved records delete ho gaye.")
    }

    private fun appendChat(line: String) {
        // Normalize escaped newlines returned by old chat history/API strings.
        val readable = line
            .replace("\\n", "\n")
            .replace("**", "")
            .replace("`", "")
        conversation.append("\n$readable\n")
        bittuCore.saveChatTranscript(conversation.text.toString())
    }

    private fun searchMoviePosters(title: String) {
        val query = title.trim()
        if (query.length < 2) {
            Toast.makeText(this, "Movie ka naam likhein.", Toast.LENGTH_SHORT).show()
            return
        }
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            Toast.makeText(this, "Poster search ke liye BITTU mein sign in karein.", Toast.LENGTH_LONG).show()
            showAuthScreen("Sign in to search movie posters.")
            return
        }
        statusOrNull("Movie posters search ho rahe hain…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                connection = (URL("$API_BASE_URL/search/images").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 25000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Connection", "close")
                }
                val payload = JSONObject()
                    .put("query", "$query movie official poster")
                    .put("limit", 8)
                    .toString()
                connection.outputStream.use {
                    it.write(payload.toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 401) throw SecurityException("BITTU sign-in expired. Sign in again.")
                if (code == 429) throw java.io.IOException("Poster search limit reached. Retry shortly.")
                if (code !in 200..299) throw java.io.IOException("Image search unavailable (HTTP $code).")
                val response = JSONObject(body)
                if (!response.optBoolean("success", false)) {
                    throw java.io.IOException(
                        response.optString("error", "No poster image results were returned.")
                    )
                }
                val results = response.optJSONArray("results") ?: org.json.JSONArray()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        dashboard?.showPosterResults(results.toString())
                        statusOrNull(
                            if (results.length() > 0) results.length().toString() + " poster previews loaded."
                            else "No poster previews found."
                        )
                    }
                }
            } catch (error: SecurityException) {
                authRepository.clearSession()
                bittuCore.setAccountId(null)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showAuthScreen("Session expired. Sign in again for poster search.")
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val detail = if (error is java.io.IOException) {
                            error.message ?: "Image search failed."
                        } else {
                            "Poster search failed (" + error.javaClass.simpleName + ")."
                        }
                        appendChat("BITTU: $detail")
                        statusOrNull(detail)
                    }
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun launchCameraCapture() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Sign in to ask BITTU about photos.")
            return
        }
        try {
            val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "BITTU_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/BITTU"
                    )
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw java.io.IOException("Camera output file could not be created.")
                pendingCameraUri = uri
                capture.putExtra(MediaStore.EXTRA_OUTPUT, uri)
                capture.clipData = android.content.ClipData.newUri(contentResolver, "BITTU camera photo", uri)
                capture.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } else {
                pendingCameraUri = null
            }
            startActivityForResult(capture, CAMERA_CAPTURE_REQUEST)
        } catch (error: Exception) {
            pendingCameraUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            pendingCameraUri = null
            statusOrNull("Camera open nahi hua. Gallery se photo chunein.")
            Toast.makeText(this, "Camera app available nahi hai.", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchGalleryAttachmentPicker() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Sign in to ask BITTU about photos.")
            return
        }
        try {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(picker, GALLERY_ATTACHMENT_REQUEST)
        } catch (_: Exception) {
            Toast.makeText(this, "Gallery picker open nahi hua.", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchPdfAnalyzePicker() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Sign in to summarize or translate a PDF.")
            return
        }
        try {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/pdf"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(picker, PDF_ANALYZE_REQUEST)
        } catch (_: Exception) {
            Toast.makeText(this, "PDF picker open nahi hua.", Toast.LENGTH_LONG).show()
        }
    }

    /** Open the OS file picker for authenticated BITTU Knowledge Vault ingestion. */
    fun chooseKnowledgeFile() {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Knowledge Vault mein file add karne ke liye sign in karein.")
            return
        }
        val mimeTypes = arrayOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv",
            "text/tab-separated-values",
            "text/plain",
            "text/markdown",
            "text/html",
            "text/rtf",
            "application/rtf",
            "application/json",
            "application/xml",
            "text/xml",
            "text/yaml"
        )
        try {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(picker, KNOWLEDGE_UPLOAD_REQUEST)
        } catch (_: Exception) {
            Toast.makeText(this, "Knowledge file picker open nahi hua.", Toast.LENGTH_LONG).show()
        }
    }

    private fun knowledgeFileDisplayName(uri: Uri): String {
        val fromProvider = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
        return (fromProvider ?: uri.lastPathSegment ?: "knowledge-file")
            .substringAfterLast('/')
            .replace(Regex("[\\r\\n\\\"\\\\]"), "_")
            .take(180)
    }

    private fun readKnowledgeFileBounded(uri: Uri): ByteArray {
        val maximum = 10 * 1024 * 1024
        val input = contentResolver.openInputStream(uri)
            ?: throw java.io.IOException("Selected file ko read nahi kar paaya.")
        return input.use { source ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                if (output.size() + count > maximum) {
                    throw java.io.IOException("Knowledge file 10 MB se chhoti honi chahiye.")
                }
                output.write(buffer, 0, count)
            }
            if (output.size() == 0) {
                throw java.io.IOException("Selected file khaali hai.")
            }
            output.toByteArray()
        }
    }

    private fun uploadKnowledgeDocument(uri: Uri) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Knowledge file upload karne ke liye sign in karein.")
            return
        }
        val filename = knowledgeFileDisplayName(uri)
        dashboard?.setThinking(true)
        statusOrNull("BITTU file ko safely read aur index kar raha hai…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val bytes = readKnowledgeFileBounded(uri)
                val token = authRepository.validAccessToken()
                val boundary = "BITTU-" + UUID.randomUUID().toString().replace("-", "")
                val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
                connection = (URL("$API_BASE_URL/knowledge/upload").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 120000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    setRequestProperty("Connection", "close")
                }
                connection.outputStream.buffered().use { output ->
                    fun writeText(value: String) {
                        output.write(value.toByteArray(Charsets.UTF_8))
                    }
                    writeText("--$boundary\r\n")
                    writeText("Content-Disposition: form-data; name=\"project_tag\"\r\n\r\ndefault\r\n")
                    writeText("--$boundary\r\n")
                    writeText("Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"\r\n")
                    writeText("Content-Type: $mimeType\r\n\r\n")
                    output.write(bytes)
                    writeText("\r\n--$boundary--\r\n")
                    output.flush()
                }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 401) {
                    throw SecurityException("BITTU sign-in expire ho gaya. Dobara sign in karein.")
                }
                if (code !in 200..299) {
                    val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                    throw java.io.IOException(
                        detail?.takeIf { it.isNotBlank() }
                            ?: "Knowledge upload fail hua (HTTP $code)."
                    )
                }
                val result = JSONObject(body)
                if (!result.optBoolean("success", false)) {
                    throw java.io.IOException("BITTU ne document indexing confirm nahi ki.")
                }
                val chunks = result.optInt("chunks_created", 0)
                val semantic = result.optInt("semantic_indexed_chunks", 0)
                runOnUiThread {
                    appendChat("YOU: [Knowledge file] $filename")
                    appendChat(
                        "BITTU: $filename Knowledge Vault mein add ho gayi. " +
                            "$chunks text chunks indexed; semantic chunks $semantic."
                    )
                    statusOrNull("Knowledge Vault updated: $filename")
                    Toast.makeText(
                        this,
                        "File Knowledge Vault mein add ho gayi.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (error: Exception) {
                val detail = error.message?.take(220)
                    ?: "Knowledge document upload fail hua."
                runOnUiThread {
                    statusOrNull(detail)
                    Toast.makeText(this, detail, Toast.LENGTH_LONG).show()
                }
            } finally {
                connection?.disconnect()
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }


    /** Save a structured, account-scoped memory item and create its vector when available. */
    fun saveSemanticMemory(rawContent: String) {
        val content = rawContent.trim()
        if (content.length < 2) {
            Toast.makeText(this, "Memory mein thoda aur detail likhein.", Toast.LENGTH_SHORT).show()
            return
        }
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Semantic Memory Vault use karne ke liye sign in karein.")
            return
        }
        dashboard?.setThinking(true)
        statusOrNull("Memory Vault mein save kar raha hoon…")
        networkExecutor.execute {
            try {
                val token = authRepository.validAccessToken()
                val result = postAdvancedMemoryRequest(
                    "/memory/items",
                    JSONObject()
                        .put("content", content.take(8000))
                        .put("project_tag", "default")
                        .put("memory_type", "fact")
                        .put("importance", 0.7)
                        .put("source", "user"),
                    token,
                )
                if (!result.optBoolean("success", false)) {
                    throw java.io.IOException("BITTU ne memory save confirm nahi ki.")
                }
                val semantic = result.optBoolean("semantic_indexed", false)
                runOnUiThread {
                    statusOrNull(
                        if (semantic) "Memory saved · semantic search ready."
                        else "Memory saved · keyword search ready."
                    )
                    Toast.makeText(
                        this,
                        if (semantic) "Memory saved and vector indexed."
                        else "Memory saved; semantic embedding unavailable, keyword search active.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (error: Exception) {
                val detail = error.message?.take(220) ?: "Memory save nahi ho paayi."
                runOnUiThread {
                    statusOrNull(detail)
                    Toast.makeText(this, detail, Toast.LENGTH_LONG).show()
                }
            } finally {
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }

    /** Explicitly search both structured memories and uploaded Knowledge Vault documents. */
    fun searchSemanticMemory(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.length < 2) {
            Toast.makeText(this, "Search ke liye kam se kam 2 characters likhein.", Toast.LENGTH_SHORT).show()
            return
        }
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            showAuthScreen("Semantic Memory Search ke liye sign in karein.")
            return
        }
        dashboard?.setThinking(true)
        statusOrNull("Memory aur Knowledge Vault search ho rahe hain…")
        networkExecutor.execute {
            val sections = mutableListOf<String>()
            try {
                val token = authRepository.validAccessToken()

                try {
                    val memory = postAdvancedMemoryRequest(
                        "/memory/search",
                        JSONObject().put("query", query.take(500)).put("limit", 8),
                        token,
                    )
                    val memoryMode = memory.optString("search_mode", "keyword_fallback")
                    val items = memory.optJSONArray("items") ?: JSONArray()
                    sections.add("SAVED MEMORY · " + memoryMode)
                    if (items.length() == 0) {
                        sections.add("Koi matching saved memory nahi mili.")
                    } else {
                        for (index in 0 until items.length()) {
                            val item = items.optJSONObject(index) ?: continue
                            val kind = item.optString("memory_type", "fact")
                            val project = item.optString("project_tag", "default")
                            val text = item.optString("content", "").take(900)
                            if (text.isNotBlank()) {
                                sections.add((index + 1).toString() + ". [" + kind + " · " + project + "] " + text)
                            }
                        }
                    }
                } catch (error: Exception) {
                    sections.add("SAVED MEMORY · " + (error.message?.take(160) ?: "temporarily unavailable"))
                }

                try {
                    val knowledge = postAdvancedMemoryRequest(
                        "/knowledge/search",
                        JSONObject().put("query", query.take(500)).put("limit", 6),
                        token,
                    )
                    val knowledgeMode = knowledge.optString("search_mode", "keyword_fallback")
                    val results = knowledge.optJSONArray("results") ?: JSONArray()
                    sections.add("")
                    sections.add("KNOWLEDGE DOCUMENTS · " + knowledgeMode)
                    if (results.length() == 0) {
                        sections.add("Koi matching document passage nahi mila.")
                    } else {
                        for (index in 0 until results.length()) {
                            val item = results.optJSONObject(index) ?: continue
                            val title = item.optString("document_title", "Saved document").take(100)
                            val chunk = item.optInt("chunk_index", 0) + 1
                            val text = item.optString("content", "").take(900)
                            if (text.isNotBlank()) {
                                sections.add((index + 1).toString() + ". " + title + " · part " + chunk + "\n" + text)
                            }
                        }
                    }
                } catch (error: Exception) {
                    sections.add("KNOWLEDGE DOCUMENTS · " + (error.message?.take(160) ?: "temporarily unavailable"))
                }

                val output = sections.joinToString("\n\n").take(7000)
                runOnUiThread {
                    statusOrNull("Memory search complete.")
                    val resultText = TextView(this).apply {
                        text = output.ifBlank { "Koi result nahi mila." }
                        textSize = 14f
                        setTextColor(Color.WHITE)
                        setPadding(36, 28, 36, 28)
                    }
                    val scroll = ScrollView(this).apply { addView(resultText) }
                    AlertDialog.Builder(this)
                        .setTitle("BITTU Memory Search")
                        .setView(scroll)
                        .setPositiveButton("Close", null)
                        .show()
                }
            } catch (error: Exception) {
                val detail = error.message?.take(220) ?: "Memory search fail hui."
                runOnUiThread {
                    statusOrNull(detail)
                    Toast.makeText(this, detail, Toast.LENGTH_LONG).show()
                }
            } finally {
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }

    private fun postAdvancedMemoryRequest(
        path: String,
        payload: JSONObject,
        token: String,
    ): JSONObject {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$API_BASE_URL$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 20000
                doOutput = true
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "close")
            }
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code == 401) {
                throw SecurityException("BITTU sign-in expire ho gaya. Dobara sign in karein.")
            }
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                throw java.io.IOException(
                    detail?.takeIf { it.isNotBlank() } ?: "BITTU Memory API returned HTTP $code."
                )
            }
            return JSONObject(body)
        } finally {
            connection?.disconnect()
        }
    }

    private fun keepPickedUriPermission(uri: Uri, data: Intent?) {
        val flags = data?.flags?.and(Intent.FLAG_GRANT_READ_URI_PERMISSION) ?: 0
        if (flags != 0) {
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
        }
    }

    private fun saveCameraThumbnail(bitmap: Bitmap): Uri {
        val target = File(cacheDir, "bittu-camera-${System.currentTimeMillis()}.jpg")
        FileOutputStream(target).use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                throw java.io.IOException("Camera photo could not be saved.")
            }
        }
        return Uri.fromFile(target)
    }

    private fun showImageAttachmentActions(uri: Uri) {
        val actions = arrayOf(
            "Is photo ka saar batao",
            "Photo mein likha question step-by-step solve karo",
            "Photo ka text padho",
            "Photo ke text ka Hindi mein anuvad karo",
            "Apna sawaal poochho"
        )
        AlertDialog.Builder(this)
            .setTitle("Photo se kya karna hai?")
            .setMessage(
                "Photo ka jawab dene ke liye BITTU ise AI service ko bhejega. " +
                    "Yeh BITTU chat memory mein save nahi hoti. Private photo, password ya ID na bhejein."
            )
            .setItems(actions) { _, index ->
                val prompt = when (index) {
                    0 -> "Is photo ka saar aur ismein kya dikh raha hai, simple Hindi mein samjhao."
                    1 -> "Photo mein likhe academic question ko dhyan se padho aur simple Hindi/Hinglish mein step-by-step solve karo. Given data, formula, calculation aur final answer dikhao. Jo text saaf na ho use guess mat karo."
                    2 -> "Photo mein dikh raha saara padhne layak text padho aur saaf likho."
                    3 -> "Photo mein dikh rahe text ka Hindi mein anuvad karo."
                    else -> null
                }
                if (prompt != null) {
                    analyzeSelectedImage(uri, prompt)
                } else {
                    showCustomAttachmentQuestion(uri, isPdf = false)
                }
            }
            .setNegativeButton("Abhi nahi", null)
            .show()
    }

    private fun showPdfAttachmentActions(uri: Uri) {
        val actions = arrayOf(
            "Poore PDF ka saar batao",
            "PDF ke questions step-by-step solve karo",
            "PDF ko saral Hindi mein translate karo",
            "Mukhya points aur important dates nikalo",
            "Apna sawaal poochho"
        )
        AlertDialog.Builder(this)
            .setTitle("PDF se kya karna hai?")
            .setMessage(
                "PDF ka text jawab banane ke liye BITTU AI ko bheja jayega. " +
                    "Yeh BITTU chat memory mein save nahi hota. Password ya private document na bhejein. " +
                    "Scanned PDF ke liye BhashaX OCR chunein."
            )
            .setItems(actions) { _, index ->
                val prompt = when (index) {
                    0 -> "Is poore PDF ka saar simple Hindi mein batao. Har section ke main points aur conclusion likho."
                    1 -> "PDF ke academic questions ko simple Hindi/Hinglish mein step-by-step solve karo. Har question ke liye given data, formula, calculation aur final answer do. Jo information PDF mein na ho, use invent mat karo."
                    2 -> "Is poore PDF ka text saral aur natural Hindi mein translate karo. Headings aur meaning ko preserve karo."
                    3 -> "Is PDF ke important points, definitions, names aur dates ki bullet list banao."
                    else -> null
                }
                if (prompt != null) analyzeSelectedPdf(uri, prompt)
                else showCustomAttachmentQuestion(uri, isPdf = true)
            }
            .setNegativeButton("Abhi nahi", null)
            .show()
    }

    private fun showCustomAttachmentQuestion(uri: Uri, isPdf: Boolean) {
        val question = EditText(this).apply {
            hint = if (isPdf) "Is PDF ke baare mein kya poochhna hai?" else "Is photo ke baare mein kya poochhna hai?"
            setTextColor(BittuDesignSystem.TextPrimary)
            setHintTextColor(BittuDesignSystem.TextSecondary)
            background = BittuDesignSystem.input(this@MainActivity)
            setPadding(18, 14, 18, 14)
            minLines = 2
            maxLines = 4
        }
        AlertDialog.Builder(this)
            .setTitle("BITTU se sawaal poochhein")
            .setView(question)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Bhejein") { _, _ ->
                val text = question.text.toString().trim()
                if (text.isBlank()) {
                    Toast.makeText(this, "Pehle apna sawaal likhein.", Toast.LENGTH_SHORT).show()
                } else if (isPdf) {
                    analyzeSelectedPdf(uri, text)
                } else {
                    analyzeSelectedImage(uri, text)
                }
            }
            .show()
    }

    private fun requestImageAnalysis(question: String) {
        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            Toast.makeText(this, "Photo analysis ke liye BITTU mein sign in karein.", Toast.LENGTH_LONG).show()
            showAuthScreen("Sign in to use BITTU photo analysis.")
            return
        }
        pendingVisionQuestion = question.ifBlank {
            "Is photo mein kya dikh raha hai? Simple Hindi mein samjhao."
        }
        AlertDialog.Builder(this)
            .setTitle("Analyze a photo with BITTU?")
            .setMessage(
                "Chosen photo BITTU server ke through an external AI vision provider ko bheji jayegi. " +
                    "Photo BITTU cloud chat memory mein save nahi hoti, lekin provider ki apni processing policy apply hoti hai. " +
                    "Private IDs, passwords, bank details ya confidential photos select na karein."
            )
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("CHOOSE PHOTO") { _, _ ->
                try {
                    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        type = "image/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivityForResult(picker, IMAGE_PICK_REQUEST)
                } catch (_: Exception) {
                    Toast.makeText(this, "Photo picker open nahi hua.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun encodeSelectedImageAsJpegDataUrl(uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: throw java.io.IOException("Photo could not be opened.")

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw java.io.IOException("Selected file is not a readable image.")
        }

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw java.io.IOException("Photo could not be decoded.")

        val maxEdge = maxOf(decoded.width, decoded.height)
        val outputBitmap = if (maxEdge > 1280) {
            val scale = 1280f / maxEdge.toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        try {
            val output = ByteArrayOutputStream()
            if (!outputBitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)) {
                throw java.io.IOException("Photo compression failed.")
            }
            val bytes = output.toByteArray()
            if (bytes.size > 4 * 1024 * 1024) {
                throw java.io.IOException("Photo is still too large. Choose a smaller image.")
            }
            return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        } finally {
            if (outputBitmap !== decoded) outputBitmap.recycle()
            decoded.recycle()
        }
    }

    private fun analyzeSelectedImage(uri: Uri, question: String) {
        appendChat("YOU: [Photo attached] $question")
        dashboard?.setThinking(true)
        statusOrNull("BITTU photo ko samajh raha hai…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val imageDataUrl = encodeSelectedImageAsJpegDataUrl(uri)
                val token = authRepository.validAccessToken()
                connection = (URL("$API_BASE_URL/vision/analyze").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 75000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Connection", "close")
                }
                val payload = JSONObject()
                    .put("question", question)
                    .put("image_data_url", imageDataUrl)
                    .toString()
                connection.outputStream.use {
                    it.write(payload.toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()

                if (code == 401) throw SecurityException("BITTU sign-in expire ho gaya. Dobara sign in karein.")
                if (code == 429) throw java.io.IOException("Photo analysis limit abhi poori hai. Baad mein try karein.")
                if (code !in 200..299) {
                    val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                    throw java.io.IOException(detail?.takeIf { it.isNotBlank() }
                        ?: "Photo analysis service unavailable (HTTP $code).")
                }

                val response = JSONObject(body)
                if (!response.optBoolean("success", false)) {
                    throw java.io.IOException("BITTU photo ka jawab nahi de paya.")
                }
                val answer = response.optString("answer", "").trim()
                if (answer.isBlank()) throw java.io.IOException("BITTU ko photo samajh nahi aayi.")

                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        appendChat("BITTU: $answer")
                        statusOrNull("Photo ka jawab taiyar hai.")
                    }
                }
            } catch (error: SecurityException) {
                authRepository.clearSession()
                bittuCore.setAccountId(null)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showAuthScreen("Session expire ho gaya. Photo analysis ke liye dobara sign in karein.")
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val detail = when (error) {
                            is java.net.SocketTimeoutException -> "Photo analysis mein der ho gayi. Dobara try karein."
                            is java.net.UnknownHostException -> "BITTU server tak pahunch nahi pa raha."
                            is java.io.IOException -> error.message ?: "Photo ya network mein dikkat hai."
                            else -> "Photo analysis fail hua (" + error.javaClass.simpleName + ")."
                        }
                        appendChat("BITTU: $detail")
                        statusOrNull(detail)
                    }
                }
            } finally {
                connection?.disconnect()
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }

    private fun encodeSelectedPdfAsBase64(uri: Uri): String {
        val output = ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > 5 * 1024 * 1024) {
                    throw java.io.IOException("PDF 5 MB se chhoti honi chahiye.")
                }
                output.write(buffer, 0, count)
            }
        } ?: throw java.io.IOException("PDF file open nahi ho payi.")
        val bytes = output.toByteArray()
        if (bytes.isEmpty()) throw java.io.IOException("PDF file khaali hai.")
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun validatePdfForUpload(uri: Uri) {
        contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            val size = descriptor.length
            if (size > 5L * 1024L * 1024L) {
                throw java.io.IOException("PDF 5 MB se chhoti honi chahiye.")
            }
        }
        val fileDescriptor = contentResolver.openFileDescriptor(uri, "r")
            ?: throw java.io.IOException("PDF file open nahi ho payi.")
        val pageCount = try {
            android.graphics.pdf.PdfRenderer(fileDescriptor).use { renderer ->
                renderer.pageCount
            }
        } finally {
            fileDescriptor.close()
        }
        if (pageCount > 20) {
            throw java.io.IOException("BITTU ek baar mein adhiktam 20 PDF pages padh sakta hai. Pages kam karke dobara bhejein.")
        }
        if (pageCount <= 0) throw java.io.IOException("PDF mein readable pages nahi mile.")
    }

    private fun analyzeSelectedPdf(uri: Uri, question: String) {
        appendChat("YOU: [PDF attached] $question")
        dashboard?.setThinking(true)
        statusOrNull("BITTU PDF padh raha hai…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                validatePdfForUpload(uri)
                val encodedPdf = encodeSelectedPdfAsBase64(uri)
                val token = authRepository.validAccessToken()
                val selectedModel = getSharedPreferences("bittu_ai_hub_v1", MODE_PRIVATE)
                    .getString("selected_model", "auto")
                connection = (URL("$API_BASE_URL/documents/analyze").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 120000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Connection", "close")
                }
                val payloadObject = JSONObject()
                    .put("question", question)
                    .put("pdf_base64", encodedPdf)
                if (!selectedModel.isNullOrBlank() &&
                    !selectedModel.equals("auto", ignoreCase = true)
                ) {
                    payloadObject.put("selected_model", selectedModel)
                }
                val payload = payloadObject.toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 401) throw SecurityException("BITTU sign-in expire ho gaya. Dobara sign in karein.")
                if (code == 429) throw java.io.IOException("Document analysis limit poori hai. Baad mein try karein.")
                if (code !in 200..299) {
                    val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                    throw java.io.IOException(detail?.takeIf { it.isNotBlank() }
                        ?: "PDF service unavailable (HTTP $code).")
                }
                val response = JSONObject(body)
                if (!response.optBoolean("success", false)) {
                    throw java.io.IOException("BITTU PDF ka jawab nahi de paya.")
                }
                val answer = response.optString("answer", "").trim()
                if (answer.isBlank()) throw java.io.IOException("PDF se jawab nahi mila.")
                val pages = response.optInt("pages_processed", 0)
                val total = response.optInt("total_pages", pages)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        appendChat("BITTU: $answer")
                        statusOrNull("PDF taiyar · $pages/$total pages padhe gaye.")
                    }
                }
            } catch (error: SecurityException) {
                authRepository.clearSession()
                bittuCore.setAccountId(null)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showAuthScreen("Session expire ho gaya. PDF analysis ke liye dobara sign in karein.")
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val detail = when (error) {
                            is java.net.SocketTimeoutException -> "PDF analysis mein der ho gayi. Dobara try karein."
                            is java.net.UnknownHostException -> "BITTU server tak pahunch nahi pa raha."
                            is java.io.IOException -> error.message ?: "PDF ya network mein dikkat hai."
                            else -> "PDF analysis fail hua (" + error.javaClass.simpleName + ")."
                        }
                        appendChat("BITTU: $detail")
                        statusOrNull(detail)
                    }
                }
            } finally {
                connection?.disconnect()
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }

    private fun launchBhashaXPdfPicker(callback: ValueCallback<Array<Uri>>): Boolean {
        pendingBhashaXFileCallback?.onReceiveValue(null)
        pendingBhashaXFileCallback = callback
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            startActivityForResult(picker, BHASHAX_PDF_PICK_REQUEST)
            true
        } catch (_: Exception) {
            pendingBhashaXFileCallback = null
            callback.onReceiveValue(null)
            Toast.makeText(this, "PDF picker open nahi hua.", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun openBhashaX() {
        AlertDialog.Builder(this)
            .setTitle("Bhasha-X · PDF Translator")
            .setMessage(
                "Bhasha-X browser mein khulega. PDF text OCR/translation ke liye third-party services ko bheja ja sakta hai. Confidential ya personal documents upload na karein."
            )
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("OPEN BHASHA-X") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BHASHAX_URL)))
                } catch (_: Exception) {
                    Toast.makeText(this, "Browser nahi khul paya. Internet aur browser check karein.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            status.text = "Default assistant selection is available on Android 10 and newer."
            try {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
            return
        }

        val roleManager = getSystemService(RoleManager::class.java)
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            status.text = "This Android version does not expose the assistant app role."
            return
        }
        if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            showSideButtonSetupInstructions()
            return
        }

        try {
            startActivityForResult(
                roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT),
                ASSISTANT_ROLE_REQUEST
            )
        } catch (error: Exception) {
            status.text = "BITTU assistant setup could not open: ${error.message ?: "system settings error"}"
        }
    }

    private fun showSideButtonSetupInstructions() {
        AlertDialog.Builder(this)
            .setTitle("BITTU assistant selected")
            .setMessage(
                "Ab Samsung Settings mein jaakar Side button ka Long press set karein:\n\n" +
                    "Settings → Advanced features → Side button → Long press → Digital assistant → " +
                    "Settings icon → BITTU AI.\n\n" +
                    "Agar menu alag ho, Apps → Choose default apps → Digital assistant app mein BITTU AI select karein. " +
                    "Uske baad Side/Power button hold karne par BITTU khulega aur microphone permission milne par sunna shuru karega."
            )
            .setPositiveButton("OPEN SETTINGS") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (_: Exception) {
                    // Keep the instructions visible if the Settings app cannot be opened.
                }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun requestMicrophoneAndListen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            pendingAssistantListen = false
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
        }
    }

    /**
     * Start an explicit, visible, turn-by-turn voice conversation.
     * The foreground service listens again after each spoken reply until the
     * user says "Bittu band" or taps Stop. It is not simultaneous full-duplex audio.
     */
    private fun startLiveTalkSession() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveTalkStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingLiveTalkStart = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_REQUEST)
            return
        }
        startLiveTalkService()
    }

    private fun startLiveTalkService() {
        pendingLiveTalkStart = false
        try {
            // Release any tap-to-speak recognizer or wake-word microphone before
            // starting the single foreground voice session.
            stopListening()
            val voiceIntent = Intent(this, VoiceAssistantService::class.java).apply {
                action = VoiceAssistantService.ACTION_START
                putExtra(VoiceAssistantService.EXTRA_RETURN_TO_WAKE_WORD, false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(voiceIntent)
            } else {
                startService(voiceIntent)
            }
            status.text = "BITTU LIVE TALK active. Har reply ke baad phir boliye. Stop ke liye button ya 'Bittu band' boliye."
        } catch (_: Exception) {
            status.text = "Live Talk start nahi hua. BITTU ko kholkar microphone aur notification permissions check karein."
            Toast.makeText(this, "BITTU Live Talk start nahi ho paya.", Toast.LENGTH_LONG).show()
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

        // AudioRecord and SpeechRecognizer cannot reliably listen at the same time.
        try { speechRecognizer?.cancel() } catch (_: Exception) {}
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        speechRecognizer = null
        stopService(Intent(this, VoiceAssistantService::class.java))
        stopService(Intent(this, WakeWordService::class.java))

        val wakePrefs = getSharedPreferences("bittu_wake_word_status", MODE_PRIVATE)
        wakePrefs.edit()
            .putString("message", "Hey Bittu service start ho rahi hai…")
            .putBoolean("active", false)
            .putBoolean("enabled", true)
            .apply()
        try {
            val intent = Intent(this, WakeWordService::class.java).apply {
                action = WakeWordService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            status.text = "Hey Bittu service start ho rahi hai…"
            status.postDelayed({
                if (!isFinishing && !isDestroyed &&
                    status.text.toString() == "Hey Bittu service start ho rahi hai…") {
                    status.text = wakePrefs.getString(
                        "message",
                        "Wake-word startup status unavailable. Check the notification."
                    )
                }
            }, 1800L)
        } catch (_: Exception) {
            wakePrefs.edit()
                .putString("message", "Wake-word service start nahi hui. Dobara BITTU kholkar try karein.")
                .putBoolean("active", false)
                .putBoolean("enabled", false)
                .apply()
            status.text = "Wake-word start nahi hua. BITTU dobara kholkar try karein."
            Toast.makeText(this, "Wake-word service start nahi hui.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startListening(retryAttempt: Int = 0) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition available nahi hai."
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val generation = ++speechGeneration

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (Build.VERSION.SDK_INT >= 34) {
                putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                    RecognizerIntent.LANGUAGE_SWITCH_QUICK_RESPONSE
                )
                putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                    arrayListOf("hi-IN", "en-IN")
                )
            }
        }

        speechRecognizer?.setRecognitionListener(
            object : android.speech.RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (generation == speechGeneration) status.text = "BITTU sun raha hai..."
                }

                override fun onResults(results: Bundle?) {
                    if (generation != speechGeneration) return
                    val message = results?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )?.firstOrNull().orEmpty().trim()
                    // A power-key assistant launch is a single turn. Release the
                    // recognizer before starting network work or text-to-speech.
                    speechRecognizer?.destroy()
                    speechRecognizer = null
                    if (message.isNotBlank()) handleVoiceCommand(message, shouldSpeak = true)
                    else status.text = "Awaaz samajh nahi aayi. Dobara boliye."
                }

                override fun onError(error: Int) {
                    if (generation != speechGeneration) return
                    val retryable = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    if (retryable && retryAttempt == 0) {
                        status.text = "Awaaz clear nahi mili. Ek baar phir sun raha hoon…"
                        status.postDelayed({
                            if (!isFinishing && !isDestroyed && generation == speechGeneration) {
                                startListening(retryAttempt = 1)
                            }
                        }, 650L)
                        return
                    }
                    speechRecognizer?.destroy()
                    speechRecognizer = null
                    val message = speechErrorMessage(error)
                    status.text = "Voice input: $message"
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                    if (assistantInvocationPending.not()) speak(message)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {
                    if (generation != speechGeneration) return
                    val partial = partialResults?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )?.firstOrNull().orEmpty().trim()
                    if (partial.isNotBlank()) {
                        status.text = "BITTU sun raha hai: $partial"
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )
        try {
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            if (retryAttempt == 0 && !isFinishing && !isDestroyed) {
                status.postDelayed({ if (!isFinishing && !isDestroyed) startListening(1) }, 650L)
            } else {
                status.text = "Speech service error. Tap Listen and try again."
            }
        }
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

    private fun handleLocationCommand(message: String, shouldSpeak: Boolean = true): Boolean {
        val command = message.lowercase(Locale.ROOT)
        val current = listOf("meri location", "my location", "where am i", "मेरी लोकेशन", "मैं कहाँ").any { command.contains(it) }
        val maps = listOf("maps kholo", "map kholo", "google maps", "मैप खोलो", "नक्शा खोलो").any { command.contains(it) }
        if (!current && !maps) return false

        if (current &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermission()
            status.text = "Location permission maangi gayi hai."
            appendChat("BITTU: Location permission dein, phir command dobara boliye.")
            if (shouldSpeak) speak("Location permission dein, phir command dobara boliye.")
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
                    if (shouldSpeak) speak("Aapki recent location Maps mein khol raha hoon.")
                } else {
                    if (shouldSpeak) speak("Location abhi nahi mili. Nearby Maps search khol raha hoon.")
                }
            } else {
                if (shouldSpeak) speak("Google Maps khol raha hoon.")
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
            intent.setPackage("com.google.android.apps.maps")
            if (intent.resolveActivity(packageManager) == null) intent.setPackage(null)
            startActivity(intent)
        } catch (_: Exception) {
            if (shouldSpeak) speak("Maps nahi khul paya.")
        }
        status.text = "BITTU ready hai."
        return true
    }

    private fun handleScreenReadCommand(message: String, shouldSpeak: Boolean = true): Boolean {
        if (!BittuScreenReaderService.isReadRequest(message)) return false

        if (!BittuScreenReaderService.isConnected()) {
            appendChat("BITTU: Screen reading ke liye Android Accessibility setting mein BITTU Screen Reader ko manually ON karein. Yeh sirf aapke kehne par visible text padhega.")
            status.text = "Accessibility permission required."
            if (shouldSpeak) speak("Screen reading ke liye Accessibility setting khol raha hoon. BITTU Screen Reader ko manually on karein.")
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                status.text = "Android Settings mein Accessibility kholein."
            }
            return true
        }

        val reply = BittuScreenReaderService.readVisibleText()
        appendChat("BITTU: $reply")
        status.text = "Screen reading complete."
        if (shouldSpeak) speak("Screen ka readable text chat mein dikha diya hai.")
        return true
    }

    private fun handleVoiceCommand(
        message: String,
        shouldSpeak: Boolean = false,
        selectedModelOverride: String? = null
    ) {
        val explicitReadAloud = listOf(
            "bolkar jawab do", "awaaz mein jawab do", "awaz mein jawab do",
            "jawab suna do", "read aloud", "speak the answer",
            "बोलकर जवाब दो", "आवाज़ में जवाब दो", "जवाब सुना दो"
        ).any { message.contains(it, ignoreCase = true) }
        val speakReply = shouldSpeak || explicitReadAloud
        speakPhoneCommandReplies = speakReply
        val normalizedMessage = message.trim().lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        if (normalizedMessage in pendingAiMessages) {
            status.text = "Yeh sawaal pehle se process ho raha hai. BITTU ka jawab aane dein."
            return
        }
        appendChat("Aap: $message")
        status.text = "BITTU soch raha hai..."
        if (handleScreenReadCommand(message, speakReply)) return
        if (handleLocationCommand(message, speakReply)) return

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
            status.text = "Torch ke liye camera permission chahiye."
            appendChat("BITTU: Torch control karne ke liye camera permission allow karein.")
            requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA_REQUEST)
            return
        }

        // Phone actions must be handled locally before offline/online AI fallback.
        if (phoneCommandRouter.handleCommand(message)) {
            status.text = "BITTU ready hai."
            return
        }

        val offlineReply = bittuCore.handleOffline(message)
        if (offlineReply != null) {
            if (isMemoryClearCommand(message)) {
                clearCloudMemorySnapshot()
            } else if (isMemorySaveCommand(message)) {
                syncCloudMemorySnapshot()
            }
            appendChat("BITTU: $offlineReply")
            status.text = "BITTU offline ready hai."
            if (speakReply) speak(offlineReply)
            return
        }

        if (!hasInternetNetwork()) {
            val notice = "AI chat ke liye internet zaroori hai. Internet band hone par sirf supported phone commands aur calculator chalenge."
            appendChat("BITTU: $notice")
            status.text = "Offline — phone commands only."
            if (speakReply) speak(notice)
            return
        }

        if (bittuCore.isGuestAccount() || authRepository.currentUserId().isNullOrBlank()) {
            val notice = "AI chat aur cloud memory ke liye pehle BITTU mein Sign In karein."
            appendChat("BITTU: $notice")
            status.text = "Sign in required."
            if (speakReply) speak(notice)
            showAuthScreen(notice)
            return
        }

        status.text = "BITTU जवाब तैयार कर रहा है…"
        askBittuAI(message, speakReply, selectedModelOverride)
    }

    /**
     * Check for an internet-capable route without requiring Android's
     * NET_CAPABILITY_VALIDATED flag. Validation can lag during Wi-Fi/mobile
     * transitions; the actual API request verifies server reachability.
     */
    private fun hasInternetNetwork(): Boolean {
        val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = manager.activeNetwork
        if (active != null) {
            val capabilities = manager.getNetworkCapabilities(active)
            if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) {
                return true
            }
        }
        return manager.allNetworks.any { network ->
            manager.getNetworkCapabilities(network)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }

    private fun registerNetworkMonitor() {
        val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                updateNetworkStatus()
            }

            override fun onLost(network: Network) {
                // A different transport may already have become the default.
                updateNetworkStatus()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                updateNetworkStatus()
            }
        }
        try {
            networkCallback?.let { manager.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
            // The previous callback may already have been removed by Android.
        }
        networkCallback = callback
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                manager.registerNetworkCallback(request, callback)
            }
            updateNetworkStatus()
        } catch (_: Exception) {
            status.text = "Network monitor unavailable; connection will be checked when sending."
        }
    }

    private fun updateNetworkStatus() {
        if (!hasInternetNetwork()) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed && pendingAiMessages.isEmpty()) {
                    status.text = "Offline — no internet connection detected."
                }
            }
            return
        }

        // Only show "checking" when a new probe is actually scheduled.
        // A throttled or already-running probe must not leave a stale checking label.
        checkBittuServerHealth()
    }

    private fun checkBittuServerHealth() {
        if (!hasInternetNetwork()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastServerHealthCheckAt < 15000L) return
        if (!serverHealthCheckInFlight.compareAndSet(false, true)) return
        lastServerHealthCheckAt = now
        runOnUiThread {
            if (!isFinishing && !isDestroyed && pendingAiMessages.isEmpty()) {
                status.text = "Checking BITTU server…"
            }
        }

        healthExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$API_BASE_URL/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                }
                val code = connection.responseCode
                val body = if (code in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
                val health = runCatching { JSONObject(body) }.getOrNull()
                val healthy = code == 200 && health?.optString("status") == "healthy"
                val primaryProviderReady = health?.optBoolean("provider_ok", false) == true
                val fallbackReady = health?.optBoolean("fallback_ok", false) == true
                val rateLimiter = health?.optString("rate_limiter", "unknown") ?: "unknown"

                runOnUiThread {
                    if (!isFinishing && !isDestroyed && pendingAiMessages.isEmpty()) {
                        status.text = when {
                            !healthy -> "BITTU API unavailable (HTTP $code). Offline phone commands remain available."
                            primaryProviderReady -> "BITTU API connected · primary model configured · $rateLimiter limiter."
                            fallbackReady -> "Primary model not configured. Phone commands work offline; free fallback is in Multi-AI Hub."
                            else -> "BITTU API online, but primary AI model is not configured. Offline phone commands remain available."
                        }
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && pendingAiMessages.isEmpty()) {
                        status.text = "Internet available, but BITTU server is not reachable yet."
                    }
                }
            } finally {
                connection?.disconnect()
                serverHealthCheckInFlight.set(false)
            }
        }
    }


    private fun loadFreeModels(callback: (List<Pair<String, String>>) -> Unit) {
        networkExecutor.execute {
            val models = mutableListOf<Pair<String, String>>()
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                connection = (URL("$API_BASE_URL/v1/free-models").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 12000
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Connection", "close")
                }
                if (connection.responseCode in 200..299) {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val array = JSONObject(body).optJSONArray("models")
                    for (index in 0 until (array?.length() ?: 0)) {
                        val item = array?.optJSONObject(index) ?: continue
                        val id = item.optString("id", "").trim()
                        val name = item.optString("name", id).trim()
                        if (id == "openrouter/free" || id.endsWith(":free")) {
                            if (id.isNotBlank()) models.add(id to name.ifBlank { id })
                        }
                    }
                }
            } catch (_: Exception) {
                // Always keep the safe free-router entry available in the selector.
            } finally {
                connection?.disconnect()
            }
            if (models.none { it.first == "openrouter/free" }) {
                models.add(0, "openrouter/free" to "OpenRouter Free Router")
            }
            runOnUiThread { callback(models.distinctBy { it.first }) }
        }
    }

    private fun checkAdminStatus(callback: (Boolean?, String) -> Unit) {
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            var isAdmin: Boolean? = null
            var message = "Admin status could not be verified. Internet aur sign-in session check karein."
            try {
                val token = authRepository.validAccessToken()
                connection = (URL("$API_BASE_URL/v1/admin/status").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 12000
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Connection", "close")
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code in 200..299) {
                    val json = JSONObject(body)
                    isAdmin = json.optBoolean("is_admin", false)
                    message = if (isAdmin) {
                        "BITTU server ne is Supabase account ko Admin allowlist mein verify kiya hai."
                    } else if (json.optBoolean("admin_setup_required", false)) {
                        "Server par abhi Admin UUID allowlist configured nahi hai."
                    } else {
                        "Ye account abhi normal User hai. Sirf server owner trusted UUID ko Admin bana sakta hai."
                    }
                } else if (code == 401) {
                    message = "Sign-in session expired. Dobara sign in karein."
                } else {
                    message = "Role verification failed (HTTP $code)."
                }
            } catch (_: Exception) {
                message = "Admin status offline hai; role abhi verify nahi hua."
            } finally {
                connection?.disconnect()
            }
            runOnUiThread { callback(isAdmin, message) }
        }
    }


    private fun loadAdminOverview(callback: (String) -> Unit) {
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            var result = "Admin overview could not be loaded."
            try {
                val token = authRepository.validAccessToken()
                connection = (URL("$API_BASE_URL/v1/admin/overview").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 12000
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Connection", "close")
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                result = if (code in 200..299) {
                    runCatching { JSONObject(body).toString(2) }.getOrDefault(body)
                } else {
                    "Admin overview blocked by server (HTTP $code)."
                }
            } catch (_: Exception) {
                result = "Admin overview unavailable. Connection check karein."
            } finally {
                connection?.disconnect()
            }
            runOnUiThread { callback(result) }
        }
    }

    private fun youtubeDialogDp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun youtubeUrlFromShareIntent(source: Intent?): String? {
        if (source?.action != Intent.ACTION_SEND) return null
        val shared = source.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (shared.isBlank()) return null
        val match = Regex(
            "https?://(?:www\\.)?(?:youtube\\.com/(?:watch\\?[^\\s]+|shorts/[^\\s]+|live/[^\\s]+)|youtu\\.be/[^\\s]+)",
            RegexOption.IGNORE_CASE
        ).find(shared) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '}', '>')
    }

    private fun consumePendingSharedYoutube() {
        val url = pendingSharedYoutubeUrl ?: return
        pendingSharedYoutubeUrl = null
        if (isFinishing || isDestroyed || !dashboardCreated) {
            pendingSharedYoutubeUrl = url
            return
        }
        runOnUiThread { showYouTubeTranscriptDialog(url) }
    }

    private fun showYouTubeTranscriptDialog(videoUrl: String) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 12, 20, 4)
        }
        val guidance = TextView(this).apply {
            text = "YouTube mein video ke description/More area se “Show transcript” kholkar captions copy karein, phir yahan paste karein. BITTU pasted transcript ko summarize, translate, explain ya us par questions solve kar sakta hai. Sirf link se video dekhne ka dawa nahi karega."
            textSize = 13f
            setTextColor(BittuDesignSystem.TextSecondary)
            setPadding(0, 0, 0, 12)
        }
        val transcript = EditText(this).apply {
            hint = "Video transcript / captions yahan paste karein…"
            minLines = 6
            maxLines = 10
            gravity = android.view.Gravity.TOP
            setTextColor(BittuDesignSystem.TextPrimary)
            setHintTextColor(BittuDesignSystem.TextSecondary)
            background = BittuDesignSystem.input(this@MainActivity)
            setPadding(14, 12, 14, 12)
        }
        val transcriptHint = TextView(this).apply {
            text = "Transcript khaali ho to pehle YouTube se captions copy karke yahan paste karein."
            textSize = 11f
            setTextColor(BittuDesignSystem.TextSecondary)
            setPadding(0, 4, 0, 10)
        }
        val question = EditText(this).apply {
            hint = "Summary, Hindi translation, key points ya apna sawaal"
            setText("Is video ka simple Hindi mein detailed summary, important points aur conclusion batao.")
            minLines = 2
            maxLines = 3
            setTextColor(BittuDesignSystem.TextPrimary)
            setHintTextColor(BittuDesignSystem.TextSecondary)
            background = BittuDesignSystem.input(this@MainActivity)
            setPadding(14, 12, 14, 12)
        }
        panel.addView(guidance)
        panel.addView(transcript, LinearLayout.LayoutParams(-1, youtubeDialogDp(170)))
        panel.addView(transcriptHint, LinearLayout.LayoutParams(-1, -2))
        panel.addView(question, LinearLayout.LayoutParams(-1, youtubeDialogDp(88)))
        AlertDialog.Builder(this)
            .setTitle("YouTube · BITTU Video Study")
            .setMessage(videoUrl)
            .setView(panel)
            .setPositiveButton("Analyze transcript") { _, _ ->
                analyzeYouTubeTranscript(videoUrl, transcript.text.toString(), question.text.toString())
            }
            .setNeutralButton("Open YouTube") { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(videoUrl))) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun analyzeYouTubeTranscript(videoUrl: String, transcript: String, question: String) {
        if (transcript.trim().length < 30) {
            Toast.makeText(this, "Pehle YouTube transcript/captions paste karein.", Toast.LENGTH_LONG).show()
            pendingSharedYoutubeUrl = videoUrl
            showYouTubeTranscriptDialog(videoUrl)
            return
        }
        dashboard?.setThinking(true)
        statusOrNull("BITTU video transcript padh raha hai…")
        appendChat("YOU: [YouTube video] $question")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                val token = authRepository.validAccessToken()
                val selectedModel = getSharedPreferences("bittu_ai_hub_v1", MODE_PRIVATE)
                    .getString("selected_model", "auto")
                connection = (URL("$API_BASE_URL/video/youtube/analyze").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 120000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/json")
                }
                val payloadObject = JSONObject()
                    .put("url", videoUrl)
                    .put("transcript", transcript.trim())
                    .put("question", question.trim().ifBlank { "Summarize this video transcript in simple Hindi." })
                if (!selectedModel.isNullOrBlank() &&
                    !selectedModel.equals("auto", ignoreCase = true)
                ) {
                    payloadObject.put("selected_model", selectedModel)
                }
                val payload = payloadObject.toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 401) throw SecurityException("BITTU sign-in expire ho gaya. Dobara sign in karein.")
                val response = runCatching { JSONObject(body) }.getOrNull()
                if (code !in 200..299) {
                    throw java.io.IOException(response?.optString("detail")?.takeIf { it.isNotBlank() }
                        ?: "Video summary service unavailable (HTTP $code).")
                }
                val answer = response?.optString("answer").orEmpty().trim()
                if (answer.isBlank()) throw java.io.IOException("Transcript se jawab nahi mila.")
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        appendChat("BITTU: $answer")
                        statusOrNull("Video transcript summary ready.")
                    }
                }
            } catch (error: SecurityException) {
                authRepository.clearSession()
                bittuCore.setAccountId(null)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) showAuthScreen("Session expire ho gaya. Dobara sign in karein.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        appendChat("BITTU: " + (error.message ?: "Video summary fail hua."))
                        statusOrNull(error.message ?: "Video summary fail hua.")
                    }
                }
            } finally {
                connection?.disconnect()
                runOnUiThread { dashboard?.setThinking(false) }
            }
        }
    }

    private fun askBittuAI(
        message: String,
        shouldSpeak: Boolean = false,
        selectedModelOverride: String? = null
    ) {
        val normalizedMessage = message.trim().lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        if (!pendingAiMessages.add(normalizedMessage)) {
            status.text = "Yeh sawaal pehle se process ho raha hai. BITTU ka jawab aane dein."
            return
        }
        runOnUiThread {
            dashboard?.setThinking(true)
            status.text = "BITTU जवाब तैयार कर रहा है…"
        }
        val requestId = UUID.randomUUID().toString()
        networkExecutor.execute {
            var lastError: Exception? = null
            try {
                val token = authRepository.validAccessToken()
                for (attempt in 0..2) {
                    var connection: HttpURLConnection? = null
                    try {
                        connection = (URL("$API_BASE_URL/chat/stream").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 10000
                            readTimeout = 120000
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
                            val hubPrefs = getSharedPreferences("bittu_ai_hub_v1", MODE_PRIVATE)
                            val selectedModel = selectedModelOverride?.trim()?.takeIf { it.isNotBlank() && !it.equals("auto", true) }
                                ?: hubPrefs.getString("selected_model", "auto")?.trim()
                            if (!selectedModel.isNullOrBlank() &&
                                !selectedModel.equals("auto", ignoreCase = true)
                            ) {
                                put("selected_model", selectedModel)
                            }
                        }.toString()
                        connection.outputStream.use {
                            it.write(payload.toByteArray(Charsets.UTF_8))
                        }

                        val code = connection.responseCode
                        if (code == 401) {
                            throw SecurityException("BITTU sign-in expired. Sign in again.")
                        }
                        if (code == 429) throw java.io.IOException("provider_rate_limited")
                        if (code == 409) throw java.io.IOException("request_already_processing")
                        if (code in 500..599) {
                            lastError = java.io.IOException("HTTP_5XX_$code")
                            if (attempt < 2) {
                                Thread.sleep(500L)
                                continue
                            }
                            throw lastError!!
                        }
                        if (code !in 200..299) {
                            val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                            val detail = runCatching { JSONObject(body).optString("detail") }
                                .getOrNull().orEmpty()
                            throw java.io.IOException(detail.ifBlank { "BITTU server returned HTTP $code" })
                        }

                        val answer = StringBuilder()
                        var eventName = ""
                        var streamEnded = false
                        var streamSuccess = false
                        var provider = "unknown"
                        var streamUiStarted = false
                        connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) {
                                    eventName = ""
                                    continue
                                }
                                if (line.startsWith("event:")) {
                                    eventName = line.substringAfter(':').trim()
                                    continue
                                }
                                if (!line.startsWith("data:")) continue
                                val eventData = runCatching {
                                    JSONObject(line.substringAfter(':').trim())
                                }.getOrNull() ?: continue

                                when (eventName) {
                                    "token" -> {
                                        val chunk = eventData.optString("text")
                                        if (chunk.isNotEmpty()) {
                                            answer.append(chunk)
                                            runOnUiThread {
                                                if (!isFinishing && !isDestroyed) {
                                                    if (!streamUiStarted) {
                                                        appendChat("BITTU: ")
                                                        streamUiStarted = true
                                                    }
                                                    conversation.append(chunk)
                                                }
                                            }
                                        }
                                    }
                                    "done" -> {
                                        streamEnded = true
                                        streamSuccess = eventData.optBoolean("success", false)
                                        provider = eventData.optString("provider", "unknown").ifBlank { "unknown" }
                                    }
                                    "error" -> {
                                        streamEnded = true
                                        streamSuccess = false
                                        val errorCode = eventData.optString("error_code", "")
                                        val rawMessage = eventData.optString(
                                            "message",
                                            "BITTU ka online model abhi jawab nahi de paaya."
                                        )
                                        val displayError = providerFailureMessage(errorCode, rawMessage)
                                        if (answer.isNotEmpty()) answer.append("\n")
                                        answer.append(displayError)
                                        runOnUiThread {
                                            if (!isFinishing && !isDestroyed) {
                                                if (!streamUiStarted) {
                                                    appendChat("BITTU: ")
                                                    streamUiStarted = true
                                                } else {
                                                    conversation.append("\n")
                                                }
                                                conversation.append(displayError)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (!streamEnded) {
                            throw java.io.IOException("BITTU response stream ended before completion.")
                        }
                        val finalAnswer = answer.toString().trim()
                        if (finalAnswer.isBlank()) {
                            throw java.io.IOException("BITTU response stream contained no usable text.")
                        }
                        val withoutLiveSearch = finalAnswer.contains("without live search", ignoreCase = true)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                if (!streamUiStarted) appendChat("BITTU: $finalAnswer")
                                else conversation.append("\n\n")
                                bittuCore.saveChatTranscript(conversation.text.toString())
                                status.text = when {
                                    withoutLiveSearch -> "BITTU answered · without live search."
                                    streamSuccess -> "BITTU online ($provider) ready hai."
                                    else -> "BITTU reply returned ($provider)."
                                }
                                if (shouldSpeak) speak(finalAnswer)
                            }
                        }
                        return@execute
                    } catch (error: java.io.IOException) {
                        lastError = error
                        // Never replay a partially displayed answer after a stream disconnect.
                        throw error
                    } finally {
                        connection?.disconnect()
                    }
                }
                throw lastError ?: java.io.IOException("BITTU AI request failed.")
            } catch (error: SecurityException) {
                authRepository.clearSession()
                bittuCore.setAccountId(null)
                runOnUiThread {
                    appendChat("BITTU: Your sign-in session expired. Please sign in again.")
                    showAuthScreen("Session expired. Sign in again for cloud AI and memory.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    val detail = networkErrorMessage(error)
                    if (!hasInternetNetwork()) {
                        val notice = "Internet connection chala gaya. Wi-Fi ya mobile data dobara ON karein."
                        appendChat("BITTU: $notice")
                        status.text = "Offline — phone commands only."
                        if (shouldSpeak) speak(notice)
                    } else {
                        appendChat("BITTU: AI server se response nahi mila. $detail")
                        status.text = "Internet connected; AI server/API error: $detail"
                    }
                }
            } finally {
                pendingAiMessages.remove(normalizedMessage)
                runOnUiThread {
                    dashboard?.setThinking(pendingAiMessages.isNotEmpty() || voiceRequestThinking)
                }
            }
        }
    }

    private fun providerFailureMessage(code: String, fallback: String): String = when (code) {
        "provider_rate_limited" ->
            "Abhi AI model par bahut requests hain. 15–30 second baad dobara poochhein."
        "provider_quota_exceeded" ->
            "AI provider ka quota ya credit limit poora ho gaya hai. Server configuration check karein."
        "provider_auth_failed" ->
            "BITTU server ki AI provider authentication fail hui hai. Server key configuration check honi chahiye."
        "provider_timeout" ->
            "AI model ne samay par jawab nahi diya. Thodi der baad dobara try karein."
        "provider_not_configured" ->
            "BITTU ka primary model server par configure nahi hai. Filhaal phone ke offline commands use kar sakte hain."
        "model_empty_response" ->
            "AI model ne khaali jawab diya. Alternate configured model bhi available nahi hua. Dobara poochhein ya server model status check karein."
        else ->
            "Abhi jawab nahi mil paaya. AI service mein temporary problem ho sakti hai. Kripya dobara try karein."
    }

    private fun speechErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone/audio capture failed. Check mic access and other apps using the mic."
        SpeechRecognizer.ERROR_CLIENT -> "Speech service client stopped. Tap Listen and try again."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing. Allow it in Android App settings."
        SpeechRecognizer.ERROR_NETWORK -> "Speech service network failure. Check internet or phone speech-service settings."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service timed out. Check internet and retry."
        SpeechRecognizer.ERROR_NO_MATCH -> "No clear words detected. Speak closer to the phone and try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy. Wait a moment and retry."
        SpeechRecognizer.ERROR_SERVER -> "Android speech server failed. Retry or update speech services."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap Listen and speak after the listening message."
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Too many speech requests. Wait briefly before trying again."
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "Speech service disconnected. Retry voice input."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "Hindi recognition is not supported by the selected speech service."
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Hindi speech data is unavailable. Install Hindi language support in speech settings."
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "Could not verify Hindi speech support. Try again."
        else -> "Unknown speech error (code $error). Check Android speech services and microphone permission."
    }

    private fun networkErrorMessage(error: Exception): String {
        val detail = error.message.orEmpty()
        return when {
            detail.startsWith("Server error ") -> detail
            detail == "provider_rate_limited" -> "Abhi model par bahut requests hain. Server ke retry interval ke baad poochhein."
            detail == "request_already_processing" -> "Yeh sawaal pehle se process ho raha hai. BITTU ka jawab aane dein."
            detail.startsWith("HTTP_5XX_") -> "BITTU server par temporary problem hai. Ek baar dobara try karein."
            error is java.net.SocketTimeoutException -> "AI model ne samay par jawab nahi diya. Thodi der baad dobara try karein."
            error is java.net.UnknownHostException -> "Server address could not be found. Check internet or DNS."
            error is javax.net.ssl.SSLException -> "Secure connection failed. Check device date/time and network."
            error is java.io.IOException -> "Network connection failed. Check Wi-Fi/mobile data."
            else -> "Request failed (" + error.javaClass.simpleName + ")."
        }
    }

    private fun speakLastAssistantReply() {
        if (!::conversation.isInitialized) return
        val latest = conversation.text.toString().substringAfterLast("BITTU:", "").trim()
        if (latest.isBlank()) {
            Toast.makeText(this, "Abhi sunane ke liye BITTU ka jawab nahi hai.", Toast.LENGTH_SHORT).show()
            return
        }
        speak(latest)
    }

    private fun speak(message: String) {
        val sourceHeading = Regex("(?im)^Sources\\s*:").find(message)
        val spokenMessage = sourceHeading?.let { message.substring(0, it.range.first).trim() }
            ?: message
        if (!::tts.isInitialized || speechMuted || spokenMessage.isBlank()) return
        BittuSpeechStyle.configure(tts, spokenMessage)
        tts.speak(spokenMessage, TextToSpeech.QUEUE_FLUSH, null, "bittu_reply")
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            BittuSpeechStyle.configure(tts, "नमस्ते")
            android.util.Log.i(
                "BITTU_VOICE",
                "activity_tts_ready voice=" + (tts.voice?.name ?: "system_default")
            )
        } else if (::status.isInitialized) {
            status.text = "Text-to-Speech engine failed to initialize. Check Android TTS settings."
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ASSISTANT_ROLE_REQUEST) {
            if (resultCode == RESULT_OK) showSideButtonSetupInstructions()
            else Toast.makeText(this, "BITTU ko default assistant nahi banaya gaya.", Toast.LENGTH_LONG).show()
            return
        }
        if (requestCode == CAMERA_CAPTURE_REQUEST) {
            val savedUri = pendingCameraUri
            pendingCameraUri = null
            if (resultCode == RESULT_OK) {
                val selected = savedUri ?: (data?.extras?.get("data") as? Bitmap)?.let {
                    runCatching { saveCameraThumbnail(it) }.getOrNull()
                }
                if (selected != null) showImageAttachmentActions(selected)
                else statusOrNull("Photo capture nahi hui. Dobara try karein.")
            } else {
                savedUri?.let { runCatching { contentResolver.delete(it, null, null) } }
                statusOrNull("Camera band kar diya gaya.")
            }
            return
        }
        if (requestCode == GALLERY_ATTACHMENT_REQUEST) {
            val selected = if (resultCode == RESULT_OK) data?.data else null
            if (selected != null) {
                keepPickedUriPermission(selected, data)
                showImageAttachmentActions(selected)
            } else {
                statusOrNull("Photo selection cancel kar di gayi.")
            }
            return
        }
        if (requestCode == PDF_ANALYZE_REQUEST) {
            val selected = if (resultCode == RESULT_OK) data?.data else null
            if (selected != null) {
                keepPickedUriPermission(selected, data)
                showPdfAttachmentActions(selected)
            } else {
                statusOrNull("PDF selection cancel kar di gayi.")
            }
            return
        }
        if (requestCode == KNOWLEDGE_UPLOAD_REQUEST) {
            val selected = if (resultCode == RESULT_OK) data?.data else null
            if (selected != null) {
                keepPickedUriPermission(selected, data)
                uploadKnowledgeDocument(selected)
            } else {
                statusOrNull("Knowledge file selection cancel kar di gayi.")
            }
            return
        }
        if (requestCode == IMAGE_PICK_REQUEST) {
            if (resultCode == RESULT_OK && data?.data != null) {
                keepPickedUriPermission(data.data!!, data)
                analyzeSelectedImage(data.data!!, pendingVisionQuestion)
            } else {
                statusOrNull("Photo selection cancel kar di gayi.")
            }
            return
        }
        if (requestCode == BHASHAX_PDF_PICK_REQUEST) {
            val callback = pendingBhashaXFileCallback
            pendingBhashaXFileCallback = null
            val selectedUri = if (resultCode == RESULT_OK) data?.data else null
            if (selectedUri != null) {
                val grantedFlags = data?.flags?.and(Intent.FLAG_GRANT_READ_URI_PERMISSION) ?: 0
                if (grantedFlags != 0) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(selectedUri, grantedFlags)
                    }
                }
                callback?.onReceiveValue(arrayOf(selectedUri))
            } else {
                callback?.onReceiveValue(null)
            }
            return
        }
        if (requestCode != CONTACT_PICK_REQUEST) return
        if (resultCode != RESULT_OK) {
            speak("Contact selection cancel kar di gayi.")
            return
        }
        handlePickedPhoneContact(data)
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
                if (pendingLiveTalkStart) {
                    if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                        startLiveTalkSession()
                    } else {
                        pendingLiveTalkStart = false
                        speak("Live Talk ke liye visible notification permission zaroori hai.")
                    }
                } else if (pendingWakeWordStart) {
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
                        pendingAssistantListen -> {
                            pendingAssistantListen = false
                            statusOrNull("BITTU sun raha hai...")
                            startListening()
                        }
                        pendingLiveTalkStart -> startLiveTalkService()
                        pendingWakeWordStart -> startWakeWordService()
                        else -> startListening()
                    }
                } else {
                    pendingAssistantListen = false
                    pendingLiveTalkStart = false
                    pendingWakeWordStart = false
                    statusOrNull("Microphone permission denied. Assistant voice is paused.")
                    Toast.makeText(this, "BITTU ko sunne ke liye microphone permission allow karein.",
                        Toast.LENGTH_LONG).show()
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

    override fun onResume() {
        super.onResume()
        drainPendingVoiceTranscript()
    }

    private fun drainPendingVoiceTranscript() {
        if (!dashboardCreated || !::conversation.isInitialized) return
        val prefs = getSharedPreferences("bittu_voice_chat", MODE_PRIVATE)
        val raw = prefs.getString("pending_events", "[]") ?: "[]"
        val events = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        if (events.length() == 0) return

        // Clear only after the Activity is ready to append the queued voice turns.
        prefs.edit().remove("pending_events").apply()
        for (index in 0 until events.length()) {
            val event = events.optJSONObject(index) ?: continue
            val speaker = event.optString("speaker")
                .takeIf { it == "YOU" || it == "BITTU" } ?: continue
            val text = event.optString("text").trim()
            if (text.isNotBlank()) appendChat("$speaker: $text")
        }
    }

    override fun onDestroy() {
        try {
            networkCallback?.let {
                val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
                manager.unregisterNetworkCallback(it)
            }
        } catch (_: Exception) {
            // Android may already have unregistered the callback.
        }
        networkCallback = null
        speechGeneration++
        pendingBhashaXFileCallback?.onReceiveValue(null)
        pendingBhashaXFileCallback = null
        if (voiceChatReceiverRegistered) {
            try { unregisterReceiver(voiceChatReceiver) } catch (_: Exception) {}
            voiceChatReceiverRegistered = false
        }
        dashboard?.destroy()
        speechRecognizer?.destroy()
        networkExecutor.shutdownNow()
        healthExecutor.shutdownNow()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
