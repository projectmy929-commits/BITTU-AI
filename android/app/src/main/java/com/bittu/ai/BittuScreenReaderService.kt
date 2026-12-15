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

        fun readVisibleText(): String {
            val service = instance ?: return "BITTU Screen Reader connected nahi hai. Accessibility setting check karein."
            return try {
                val root = service.rootInActiveWindow
                    ?: return "Current screen ka readable text available nahi hai."
                val items = mutableListOf<String>()
                service.collect(root, items)
                val result = items.joinToString("\n").take(2500)
                if (result.isBlank()) "Is screen par readable text nahi mila. Kuch apps screen content hide karte hain."
                else "Screen par dikh raha text (local reading):\n$result"
            } catch (_: SecurityException) {
                "Android ne is screen ka text access nahi diya."
            } catch (_: Exception) {
                "Screen ka text abhi read nahi ho paya."
            }
        }
    }
}
