package com.bittu.ai

import java.util.Locale

/** Pure parser shared by the main chat and the wake-word voice service. */
internal object BittuMemoryCommandParser {
    private val savePrefixes = listOf(
        "bittu yaad rakhna", "bittu yaad rakh lo",
        "please remember that", "remember this", "remember that",
        "yaad rakhna", "yaad rakh lo", "ye baat yaad rakhna",
        "इसे याद रखना", "यह याद रखना", "याद रखना", "याद रख लो"
    )

    private val clearPhrases = listOf(
        "sab bhool jao", "memory clear", "clear my memory",
        "forget everything", "meri memory mita", "yaade mita",
        "यादें मिटा", "सब भूल जाओ"
    )

    fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(Regex("[,.!?।:;]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun isSaveCommand(value: String): Boolean {
        val normalized = normalize(value)
        return savePrefixes.any { normalized == it || normalized.startsWith("$it ") }
    }

    fun isClearCommand(value: String): Boolean {
        val normalized = normalize(value)
        return clearPhrases.any { normalized.contains(it) }
    }

    /** Returns null when this is not a save command; empty means no note was supplied. */
    fun savedContent(value: String): String? {
        val normalized = normalize(value)
        val prefix = savePrefixes.firstOrNull {
            normalized == it || normalized.startsWith("$it ")
        } ?: return null

        val separators = """[\\s,;:!?।.-]+"""
        val pattern = prefix.split(" ").joinToString(separators) { Regex.escape(it) }
        val matcher = Regex(
            """^\\s*$pattern(?=$|[\\s,;:!?।.-])""",
            RegexOption.IGNORE_CASE
        )
        val match = matcher.find(value) ?: return value.trim()
        return value.substring(match.range.last + 1)
            .trim()
            .trimStart(':', '-', ',', ';', ' ')
    }
}
