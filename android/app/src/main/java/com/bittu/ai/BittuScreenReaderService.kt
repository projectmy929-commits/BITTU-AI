package com.bittu.ai

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

/**
 * On-demand, on-device screen text reader.
 * Text is collected only when MainActivity explicitly calls readVisibleText().
 * Nothing is stored or uploaded by this service.
 */
class BittuScreenReaderService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun collect(node: AccessibilityNodeInfo?, output: MutableList<String>) {
        if (node == null || output.size >= MAX_ITEMS) return
        if (!node.isPassword) {
            val value = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
            if (value.isNotBlank() && !looksSensitive(value)) {
                val clean = value.replace(Regex("\\s+"), " ").take(240)
                if (output.lastOrNull() != clean) output.add(clean)
            }
        }
        for (i in 0 until node.childCount) {
            if (output.size >= MAX_ITEMS) break
            collect(node.getChild(i), output)
        }
    }

    private fun looksSensitive(value: String): Boolean {
        val text = value.lowercase(Locale.ROOT)
        return listOf("enter otp", "one time password", "enter pin", "password", "passcode",
            "cvv", "security code", "otp").any { text.contains(it) }
    }

    companion object {
        private const val MAX_ITEMS = 80
        @Volatile private var instance: BittuScreenReaderService? = null

        fun isConnected(): Boolean = instance != null

        fun isReadRequest(raw: String): Boolean {
            val command = raw.lowercase(Locale.ROOT).trim()
            return listOf(
                "screen par kya hai", "screen pe kya hai", "screen par kya likha hai",
                "screen pe kya likha hai", "screen padho", "screen padh",
                "screen dikhao", "page padh ke batao", "read screen",
                "what is on my screen", "what's on my screen",
                "is page par kya hai", "yeh page samjhao", "ye page samjhao",
                "स्क्रीन पर क्या है", "स्क्रीन पे क्या है", "स्क्रीन पर क्या लिखा है",
                "स्क्रीन पढ़ो", "इस पेज पर क्या है", "यह स्क्रीन पढ़ो",
                "स्क्रीन दिखाओ"
            ).any { command.contains(it) }
        }

        private fun isSensitiveApp(packageName: String): Boolean {
            val blockedMarkers = listOf(
                "bank", "sbi", "hdfc", "icici", "axis", "kotak", "pnb",
                "canarabank", "unionbank", "idbi", "indusind", "federalbank",
                "upi", "wallet", "payment", "paytm", "phonepe", "gpay",
                "bhim", "nbu.paisa", "cred", "mobikwik", "freecharge",
                "amazonpay", "authenticator", "password", "passkey", "vault"
            )
            return blockedMarkers.any { packageName.contains(it) }
        }

        fun readVisibleText(): String {
            val service = instance ?: return "BITTU Screen Reader connected nahi hai. Accessibility setting check karein."
            return try {
                val root = service.rootInActiveWindow
                    ?: return "Current screen ka readable text available nahi hai."
                val packageName = root.packageName?.toString().orEmpty().lowercase(Locale.ROOT)
                if (isSensitiveApp(packageName)) {
                    return "Privacy ke liye BITTU banking, UPI, wallet, authenticator aur password apps ki screen nahi padhega."
                }
                val items = mutableListOf<String>()
                service.collect(root, items)
                val result = items.joinToString("\n").take(1800)
                val appLabel = try {
                    val info = service.packageManager.getApplicationInfo(packageName, 0)
                    service.packageManager.getApplicationLabel(info).toString()
                } catch (_: Exception) { "current app" }
                if (result.isBlank()) "Is screen par readable text nahi mila. Kuch apps screen content hide karte hain."
                else "$appLabel screen par dikh raha text (sirf phone par):\n$result"
            } catch (_: SecurityException) {
                "Android ne is screen ka text access nahi diya."
            } catch (_: Exception) {
                "Screen ka text abhi read nahi ho paya."
            }
        }
    }
}
