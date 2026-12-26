package com.bittu.ai

import android.app.AlertDialog
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class BittuChatSession(
    val id: String,
    val title: String,
    val transcript: String,
    val updatedAt: Long
)

/**
 * Free on-device assistant core.
 * Memory is stored in app-private storage and scoped to the currently signed-in account.
 * The local rule engine is a fallback, not a claim of sentience or full language understanding.
 */
class BittuV2Core(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bittu_v2_private", Context.MODE_PRIVATE)

    /** Preserve the existing storage namespace while keeping data separate per account. */
    val profileId: String
        get() = "owner"

    private val accountScope: String
        get() = prefs.getString("active_account_id", "guest") ?: "guest"

    /** Stable namespace for private, account-scoped local agent profiles. */
    val localAgentScope: String
        get() = accountScope

    fun isGuestAccount(): Boolean = accountScope == "guest"

    /** Local profile data is namespaced by the signed-in account. */
    fun setAccountId(userId: String?) {
        val safeId = userId?.trim()?.takeIf { it.isNotEmpty() } ?: "guest"
        // Preserve notes captured in offline guest mode when a user signs in.
        // Notes from another authenticated account are never copied across accounts.
        val guestSnapshot = if (accountScope == "guest" && safeId != "guest") {
            memoryContext()
        } else {
            ""
        }
        prefs.edit()
            .putString("active_account_id", safeId)
            .putString("active_profile", "owner")
            .apply()
        if (guestSnapshot.isNotBlank()) restoreMemoryContext(guestSnapshot)
    }

    private fun legacySessionKey() = "session_id_${accountScope}_$profileId"
    private fun activeChatKey() = "active_chat_session_${accountScope}_$profileId"
    private fun chatHistoryKey() = "chat_history_${accountScope}_$profileId"

    val sessionId: String
        get() {
            prefs.getString(activeChatKey(), null)?.takeIf { it.isNotBlank() }?.let { return it }
            val legacy = prefs.getString(legacySessionKey(), null)?.takeIf { it.isNotBlank() }
            // Preserve the first installed session ID so backend memory remains reachable after upgrade.
            val created = legacy ?: (
                "bittu-v2-$profileId-" +
                    UUID.nameUUIDFromBytes("$accountScope:$profileId".toByteArray(Charsets.UTF_8)).toString()
                )
            prefs.edit().putString(legacySessionKey(), created).putString(activeChatKey(), created).apply()
            return created
        }

    private fun readChatSessions(): MutableList<BittuChatSession> {
        val array = try {
            JSONArray(prefs.getString(chatHistoryKey(), "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val sessions = mutableListOf<BittuChatSession>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").takeIf { it.length in 8..120 } ?: continue
            sessions.add(
                BittuChatSession(
                    id = id,
                    title = item.optString("title", "Previous chat").take(80),
                    transcript = item.optString("transcript").take(30000),
                    updatedAt = item.optLong("updatedAt", 0L)
                )
            )
        }
        return sessions.distinctBy { it.id }.sortedByDescending { it.updatedAt }.take(24).toMutableList()
    }

    private fun writeChatSessions(sessions: List<BittuChatSession>) {
        val array = JSONArray()
        sessions.sortedByDescending { it.updatedAt }.take(24).forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title.take(80))
                    .put("transcript", item.transcript.take(30000))
                    .put("updatedAt", item.updatedAt)
            )
        }
        prefs.edit().putString(chatHistoryKey(), array.toString()).apply()
    }

    fun chatSessions(): List<BittuChatSession> {
        val sessions = readChatSessions()
        if (sessions.isNotEmpty()) return sessions
        // Migrate the existing stable chat session without changing its backend ID.
        val legacyId = sessionId
        val migrated = BittuChatSession(legacyId, "Previous conversation", "", System.currentTimeMillis())
        writeChatSessions(listOf(migrated))
        return listOf(migrated)
    }

    fun activeChatTranscript(): String =
        chatSessions().firstOrNull { it.id == sessionId }?.transcript.orEmpty()

    fun saveChatTranscript(transcript: String) {
        val id = sessionId
        val sessions = readChatSessions()
        val old = sessions.firstOrNull { it.id == id }
        val firstUserLine = transcript.lineSequence()
            .firstOrNull { it.startsWith("YOU:") || it.startsWith("Aap:") || it.startsWith("USER:") }
            ?.substringAfter(":")
            ?.trim()
            .orEmpty()
        val title = if (firstUserLine.isBlank()) {
            old?.title?.takeIf { it.isNotBlank() } ?: "New chat"
        } else {
            firstUserLine.replace(Regex("\\s+"), " ").take(54).let {
                if (firstUserLine.length > 54) it.trimEnd() + "…" else it
            }
        }
        val updated = BittuChatSession(id, title, transcript.takeLast(30000), System.currentTimeMillis())
        writeChatSessions(listOf(updated) + sessions.filterNot { it.id == id })
    }

    fun startNewChatSession(initialTranscript: String): String {
        val id = "bittu-v2-$profileId-" + UUID.randomUUID().toString()
        prefs.edit().putString(activeChatKey(), id).apply()
        writeChatSessions(
            listOf(BittuChatSession(id, "New chat", initialTranscript.take(30000), System.currentTimeMillis())) +
                readChatSessions().filterNot { it.id == id }
        )
        return id
    }

    fun switchChatSession(id: String): String? {
        val session = chatSessions().firstOrNull { it.id == id } ?: return null
        prefs.edit().putString(activeChatKey(), session.id).apply()
        return session.transcript
    }

    /** Remove one local transcript after the authenticated cloud delete succeeds. */
    @Synchronized
    fun deleteChatSession(id: String): Boolean {
        val sessions = readChatSessions()
        if (sessions.none { it.id == id }) return false
        val remaining = sessions.filterNot { it.id == id }
        if (sessionId == id) {
            val nextId = remaining.firstOrNull()?.id
                ?: ("bittu-v2-$profileId-" + UUID.randomUUID().toString())
            val nextSessions = if (remaining.isEmpty()) {
                listOf(BittuChatSession(nextId, "New chat", "", System.currentTimeMillis()))
            } else remaining
            prefs.edit().putString(activeChatKey(), nextId).apply()
            writeChatSessions(nextSessions)
        } else {
            writeChatSessions(remaining)
        }
        return true
    }

    /** Read-only Personal Mode and privacy details; profile switching is disabled. */
    fun showProfilePicker(context: Context, onChanged: (String) -> Unit) {
        val details = """
            One private personal profile is enabled per signed-in account.
            Other accounts have their own separate profile and memory.

            MEMORY
            Local memory stays in this app's private storage and is scoped to the signed-in account. Cloud AI and memory requests use your active Supabase session.

            MICROPHONE
            Listen starts when you tap it. Hey Bittu starts only after you enable it and displays an ongoing notification with a Stop control.

            SCREEN READING
            BITTU reads visible text only after your request. Banking, UPI, wallet, authenticator and password apps are blocked.

            CALLS AND SMS
            BITTU opens the contact picker, dialer or SMS composer. You review the number and place the call or press Send yourself.
        """.trimIndent()
        AlertDialog.Builder(context)
            .setTitle("BITTU Personal Mode & Privacy")
            .setMessage(details)
            .setPositiveButton("OK") { _, _ -> onChanged("Personal profile") }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun memoryKey() = "memory_${accountScope}_$profileId"

    private fun memories(): JSONArray = try {
        JSONArray(prefs.getString(memoryKey(), "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun remember(value: String): String {
        val clean = value.trim().take(240)
        if (clean.isBlank()) return "Kya yaad rakhna hai, woh bhi batao."
        val oldItems = memories()
        val items = JSONArray()
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optString(i)
            if (!item.equals(clean, ignoreCase = true)) items.put(item)
        }
        items.put(clean)
        while (items.length() > 80) items.remove(0)
        var totalChars = (0 until items.length()).sumOf { items.optString(it).length } +
            maxOf(0, items.length() - 1)
        while (items.length() > 1 && totalChars > 3900) {
            totalChars -= items.optString(0).length + 1
            items.remove(0)
        }
        prefs.edit().putString(memoryKey(), items.toString()).apply()
        return "Theek hai, aapki personal profile mein yaad rakh liya: $clean"
    }

    fun memoryItems(): List<String> {
        val items = memories()
        return (0 until items.length())
            .mapNotNull { i -> items.optString(i).takeIf { it.isNotBlank() } }
    }

    @Synchronized
    fun removeMemory(value: String): Boolean {
        val oldItems = memories()
        val remaining = JSONArray()
        var removed = false
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optString(i)
            if (item.equals(value, ignoreCase = true)) removed = true
            else remaining.put(item)
        }
        if (removed) prefs.edit().putString(memoryKey(), remaining.toString()).apply()
        return removed
    }

    fun memoryContext(): String = memoryItems().joinToString("\n").take(4000)

    private val memorySavePrefixes = listOf(
        "bittu yaad rakhna", "bittu yaad rakh lo",
        "please remember that", "remember this", "remember that",
        "yaad rakhna", "yaad rakh lo", "ye baat yaad rakhna",
        "इसे याद रखना", "यह याद रखना", "याद रखना", "याद रख लो"
    )

    private fun normalizeMemoryCommand(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(Regex("[,.!?।:;]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun isMemorySaveCommand(value: String): Boolean {
        val normalized = normalizeMemoryCommand(value)
        return memorySavePrefixes.any { normalized == it || normalized.startsWith("$it ") }
    }

    fun isMemoryClearCommand(value: String): Boolean {
        val normalized = normalizeMemoryCommand(value)
        return listOf(
            "sab bhool jao", "memory clear", "clear my memory",
            "forget everything", "meri memory mita", "yaade mita", "यादें मिटा", "सब भूल जाओ"
        ).any { normalized.contains(it) }
    }

    private fun stripMemorySavePrefix(raw: String, prefix: String): String {
        val separator = """[\\s,;:!?।.-]+"""
        val pattern = prefix.split(" ").joinToString(separator) { Regex.escape(it) }
        val matcher = Regex("""^\\s*$pattern(?=$|[\\s,;:!?।.-])""", RegexOption.IGNORE_CASE)
        val match = matcher.find(raw) ?: return raw.trim()
        return raw.substring(match.range.last + 1).trim().trimStart(':', '-', ',', ';', ' ')
    }


    /**
     * Merge an authenticated cloud snapshot into local memory without deleting
     * device-only notes when the cloud is empty or temporarily behind.
     */
    fun restoreMemoryContext(context: String) {
        val local = memories()
        val localNotes = (0 until local.length()).map { index -> local.optString(index) }
        val boundedNotes = mutableListOf<String>()
        var remainingChars = 4000
        MemorySnapshotMerger.merge(localNotes, context).asReversed().forEach { note ->
            val clean = note.trim()
            val cost = clean.length + if (boundedNotes.isEmpty()) 0 else 1
            if (clean.isNotBlank() && cost <= remainingChars) {
                boundedNotes.add(0, clean)
                remainingChars -= cost
            }
        }
        val restored = JSONArray()
        boundedNotes.forEach { restored.put(it) }
        prefs.edit().putString(memoryKey(), restored.toString()).apply()
    }

    /** Keep device and cloud state consistent after an explicit forget command. */
    fun clearLocalMemory() {
        prefs.edit().remove(memoryKey()).apply()
    }

    /**
     * Clear this device's cache after the server confirms account deletion.
     * Other local guest data is kept; the deleted account's notes and session ID
     * are removed before switching the device back to guest scope.
     */
    fun clearDeletedAccountData() {
        val deletedScope = accountScope
        if (deletedScope == "guest") {
            clearLocalMemory()
            return
        }
        prefs.edit()
            .remove("memory_${deletedScope}_$profileId")
            .remove("session_id_${deletedScope}_$profileId")
            .remove("active_chat_session_${deletedScope}_$profileId")
            .remove("chat_history_${deletedScope}_$profileId")
            .putString("active_account_id", "guest")
            .putString("active_profile", "owner")
            .apply()
    }

    private fun containsAny(text: String, phrases: List<String>) =
        phrases.any { text.contains(it) }

    /** Small, deterministic integer calculator. Never evaluates arbitrary user code. */
    private fun calculateOffline(raw: String): String? {
        val normalized = raw.lowercase(Locale.ROOT)
            .replace("गुना", "*").replace("गुणा", "*")
            .replace("जोड़", "+").replace("जमा", "+")
            .replace("घटा", "-").replace("भाग", "/")
            .replace("plus", "+").replace("minus", "-")
            .replace("times", "*").replace("multiplied by", "*")
            .replace("divided by", "/")
            .replace("into", "*").replace("x", "*")
            .replace("कितना होता है", "").replace("कितना होगा", "")
            .replace("calculate", "").replace("calculator", "")
            .replace("गणना करो", "").replace("हिसाब करो", "")
            .trim()
        val match = Regex("^(-?\\d+)\\s*([+*/×÷-])\\s*(-?\\d+)$").matchEntire(normalized)
            ?: return null
        val left = match.groupValues[1].toLongOrNull() ?: return "Yeh number bahut bada hai."
        val right = match.groupValues[3].toLongOrNull() ?: return "Yeh number bahut bada hai."
        val operator = match.groupValues[2]
        val answer = when (operator) {
            "+" -> left + right
            "-", "−" -> left - right
            "*", "×" -> left * right
            "/", "÷" -> {
                if (right == 0L) return "Zero se divide nahi kar sakte."
                if (left % right == 0L) return (left / right).toString()
                return (left.toDouble() / right.toDouble()).toString()
            }
            else -> return null
        }
        return answer.toString()
    }

    /** Local intent and conversation fallback; no network or paid API is used here. */
    fun handleOffline(raw: String): String? {
        val original = raw.trim()
        if (original.isBlank()) return null
        calculateOffline(original)?.let { return it }

        val q = normalizeMemoryCommand(original)

        if (containsAny(q, listOf(
                "mai kon hu", "main kon hu", "main kaun hu", "mai kaun hu",
                "who am i", "what is my name", "mera naam kya hai",
                "मेरा नाम क्या है", "मेरा नाम बताओ", "मैं कौन हूँ", "मैं कौन हूं"
            ))) {
            return "Aapka preferred naam is account profile mein abhi set nahi hai."
        }

        if (containsAny(q, listOf(
                "tumhara naam kya hai", "aapka naam kya hai",
                "what is your name", "what s your name",
                "what is your assistant name", "what s your assistant name",
                "तुम्हारा नाम क्या है", "आपका नाम क्या है"
            ))) {
            return "Mera naam BITTU AI hai."
        }

        if (containsAny(q, listOf(
                "tumhara ai kisne banaya", "tumhe kisne banaya",
                "who made you", "who created you",
                "तुम्हें किसने बनाया", "तुम्हारा ai किसने बनाया"
            ))) {
            return "Main BITTU AI project ka assistant hoon."
        }

        if (containsAny(q, listOf(
                "tum itna bakwas kyu karti ho", "tum itni bakwas kyu karti ho",
                "tum itna backwash kyu karti ho", "you talk nonsense"
            ))) {
            return "Arre, roast mode ON ho gaya kya? 😄 Chalo, ab seedha aur sahi jawab deti hoon."
        }

        val prefix = memorySavePrefixes.firstOrNull { q == it || q.startsWith("$it ") }
        if (prefix != null) {
            return remember(stripMemorySavePrefix(original, prefix))
        }

        if (containsAny(q, listOf(
                "kya yaad hai", "mujhe kya yaad", "meri memory dikhao",
                "what do you remember", "show my memory", "मेरी यादें बताओ", "क्या याद है"
            ))) {
            val saved = memoryContext()
            return if (saved.isBlank()) "Aapki personal profile mein abhi koi memory save nahi hai."
            else "Aapki personal profile ki saved baatein:\n$saved"
        }

        if (containsAny(q, listOf(
                "sab bhool jao", "memory clear", "clear my memory",
                "forget everything", "meri memory mita", "यादें मिटा", "सब भूल जाओ"
            ))) {
            prefs.edit().remove(memoryKey()).apply()
            return "Is profile ki saved memory clear kar di gayi hai."
        }

        if (containsAny(q, listOf(
                "whatsapp call cut", "whatsapp call end", "call cut karo", "call kaat do",
                "call band karo", "व्हाट्सएप कॉल काट", "कॉल काट दो", "कॉल बंद करो"
            ))) {
            return "WhatsApp call ko BITTU abhi seedhe disconnect nahi kar sakta. Call screen par End call button dabayein."
        }



        return null
    }

    fun offlineFallback(): String =
        "Abhi internet ya AI server available nahi hai. Main offline basic conversation, saved memory, date-time, simple calculator aur supported phone commands mein madad kar sakta hoon."
}
