package com.bittu.ai

import android.app.AlertDialog
import android.content.Context
import org.json.JSONArray
import java.util.Locale

/** Free on-device assistant core. Each profile has separate app-private memory. */
class BittuV2Core(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bittu_v2_private", Context.MODE_PRIVATE)
    val profileId: String get() = prefs.getString("active_profile", "owner") ?: "owner"
    val sessionId: String get() = "bittu-v2-$profileId"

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
    } catch (_: Exception) { JSONArray() }

    private fun remember(value: String): String {
        val clean = value.trim().take(240)
        if (clean.isBlank()) return "Kya yaad rakhna hai, woh bhi batao."
        val items = memories()
        items.put(clean)
        while (items.length() > 30) items.remove(0)
        prefs.edit().putString(memoryKey(), items.toString()).apply()
        return "Theek hai, is profile mein yaad rakh liya: $clean"
    }

    fun memoryContext(): String {
        val items = memories()
        return (0 until items.length()).mapNotNull { i -> items.optString(i).takeIf { it.isNotBlank() } }
            .joinToString("\n").take(3000)
    }

    fun handleOffline(raw: String): String? {
        val q = raw.trim().lowercase(Locale.ROOT)
        val prefixes = listOf("yaad rakhna", "yaad rakh lo", "remember this", "remember that", "इसे याद रखना", "याद रखना")
        prefixes.firstOrNull { q.startsWith(it) }?.let { prefix ->
            return remember(raw.trim().drop(prefix.length).trim().trimStart(':', '-', ' '))
        }
        if (listOf("kya yaad hai", "what do you remember", "meri memory dikhao", "क्या याद है").any { q.contains(it) }) {
            val saved = memoryContext()
            return if (saved.isBlank()) "Is profile mein abhi koi personal memory save nahi hai."
            else "Is profile ki saved memories:\n$saved"
        }
        if (listOf("sab bhool jao", "memory clear", "forget everything", "यादें मिटा").any { q.contains(it) }) {
            prefs.edit().remove(memoryKey()).apply()
            return "Is profile ki saved memories clear kar di gayi hain."
        }
        if (listOf("hello", "hi bittu", "namaste", "नमस्ते", "हेलो").any { q == it || q.startsWith("$it ") }) {
            return "Namaste! Main BITTU hoon. Main offline basic commands aur is profile ki memory sambhal sakta hoon."
        }
        if (listOf("tum kya kar sakte", "what can you do", "help bittu", "madad karo", "मदद करो").any { q.contains(it) }) {
            return "Main offline supported phone commands chala sakta hoon aur is profile ki baatein yaad rakh sakta hoon. Internet par connected AI se detailed jawab milte hain."
        }
        return null
    }

    fun offlineFallback(): String =
        "Abhi internet/AI server available nahi hai. Main offline basic phone commands aur saved memory mein madad kar sakta hoon."
}
