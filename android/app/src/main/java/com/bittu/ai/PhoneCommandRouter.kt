
package com.bittu.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import java.util.Locale

class PhoneCommandRouter(
    private val context: Context,
    private val speak: (String) -> Unit
) {

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    fun handleCommand(rawCommand: String): Boolean {
        val command = rawCommand
            .lowercase(Locale.ROOT)
            .replace(Regex("[,.!?।]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        return when {

            // TORCH ON
            containsAny(
                command,
                "torch on",
                "torch chalu",
                "torch चालू",
                "टॉर्च चालू",
                "टॉर्च ऑन",
                "टॉर्च जला",
                "टॉर्च जला दो",
                "टॉर्च ऑन कर दो",
                "लाइट जला",
                "लाइट जला दो",
                "पूरी लाइट जला दो",
                "सारी लाइट जला दो",
                "बत्ती जला",
                "बत्ती जला दो",
                "flashlight on",
                "flashlight chalu",
                "flash on"
            ) -> setTorch(true)

            // TORCH OFF
            containsAny(
                command,
                "torch off",
                "torch band",
                "टॉर्च बंद",
                "टॉर्च ऑफ",
                "लाइट बंद",
                "बत्ती बंद",
                "flashlight off",
                "flash off"
            ) -> setTorch(false)

            // OPEN YOUTUBE
            containsAny(
                command,
                "youtube",
                "you tube",
                "यूट्यूब"
            ) -> openApp(
                "com.google.android.youtube",
                "YouTube"
            )

            // OPEN WHATSAPP
            containsAny(
                command,
                "whatsapp",
                "व्हाट्सएप",
                "व्हाट्स ऐप"
            ) -> openApp(
                "com.whatsapp",
                "WhatsApp"
            )

            // OPEN CHROME
            containsAny(
                command,
                "chrome",
                "क्रोम"
            ) -> openApp(
                "com.android.chrome",
                "Chrome"
            )

            // VOLUME UP
            containsAny(
                command,
                "volume up",
                "आवाज बढ़ाओ",
                "आवाज़ बढ़ाओ",
                "वॉल्यूम बढ़ाओ"
            ) -> changeVolume(AudioManager.ADJUST_RAISE)

            // VOLUME DOWN
            containsAny(
                command,
                "volume down",
                "आवाज कम",
                "आवाज़ कम",
                "वॉल्यूम कम"
            ) -> changeVolume(AudioManager.ADJUST_LOWER)

            // WIFI SETTINGS
            containsAny(
                command,
                "wifi settings",
                "वाईफाई सेटिंग",
                "वाई फाई सेटिंग"
            ) -> openSettings(
                Settings.ACTION_WIFI_SETTINGS,
                "Wi-Fi"
            )

            // BLUETOOTH SETTINGS
            containsAny(
                command,
                "bluetooth settings",
                "ब्लूटूथ सेटिंग"
            ) -> openSettings(
                Settings.ACTION_BLUETOOTH_SETTINGS,
                "Bluetooth"
            )

            // MOBILE NETWORK SETTINGS
            containsAny(
                command,
                "mobile network",
                "मोबाइल नेटवर्क"
            ) -> openSettings(
                Settings.ACTION_WIRELESS_SETTINGS,
                "Mobile network"
            )

            // DISPLAY SETTINGS
            containsAny(
                command,
                "display settings",
                "डिस्प्ले सेटिंग"
            ) -> openSettings(
                Settings.ACTION_DISPLAY_SETTINGS,
                "Display"
            )

            // PHONE SETTINGS
            containsAny(
                command,
                "phone settings",
                "सेटिंग खोलो",
                "फोन सेटिंग"
            ) -> openSettings(
                Settings.ACTION_SETTINGS,
                "Phone settings"
            )

            else -> handleGeneralAppCommand(command)
        }
    }

    private fun handleGeneralAppCommand(command: String): Boolean {
        val listRequest = containsAny(
            command,
            "installed apps", "show apps", "list apps", "apps dikhao",
            "mere apps", "kaun kaun se apps", "application dikhao",
            "ऐप दिखाओ", "मेरे ऐप", "कौन कौन से ऐप"
        )
        if (listRequest) {
            val names = listLaunchableApps().take(18).map { it.first }
            if (names.isEmpty()) speak("Koi launchable app list nahi mili.")
            else speak("Aapke apps: " + names.joinToString(", "))
            return true
        }

        val startsWithOpen = listOf(
            "open ", "launch ", "start ", "open app ", "open the app ",
            "app kholo ", "application kholo ", "apps kholo ",
            "kholo ", "khol do ", "खोलो ", "खोल दो "
        ).any { command.startsWith(it) }
        val endsWithOpen = listOf(
            " kholo", " khol do", " kholna", " open karo",
            " app kholo", " खोलो", " खोल दो", " ओपन करो", " चालू करो"
        ).any { command.endsWith(it) }
        if (!startsWithOpen && !endsWithOpen) return false

        var target = command
        listOf(
            "please open ", "open the app ", "open app ", "open ",
            "launch ", "start ", "bittu ", "app kholo ",
            "application kholo ", "apps kholo ", "kholo ", "khol do ",
            "खोलो ", "खोल दो "
        ).forEach { prefix -> if (target.startsWith(prefix)) target = target.removePrefix(prefix) }
        listOf(
            " app kholo", " application kholo", " kholo", " khol do",
            " kholna", " open karo", " खोलो", " खोल दो", " ओपन करो", " चालू करो"
        ).forEach { suffix -> if (target.endsWith(suffix)) target = target.removeSuffix(suffix) }
        target = target.trim()
        if (target.isBlank()) {
            speak("Kaunsa app kholna hai, uska naam bataiye.")
            return true
        }

        val apps = listLaunchableApps()
        val normalizedTarget = normalizeAppName(target)
        val selected = apps.firstOrNull { normalizeAppName(it.first) == normalizedTarget }
            ?: apps.firstOrNull {
                val label = normalizeAppName(it.first)
                label.isNotBlank() && (label.contains(normalizedTarget) || normalizedTarget.contains(label))
            }
        if (selected == null) {
            speak("$target naam ka launchable app nahi mila. 'Apps dikhao' bolkar list dekh sakte hain.")
            return true
        }
        return openApp(selected.second, selected.first)
    }

    private fun listLaunchableApps(): List<Pair<String, String>> {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val label = info.loadLabel(context.packageManager)?.toString()?.trim().orEmpty()
                    val packageName = info.activityInfo?.packageName.orEmpty()
                    if (label.isBlank() || packageName.isBlank() || packageName == context.packageName) null
                    else label to packageName
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase(Locale.ROOT) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeAppName(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun containsAny(
        command: String,
        vararg phrases: String
    ): Boolean {
        return phrases.any { command.contains(it) }
    }

    private fun setTorch(enabled: Boolean): Boolean {
        return try {
            val cameraIds = cameraManager.cameraIdList

            val cameraId = cameraIds.firstOrNull { id ->
                val characteristics =
                    cameraManager.getCameraCharacteristics(id)

                characteristics.get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true &&
                characteristics.get(
                    CameraCharacteristics.LENS_FACING
                ) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraIds.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE
                ) == true
            }

            if (cameraId == null) {
                speak("Is phone mein flash available nahi hai.")
                return true
            }

            cameraManager.setTorchMode(cameraId, enabled)

            speak(
                if (enabled) {
                    "Torch chalu kar diya."
                } else {
                    "Torch band kar diya."
                }
            )

            true

        } catch (e: SecurityException) {
            speak("Torch ke liye camera permission chahiye.")
            true

        } catch (e: Exception) {
            speak("Torch control nahi ho paya. Dobara try karo.")
            true
        }
    }

    private fun openApp(
        packageName: String,
        appName: String
    ): Boolean {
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

    private fun openSettings(
        action: String,
        name: String
    ): Boolean {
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
