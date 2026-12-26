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
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Explicitly enabled, visible, on-device wake-word listener.
 * Audio is processed locally by sherpa-onnx; no audio is uploaded by this service.
 */
class WakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.bittu.ai.WAKE_WORD_START"
        const val ACTION_STOP = "com.bittu.ai.WAKE_WORD_STOP"
        private const val CHANNEL_ID = "bittu_wake_word"
        private const val NOTIFICATION_ID = 4103
        private const val TAG = "BITTU_WAKE"
        private const val SAMPLE_RATE = 16000
        private const val STATUS_PREFS = "bittu_wake_word_status"
        private const val STATUS_MESSAGE = "message"
        private const val STATUS_ACTIVE = "active"
        private const val STATUS_ENABLED = "enabled"
    }

    private val running = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
    private var worker: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startVisibleForeground("Offline wake-word ready")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            saveStatus("Hey Bittu listening band kar diya gaya.", false)
            stopWakeWord()
            return START_NOT_STICKY
        }
        val optedIn = getSharedPreferences(STATUS_PREFS, MODE_PRIVATE)
            .getBoolean(STATUS_ENABLED, false)
        if (!optedIn) {
            stopWakeWord()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            saveStatus("Microphone permission missing. Hey Bittu is not listening.", false)
            updateNotification("Microphone permission required. Open BITTU to enable.")
            stopWakeWord()
            return START_NOT_STICKY
        }
        if (running.get()) {
            saveStatus("Hey Bittu is listening offline.", true)
        } else {
            try {
                startWakeWord()
            } catch (error: Exception) {
                Log.e(TAG, "Wake-word initialization failed", error)
                val missingModel = error is java.io.FileNotFoundException ||
                    error.message?.contains("bittu_kws", ignoreCase = true) == true
                val message = if (missingModel) {
                    "Wake-word model pack missing. Hey Bittu is NOT listening."
                } else {
                    "Wake-word failed to start. Check microphone permission and retry."
                }
                saveStatus(message, false)
                updateNotification(message)
                stopWakeWord()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startWakeWord() {
        val modelDir = File(filesDir, "bittu_kws").apply { mkdirs() }
        val names = listOf(
            "encoder-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
            "decoder-epoch-13-avg-2-chunk-16-left-64.onnx",
            "joiner-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
            "tokens.txt",
            "keywords.txt"
        )
        names.forEach { copyAssetIfNeeded("bittu_kws/$it", File(modelDir, it)) }

        val modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(
                encoder = File(modelDir, names[0]).absolutePath,
                decoder = File(modelDir, names[1]).absolutePath,
                joiner = File(modelDir, names[2]).absolutePath
            ),
            tokens = File(modelDir, "tokens.txt").absolutePath,
            numThreads = 1,
            debug = false,
            modelType = "zipformer2",
            modelingUnit = "phone+ppinyin"
        )

        val config = KeywordSpotterConfig(
            modelConfig = modelConfig,
            keywordsFile = File(modelDir, "keywords.txt").absolutePath
        )

        spotter = KeywordSpotter(config = config)
        stream = spotter!!.createStream()

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        require(minBuffer > 0) { "AudioRecord buffer configuration unsupported" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer * 2, SAMPLE_RATE)
        )
        require(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
        audioRecord = recorder
        recorder.startRecording()
        require(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            "Microphone did not enter recording state"
        }
        Log.i(TAG, "wake_audio_ready source=voice_recognition sample_rate=$SAMPLE_RATE")
        running.set(true)
        saveStatus("Hey Bittu is listening offline.", true)
        updateNotification("Listening offline for: Hey Bittu")

        worker = Thread({ readAudioLoop() }, "BittuWakeWord").apply {
            isDaemon = true
            start()
        }
    }

    private fun readAudioLoop() {
        val buffer = ShortArray(1600)
        try {
            while (running.get()) {
                val count = audioRecord?.read(buffer, 0, buffer.size) ?: break
                if (count < 0) {
                    throw IllegalStateException("AudioRecord.read failed with code $count")
                }
                if (count == 0) continue
                val samples = FloatArray(count) { buffer[it] / 32768.0f }
                val activeStream = stream ?: break
                val activeSpotter = spotter ?: break
                activeStream.acceptWaveform(samples, SAMPLE_RATE)
                while (activeSpotter.isReady(activeStream)) {
                    activeSpotter.decode(activeStream)
                    val detected = activeSpotter.getResult(activeStream).keyword
                    if (detected.isNotBlank()) {
                        Log.i(TAG, "Wake phrase detected: $detected")
                        onWakePhraseDetected()
                        return
                    }
                }
            }
        } catch (error: Exception) {
            if (running.get()) {
                Log.e(TAG, "Wake-word audio loop failed", error)
                saveStatus("Wake-word audio failed. Open BITTU and enable it again.", false)
            }
            stopWakeWord()
        }
    }

    private fun onWakePhraseDetected() {
        if (!running.compareAndSet(true, false)) return
        saveStatus("Wake phrase detected. BITTU is opening the voice session.", false)
        releaseAudioEngine()

        val voiceIntent = Intent(this, VoiceAssistantService::class.java).apply {
            action = VoiceAssistantService.ACTION_START
            putExtra(VoiceAssistantService.EXTRA_RETURN_TO_WAKE_WORD, true)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(voiceIntent)
            else startService(voiceIntent)
            stopForegroundCompat()
            stopSelf()
        } catch (error: Exception) {
            Log.e(TAG, "Could not start command session", error)
            updateNotification("Wake detected, but command session could not start.")
            stopWakeWord()
        }
    }

    private fun copyAssetIfNeeded(assetName: String, destination: File) {
        if (destination.exists() && destination.length() > 0) return
        destination.parentFile?.mkdirs()
        assets.open(assetName).use { input ->
            FileOutputStream(destination).use { output -> input.copyTo(output) }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BITTU offline wake word",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible notification while offline wake-word detection is enabled"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val stopIntent = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 4104, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_bittu_logo)
            .setContentTitle("BITTU wake-word active")
            .setContentText(message)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this, android.R.drawable.ic_media_pause
                    ),
                    "Stop listening",
                    stopPending
                ).build()
            )
            .build()
    }

    private fun startVisibleForeground(message: String) {
        val notification = buildNotification(message)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun releaseAudioEngine() {
        try { audioRecord?.stop() } catch (_: Exception) {}
        audioRecord?.release()
        audioRecord = null
        stream?.release()
        stream = null
        spotter?.release()
        spotter = null
    }

    private fun stopForegroundCompat() {
        @Suppress("DEPRECATION")
        stopForeground(true)
    }

    private fun saveStatus(message: String, active: Boolean) {
        getSharedPreferences(STATUS_PREFS, MODE_PRIVATE).edit()
            .putString(STATUS_MESSAGE, message)
            .putBoolean(STATUS_ACTIVE, active)
            .apply()
    }

    private fun setWakeWordEnabled(enabled: Boolean) {
        getSharedPreferences(STATUS_PREFS, MODE_PRIVATE).edit()
            .putBoolean(STATUS_ENABLED, enabled)
            .apply()
    }

    private fun stopWakeWord() {
        running.set(false)
        setWakeWordEnabled(false)
        releaseAudioEngine()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        running.set(false)
        releaseAudioEngine()
        worker?.interrupt()
        worker = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
