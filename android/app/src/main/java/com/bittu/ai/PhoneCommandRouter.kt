
package com.bittu.ai

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import java.util.Locale

class PhoneCommandRouter(
    private val context: Context,
    private val speak: (String) -> Unit
) {

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private var torchOn = false

    fun handleCommand(rawCommand: String): Boolean {
        val command = rawCommand.lowercase(Locale.ROOT).trim()

        return when {
            command.contains("torch on") ||
            command.contains("torch chalu") ||
            command.contains("टॉर्च चालू") ||
            command.contains("flashlight on") -> {
                setTorch(true)
            }

            command.contains("torch off") ||
            command.contains("torch band") ||
            command.contains("टॉर्च बंद") ||
            command.contains("flashlight off") -> {
                setTorch(false)
            }

            command.contains("youtube") ||
            command.contains("यूट्यूब") -> {
                openApp("com.google.android.youtube", "YouTube")
            }

            command.contains("whatsapp") ||
            command.contains("व्हाट्सएप") -> {
                openApp("com.whatsapp", "WhatsApp")
            }

            command.contains("chrome") -> {
                openApp("com.android.chrome", "Chrome")
            }

            command.contains("volume up") ||
            command.contains("आवाज बढ़ाओ") -> {
                changeVolume(AudioManager.ADJUST_RAISE)
            }

            command.contains("volume down") ||
            command.contains("आवाज कम") -> {
                changeVolume(AudioManager.ADJUST_LOWER)
            }

            command.contains("wifi settings") ||
            command.contains("वाईफाई सेटिंग") -> {
                openSettings(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi")
            }

            command.contains("bluetooth settings") ||
            command.contains("ब्लूटूथ सेटिंग") -> {
                openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")
            }

            command.contains("mobile network") ||
            command.contains("मोबाइल नेटवर्क") -> {
                openSettings(
                    Settings.ACTION_WIRELESS_SETTINGS,
                    "Mobile network"
                )
            }

            command.contains("display settings") ||
            command.contains("डिस्प्ले सेटिंग") -> {
                openSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display")
            }

            command.contains("phone settings") ||
            command.contains("सेटिंग खोलो") -> {
                openSettings(Settings.ACTION_SETTINGS, "Phone settings")
            }

            else -> false
        }
    }

    private fun setTorch(enabled: Boolean): Boolean {
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull {
                cameraManager.getCameraCharacteristics(it)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId == null) {
                speak("Torch available nahi hai.")
                return true
            }

            cameraManager.setTorchMode(cameraId, enabled)
            torchOn = enabled
            speak(if (enabled) "Torch on kar diya." else "Torch off kar diya.")
            true
        } catch (e: Exception) {
            speak("Torch control nahi ho paya.")
            true
        }
    }

    private fun openApp(packageName: String, appName: String): Boolean {
        return try {
            val launchIntent =
                context.packageManager.getLaunchIntentForPackage(packageName)

            if (launchIntent == null) {
                speak("$appName installed nahi hai.")
                return true
            }

            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            speak("$appName khol raha hoon.")
            true
        } catch (e: Exception) {
            speak("$appName nahi khul paya.")
            true
        }
    }

    private fun changeVolume(direction: Int): Boolean {
        return try {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI
            )
            speak("Volume change kar diya.")
            true
        } catch (e: Exception) {
            speak("Volume change nahi hua.")
            true
        }
    }

    private fun openSettings(action: String, name: String): Boolean {
        return try {
            val intent = Intent(action).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            speak("$name settings khol raha hoon.")
            true
        } catch (e: Exception) {
            speak("$name settings nahi khul payi.")
            true
        }
    }
}
