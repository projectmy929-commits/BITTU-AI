package com.bittu.ai

import android.app.AlertDialog
import android.content.Context
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Free on-device assistant core.
 * Memory is stored in app-private storage and separated by the selected profile.
 * The local rule engine is a fallback, not a claim of sentience or full language understanding.
 */
class BittuV2Core(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bittu_v2_private", Context.MODE_PRIVATE)

    val profileId: String
        get() = prefs.getString("active_profile", "owner") ?: "owner"

    val sessionId: String
        get() = "bittu-v2-$profileId"

    fun showProfilePicker(context: Context, onChanged: (String) -> Unit) {
        val labels = arrayOf("Owner profile", "Second user profile")
        val ids = arrayOf("owner", "second")
        AlertDialog.Builder(context)
            .setTitle("BITTU profile")
            .setSingleChoiceItems(labels, if (profileId == "second") 1 else 0) { dialog, which ->
                prefs.edit().putString("active_profile", ids[which]).apply()
                dialog.dismiss()
                onChanged(labels[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun memoryKey() = "memory_$profileId"

    private fun memories(): JSONArray = try {
        JSONArray(prefs.getString(memoryKey(), "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun remember(value: String): String {
        val clean = value.trim().take(240)
        if (clean.isBlank()) return "Kya yaad rakhna hai, woh bhi batao."
        val items = memories()
        items.put(clean)
        while (items.length() > 40) items.remove(0)
        prefs.edit().putString(memoryKey(), items.toString()).apply()
        return "Theek hai, is profile mein yaad rakh liya: $clean"
    }

    fun memoryContext(): String {
        val items = memories()
        return (0 until items.length())
            .mapNotNull { i -> items.optString(i).takeIf { it.isNotBlank() } }
            .joinToString("\n")
            .take(4000)
    }

    private fun containsAny(text: String, phrases: List<String>) =
        phrases.any { text.contains(it) }

    /** Local intent and conversation fallback; no network or paid API is used here. */
    fun handleOffline(raw: String): String? {
        val original = raw.trim()
        if (original.isBlank()) return null
        val q = original.lowercase(Locale.ROOT)
            .replace(Regex("[,.!?।]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val rememberPrefixes = listOf(
            "bittu yaad rakhna", "bittu yaad rakh lo",
            "please remember that", "remember this", "remember that",
            "yaad rakhna", "yaad rakh lo", "ye baat yaad rakhna",
            "इसे याद रखना", "यह याद रखना", "याद रखना", "याद रख लो"
        )
        val prefix = rememberPrefixes.firstOrNull { q.startsWith(it) }
        if (prefix != null) {
            val originalPrefix = original.take(prefix.length)
            return remember(original.drop(originalPrefix.length).trim().trimStart(':', '-', ' '))
        }

        if (containsAny(q, listOf(
                "kya yaad hai", "mujhe kya yaad", "meri memory dikhao",
                "what do you remember", "show my memory", "मेरी यादें बताओ", "क्या याद है"
            ))) {
            val saved = memoryContext()
            return if (saved.isBlank()) "Is profile mein abhi koi personal memory save nahi hai."
            else "Is profile ki saved baatein:\n$saved"
        }

        if (containsAny(q, listOf(
                "sab bhool jao", "memory clear", "clear my memory",
                "forget everything", "meri memory mita", "यादें मिटा", "सब भूल जाओ"
            ))) {
            prefs.edit().remove(memoryKey()).apply()
            return "Is profile ki saved memory clear kar di gayi hai."
        }

        if (containsAny(q, listOf("tumhara naam", "who are you", "your name", "kaun ho", "कौन हो"))) {
            return "Main BITTU hoon — tumhara Android AI assistant. Online hone par connected AI se detail mein baat karta hoon; offline mein basic local help aur memory sambhalta hoon."
        }

        if (containsAny(q, listOf("time kya", "kitne baje", "current time", "what time is it", "समय बताओ", "कितने बजे"))) {
            val time = SimpleDateFormat("h:mm a", Locale("hi", "IN")).format(Date())
            return "Abhi phone ke local time ke mutabik $time baj rahe hain."
        }

        if (containsAny(q, listOf(
                "tum kya kar sakte", "what can you do", "help bittu",
                "madad karo", "मदद करो", "kya kya kar sakte"
            ))) {
            return "Main offline saved memory, basic Hindi conversation aur supported phone commands mein madad kar sakta hoon. Internet par connected AI se detailed jawab milte hain. Torch, apps aur settings ke liye Android permission aur phone support zaroori hai."
        }

        if (containsAny(q, listOf("hello", "hi bittu", "hey bittu", "namaste", "नमस्ते", "हेलो", "प्रणाम"))) {
            return "Namaste! Bolo, kya kaam hai? Main sun raha hoon."
        }

        if (containsAny(q, listOf("thank you", "thanks bittu", "shukriya", "धन्यवाद", "शुक्रिया"))) {
            return "Koi baat nahi. Aur kuch kaam ho to batao."
        }

        if (containsAny(q, listOf("internet nahi", "offline ho", "net nahi chal", "no internet", "इंटरनेट नहीं"))) {
            return "Haan, abhi main offline mode mein hoon. Local memory aur supported phone commands kaam kar sakte hain; advanced AI jawab ke liye internet chahiye."
        }

        return null
    }

    fun offlineFallback(): String =
        "Abhi internet ya AI server available nahi hai. Main offline basic conversation, saved memory aur supported phone commands mein madad kar sakta hoon."
}
