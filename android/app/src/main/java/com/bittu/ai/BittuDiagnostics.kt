package com.bittu.ai

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer

/**
 * Read-only on-device readiness checks. This does not change settings,
 * grant permissions, or send private data anywhere.
 */
object BittuDiagnostics {
    fun buildReport(activity: Activity): String {
        val rows = mutableListOf<Pair<String, String>>()

        fun add(label: String, passed: Boolean, detail: String) {
            val state = if (passed) "PASS" else "WARN"
            rows.add(state to (state + "  " + label + " — " + detail))
        }

        val micGranted = activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        add("Microphone permission", micGranted,
            if (micGranted) "granted" else "not granted; voice input will request it")

        val cameraGranted = activity.checkSelfPermission(Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        add("Camera / torch permission", cameraGranted,
            if (cameraGranted) "granted" else "not granted; torch may request it when used")

        val speechReady = SpeechRecognizer.isRecognitionAvailable(activity)
        add("Speech recognition", speechReady,
            if (speechReady) "recognizer is available" else "no speech recognizer found")

        val overlayReady = Settings.canDrawOverlays(activity)
        add("Floating Ghost overlay", overlayReady,
            if (overlayReady) "allowed" else "not allowed; floating Ghost needs overlay access")

        val notificationsReady = Build.VERSION.SDK_INT < 33 ||
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        add("Notifications", notificationsReady,
            if (notificationsReady) "available or not required" else "permission not granted; wake-word service may need it")

        val connectivity = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.activeNetwork
        val capabilities = network?.let { connectivity.getNetworkCapabilities(it) }
        val online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        add("Internet connection", online,
            if (online) "validated internet is available" else "offline or internet is not validated; online AI may not respond")

        val memory = ActivityManager.MemoryInfo()
        (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        val enoughMemory = memory.availMem >= 128L * 1024L * 1024L
        add("Available RAM", enoughMemory,
            (memory.availMem / (1024L * 1024L)).toString() + " MB available")

        val requiredModels = setOf(
            "encoder-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
            "decoder-epoch-13-avg-2-chunk-16-left-64.onnx",
            "joiner-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
            "tokens.txt"
        )
        val modelFiles = activity.assets.list("bittu_kws")?.toSet().orEmpty()
        val modelsReady = modelFiles.containsAll(requiredModels)
        add("Offline wake-word model", modelsReady,
            if (modelsReady) "model assets found" else "some model assets are missing from this APK")

        val passCount = rows.count { it.first == "PASS" }
        val warningCount = rows.count { it.first == "WARN" }
        val device = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
        return "Device: " + device + "\n" +
            "Checks: " + rows.size + "  ·  PASS: " + passCount + "  ·  WARN: " + warningCount +
            "\n\n" + rows.joinToString("\n") { it.second } +
            "\n\nNote: Local readiness check only. It is not a full security audit or a substitute for testing on a real device."
    }
}
