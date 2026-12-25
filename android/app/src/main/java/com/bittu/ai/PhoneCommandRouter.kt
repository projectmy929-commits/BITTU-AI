package com.bittu.ai

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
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
        val command = normalizeDigits(rawCommand)
            .lowercase(Locale.ROOT)
            .replace(Regex("[,.!?।]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        return when {
            handleQuickStatusCommand(command) -> true
            handleBrightnessCommand(command) -> true
            handleTimerCommand(command) -> true
            handleReminderCommand(command) -> true
            handleAlarmCommand(command) -> true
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

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { char ->
            append(if (char in '०'..'९') ('0'.code + (char - '०')).toChar() else char)
        }
    }

    /** Fast, offline status answers; they do not consume a model API request. */
    private fun handleQuickStatusCommand(command: String): Boolean {
        val asksTime = containsAny(
            command, "time kya hai", "abhi time", "abhi kitne baje",
            "samay kya hai", "kitne baje hain", "what time is it",
            "current time", "tell me the time", "समय क्या है",
            "अभी कितने बजे", "कितने बजे हैं"
        )
        if (asksTime) {
            val value = SimpleDateFormat("h:mm a", Locale("hi", "IN")).format(Date())
            speak("Abhi samay $value hai.")
            return true
        }

        val asksDate = containsAny(
            command, "date kya hai", "aaj kya date", "aaj ki date",
            "aaj ki tareekh", "what is the date", "today's date",
            "todays date", "आज की तारीख", "आज की डेट", "तारीख क्या है"
        )
        if (asksDate) {
            val value = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("hi", "IN")).format(Date())
            speak("Aaj $value hai.")
            return true
        }

        val asksBattery = containsAny(
            command, "battery kitni", "battery percentage", "battery percent",
            "battery level", "battery status", "how much battery",
            "charge kitna", "बैटरी कितनी", "बैटरी प्रतिशत", "कितना चार्ज"
        )
        if (asksBattery) {
            val battery = context.registerReceiver(
                null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            if (battery == null) {
                speak("Battery status abhi read nahi ho pa raha.")
                return true
            }
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) {
                speak("Battery percentage available nahi hai.")
                return true
            }
            val percent = (level * 100f / scale).toInt().coerceIn(0, 100)
            val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            speak("Battery $percent percent hai. " + if (charging) "Phone charging par hai." else "Phone abhi charging par nahi hai.")
            return true
        }
        return false
    }

    /** Requires the user to grant Android's special Modify system settings permission. */
    private fun handleBrightnessCommand(command: String): Boolean {
        if (!containsAny(
                command, "brightness", "ब्राइटनेस", "screen light",
                "रोशनी बढ़ाओ", "रोशनी कम", "स्क्रीन की रोशनी"
            )
        ) return false

        val requestedPercent = Regex(
            """(?:screen\s+)?(?:brightness|ब्राइटनेस)\s*(?:to|at|set|=)?\s*(\d{1,3})\s*(?:%|percent|प्रतिशत)?"""
        ).find(command)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val wantsUp = containsAny(command, "brightness up", "increase brightness", "bright badhao", "रोशनी बढ़ाओ", "ब्राइटनेस बढ़ाओ")
        val wantsDown = containsAny(command, "brightness down", "decrease brightness", "bright kam", "रोशनी कम", "ब्राइटनेस कम")

        if (requestedPercent == null && !wantsUp && !wantsDown) {
            speak("Brightness kitni karni hai? 50 percent, badhao, ya kam karo boliye.")
            return true
        }
        if (!Settings.System.canWrite(context)) {
            try {
                val permissionIntent = Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(permissionIntent)
                speak("Brightness control ke liye Android settings mein BITTU ko Modify system settings ki permission dein, phir command dobara boliye.")
            } catch (_: Exception) {
                speak("Brightness permission manually BITTU app settings mein enable karein.")
            }
            return true
        }
        return try {
            val current = Settings.System.getInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128
            )
            val target = when {
                requestedPercent != null -> (requestedPercent.coerceIn(10, 100) * 255 / 100).coerceIn(26, 255)
                wantsUp -> (current + 38).coerceAtMost(255)
                else -> (current - 38).coerceAtLeast(26)
            }
            val updated = Settings.System.putInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, target
            )
            val percent = target * 100 / 255
            speak(if (updated) "Screen brightness $percent percent kar di." else "Brightness change nahi ho payi.")
            true
        } catch (_: SecurityException) {
            speak("Android ne brightness change rok diya. Modify system settings permission check karein.")
            true
        } catch (_: Exception) {
            speak("Brightness change nahi ho payi.")
            true
        }
    }

    private fun handleTimerCommand(command: String): Boolean {
        val isTimerIntent = containsAny(
            command,
            "set timer", "start timer", "timer lagao", "timer laga do",
            "timer chalao", "ka timer", "minute timer", "minutes timer",
            "min timer", "mins timer", "second timer", "seconds timer",
            "hour timer", "hours timer", "मिनट टाइमर", "का टाइमर",
            "टाइमर लगाओ", "टाइमर चला", "टाइमर शुरू"
        )
        if (!isTimerIntent) return false

        val duration = Regex(
            """(\d{1,3})\s*(seconds?|secs?|sec|minutes?|mins?|min|hours?|hrs?|घंटे?|घंटा|मिनट|मिनिट|सेकंड)"""
        ).find(command)
        if (duration == null) {
            speak("Kitne samay ka timer lagana hai? Jaise 5 minute ka timer.")
            return true
        }

        val amount = duration.groupValues[1].toIntOrNull() ?: 0
        val unit = duration.groupValues[2]
        val multiplier = when {
            unit.startsWith("hour") || unit.startsWith("hr") || unit.startsWith("घंट") -> 3600
            unit.startsWith("sec") || unit.startsWith("सेकंड") -> 1
            else -> 60
        }
        val seconds = amount.toLong() * multiplier
        if (seconds !in 1L..86400L) {
            speak("Timer 1 second se 24 ghante ke beech ka rakhein.")
            return true
        }

        return launchClockIntent(
            Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds.toInt())
                .putExtra(AlarmClock.EXTRA_MESSAGE, "BITTU timer")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false),
            "Timer set karne ka Clock screen khol raha hoon. Wahan confirm karein."
        )
    }

    /**
     * Open the user's Calendar event composer for a reminder. Android/Calendar
     * asks the user to review and save it; BITTU never writes calendar data silently.
     */
    private fun handleReminderCommand(command: String): Boolean {
        val reminderIntent = containsAny(
            command,
            "remind me", "set reminder", "create reminder", "reminder lagao",
            "yaad dilana", "yaad dila dena", "yaad dilaana",
            "रिमाइंडर", "याद दिलाना", "याद दिला देना"
        )
        if (!reminderIntent) return false

        val clockTime = Regex("""\b(\d{1,2}):(\d{2})\s*(am|pm)?\b""").find(command)
        val markedTime = Regex("""\b(\d{1,2})\s*(am|pm|baje|बजे)\b""").find(command)
        val hourRaw = clockTime?.groupValues?.get(1)?.toIntOrNull()
            ?: markedTime?.groupValues?.get(1)?.toIntOrNull()
        val minute = clockTime?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (hourRaw == null || minute !in 0..59) {
            speak("Reminder kis samay chahiye? Jaise 'remind me to study at 6:30 PM'.")
            return true
        }

        val marker = clockTime?.groupValues?.get(3).orEmpty()
            .ifBlank { markedTime?.groupValues?.get(2).orEmpty() }
        val isPm = marker == "pm" || containsAny(command, "shaam", "sham", "evening", "raat", "रात", "शाम")
        val isAm = marker == "am" || containsAny(command, "subah", "morning", "सुबह", "सवेरे")
        var hour = hourRaw
        if (hour in 1..12 && !isPm && !isAm) {
            speak("Reminder ka time AM ya PM ke saath batayein.")
            return true
        }
        if (hour !in 0..23) {
            speak("Reminder ka samay sahi format mein batayein.")
            return true
        }
        if (hour in 1..12 && isPm && hour < 12) hour += 12
        if (hour == 12 && isAm) hour = 0

        val calendar = Calendar.getInstance()
        val tomorrow = containsAny(command, "tomorrow", "kal", "कल", "आने वाला कल")
        if (tomorrow) calendar.add(Calendar.DAY_OF_YEAR, 1)
        calendar.set(Calendar.HOUR_OF_DAY, hour)
        calendar.set(Calendar.MINUTE, minute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        if (!tomorrow && calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        var title = command
            .replace(Regex("""(?i)^.*?(remind me to|remind me|set reminder|create reminder|reminder|yaad dilana|yaad dila dena|yaad dilaana|रिमाइंडर|याद दिलाना|याद दिला देना)\s*"""), "")
            .replace(Regex("""\b\d{1,2}(:\d{2})?\s*(am|pm|baje|बजे)?\b"""), "")
            .replace(Regex("""(?i)\b(today|tomorrow|kal|aaj)\b"""), "")
            .replace(Regex("""(आज|कल|सुबह|शाम|रात)"""), "")
            .trim(' ', ',', '.', '-', ':')
        if (title.isBlank()) title = "BITTU reminder"

        val begin = calendar.timeInMillis
        val finish = begin + 15L * 60L * 1000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.take(120))
            putExtra(CalendarContract.Events.DESCRIPTION, "Reminder created with BITTU. Review and save in Calendar.")
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, finish)
            putExtra(CalendarContract.Events.EVENT_TIMEZONE, calendar.timeZone.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (context.packageManager.resolveActivity(intent, 0) == null) {
                speak("Calendar app nahi mili. Phone ke Calendar app mein reminder manually banayein.")
                true
            } else {
                context.startActivity(intent)
                speak("Reminder details Calendar mein khol di hain. Check karke Save dabayein.")
                true
            }
        } catch (_: Exception) {
            speak("Calendar reminder screen nahi khul payi. Calendar app mein manually try karein.")
            true
        }
    }

    private fun handleAlarmCommand(command: String): Boolean {
        val isAlarmIntent = containsAny(
            command,
            "set alarm", "alarm set", "alarm lagao", "alarm laga do",
            "alarm set karo", "wake me", "जगाने का अलार्म",
            "अलार्म लगाओ", "अलार्म लगा दो", "अलार्म सेट"
        )
        if (!isAlarmIntent) return false

        val clockTime = Regex("""\b(\d{1,2})[:.](\d{2})\b""").find(command)
        val hourOnly = Regex("""(?:^|\s)(\d{1,2})\s*(am|pm|baje|बजे)(?:\s|$)""").find(command)
        var hour = clockTime?.groupValues?.get(1)?.toIntOrNull()
            ?: hourOnly?.groupValues?.get(1)?.toIntOrNull()
        val minute = clockTime?.groupValues?.get(2)?.toIntOrNull() ?: 0

        if (hour == null) {
            speak("Kis samay ka alarm lagana hai? Jaise subah 6 baje ya 6:30 PM.")
            return true
        }
        if (minute !in 0..59 || hour !in 0..23) {
            speak("Alarm ka time sahi format mein batayein, jaise 6:30 AM.")
            return true
        }

        val isPm = command.contains("pm") ||
            containsAny(command, "shaam", "sham", "evening", "raat", "रात", "शाम")
        val isAm = command.contains("am") ||
            containsAny(command, "subah", "morning", "सुबह", "सवेरे")
        if (hour in 1..12 && !isPm && !isAm) {
            speak("Subah ya shaam? AM ya PM confirm karke alarm lagaiye.")
            return true
        }
        if (hour in 1..12 && isPm && hour < 12) hour += 12
        if (hour == 12 && isAm) hour = 0

        return launchClockIntent(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "BITTU alarm")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false),
            "Alarm set karne ka Clock screen khol raha hoon. Time check karke confirm karein."
        )
    }

    private fun launchClockIntent(intent: Intent, successMessage: String): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(intent, 0) == null) {
                speak("Is phone par compatible Clock app nahi mili.")
                return true
            }
            context.startActivity(intent)
            speak(successMessage)
            true
        } catch (_: Exception) {
            speak("Clock app nahi khul payi. Phone ki Clock app se dobara try karein.")
            true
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
            context.startActivity(intent)
            speak("Call history khol raha hoon.")
            true
        } catch (_: Exception) {
            val phone = installedApps.find("Phone")
            if (phone != null && installedApps.open(phone)) {
                speak("Phone app khol raha hoon. Wahan Recents ya Call history dekhein.")
            } else {
                speak("Call history nahi khul payi. Phone app mein Recents dekhein.")
            }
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
