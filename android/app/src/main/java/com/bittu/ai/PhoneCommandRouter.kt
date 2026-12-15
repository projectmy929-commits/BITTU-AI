package com.bittu.ai

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import java.util.Locale

class PhoneCommandRouter(
    private val context: Context,
    private val speak: (String) -> Unit,
    private val requestContactPicker: ((ContactAction) -> Unit)? = null
) {

    enum class ContactAction { CALL, SMS }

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
            isCallHistoryRequest(command) -> openCallHistory()
            isCallRequest(command) -> startContactAction(ContactAction.CALL)
            isSmsToContactRequest(command) -> startContactAction(ContactAction.SMS)
            isNewSmsRequest(command) -> openSmsComposer()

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
            containsAny(command, "youtube", "you tube", "यूट्यूब") ->
                openApp("com.google.android.youtube", "YouTube")

            // OPEN WHATSAPP
            containsAny(command, "whatsapp", "व्हाट्सएप", "व्हाट्स ऐप") ->
                openApp("com.whatsapp", "WhatsApp")

            // OPEN CHROME
            containsAny(command, "chrome", "क्रोम") ->
                openApp("com.android.chrome", "Chrome")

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
            containsAny(command, "wifi settings", "वाईफाई सेटिंग", "वाई फाई सेटिंग") ->
                openSettings(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi")

            // BLUETOOTH SETTINGS
            containsAny(command, "bluetooth settings", "ब्लूटूथ सेटिंग") ->
                openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")

            // MOBILE NETWORK SETTINGS
            containsAny(command, "mobile network", "मोबाइल नेटवर्क") ->
                openSettings(Settings.ACTION_WIRELESS_SETTINGS, "Mobile network")

            // DISPLAY SETTINGS
            containsAny(command, "display settings", "डिस्प्ले सेटिंग") ->
                openSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display")

            // PHONE SETTINGS
            containsAny(command, "phone settings", "सेटिंग खोलो", "फोन सेटिंग") ->
                openSettings(Settings.ACTION_SETTINGS, "Phone settings")

            else -> handleGeneralAppCommand(command)
        }
    }

    private fun isCallHistoryRequest(command: String): Boolean = containsAny(
        command,
        "call history", "call log", "recent calls", "missed calls",
        "call हिस्ट्री", "कॉल हिस्ट्री", "कॉल लॉग", "मिस्ड कॉल",
        "हाल की कॉल", "कॉल इतिहास"
    )

    private fun isCallRequest(command: String): Boolean = containsAny(
        command,
        "ko call karo", "ko call kar do", "ko phone lagao", "ko phone kar do",
        "ko call lagao", "call karo", "call kar do", "phone lagao",
        "phone kar do", "call lagao", "dial karo", "कॉल करो", "कॉल कर दो",
        "फोन लगाओ", "फोन कर दो", "कॉल लगा दो", "कॉल लगाओ", "फोन मिलाओ",
        "कॉल कर लेना"
    )

    private fun isSmsToContactRequest(command: String): Boolean = containsAny(
        command,
        "ko sms bhejo", "ko message bhejo", "ko text bhejo",
        "ko sms karo", "ko message kar do", "sms bhejo",
        "message bhejo", "text bhejo", "एसएमएस भेजो", "मैसेज भेजो",
        "मैसेज कर दो", "संदेश भेजो"
    )

    private fun isNewSmsRequest(command: String): Boolean = containsAny(
        command,
        "new sms", "new message", "compose sms", "compose message",
        "sms kholo", "message kholo", "naya message", "naya sms",
        "मैसेज लिखो", "नया मैसेज", "नया संदेश", "एसएमएस खोलो"
    )

    private fun startContactAction(action: ContactAction): Boolean {
        val prompt = if (action == ContactAction.CALL) {
            "Contacts picker mein jis vyakti ko call karna hai, uska number select karein."
        } else {
            "Contacts picker mein jis vyakti ko message bhejna hai, uska number select karein."
        }
        speak(prompt)

        return try {
            if (requestContactPicker != null) {
                requestContactPicker.invoke(action)
            } else {
                val picker = Intent(
                    Intent.ACTION_PICK,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(picker)
            }
            true
        } catch (_: Exception) {
            speak("Contact picker nahi khul paya. BITTU app kholkar dobara try karein.")
            true
        }
    }

    private fun openCallHistory(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, CallLog.Calls.CONTENT_URI).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) {
                val phone = installedApps.find("Phone")
                if (phone != null && installedApps.open(phone)) {
                    speak("Phone app khol raha hoon. Wahan Recents ya Call history dekhein.")
                } else {
                    speak("Is phone par Call History screen available nahi mili.")
                }
            } else {
                context.startActivity(intent)
                speak("Call history khol raha hoon.")
            }
            true
        } catch (_: Exception) {
            speak("Call history nahi khul payi. Phone app mein Recents dekhein.")
            true
        }
    }

    private fun openSmsComposer(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            speak("Naya message khol diya. Message review karke khud Send dabayein.")
            true
        } catch (_: Exception) {
            speak("SMS app nahi khul payi.")
            true
        }
    }

    private val installedApps = InstalledAppManager(context)

    private fun handleGeneralAppCommand(command: String): Boolean {
        val listRequest = containsAny(
            command,
            "installed apps", "show apps", "list apps", "apps dikhao",
            "mere apps", "kaun kaun se apps", "application dikhao",
            "ऐप दिखाओ", "मेरे ऐप", "कौन कौन से ऐप"
        )
        if (listRequest) {
            val names = installedApps.list().take(18).map { it.label }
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

        val selected = installedApps.find(target)
        if (selected == null) {
            speak("$target naam ka launchable app nahi mila. 'Apps dikhao' bolkar list dekh sakte hain.")
            return true
        }
        if (installedApps.open(selected)) speak("${selected.label} khol raha hoon.")
        else speak("${selected.label} nahi khul paya.")
        return true
    }

    private fun containsAny(command: String, vararg phrases: String): Boolean =
        phrases.any { command.contains(it) }

    private fun setTorch(enabled: Boolean): Boolean {
        return try {
            val cameraIds = cameraManager.cameraIdList
            val cameraId = cameraIds.firstOrNull { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    characteristics.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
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
            speak(if (enabled) "Torch chalu kar diya." else "Torch band kar diya.")
            true
        } catch (e: SecurityException) {
            speak("Torch ke liye camera permission chahiye.")
            true
        } catch (_: Exception) {
            speak("Torch control nahi ho paya. Dobara try karo.")
            true
        }
    }

    private fun openApp(packageName: String, appName: String): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent == null) {
                speak("$appName installed nahi hai.")
                return true
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            speak("$appName khol raha hoon.")
            true
        } catch (_: Exception) {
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
        } catch (_: Exception) {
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
        } catch (_: Exception) {
            speak("$name settings nahi khul payi.")
            true
        }
    }
}
