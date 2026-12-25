package com.bittu.ai

import java.util.Locale

/**
 * Lightweight script/language hinting for Android TTS.
 * A locale is selected only when the installed TTS engine reports support.
 */
internal object VoiceLanguageResolver {
    fun resolve(text: String): Locale {
        val value = text.trim()
        if (value.isEmpty()) return Locale.getDefault()
        return when {
            has(value, 0x0900, 0x097F) -> Locale("hi", "IN")
            has(value, 0x0980, 0x09FF) -> Locale("bn", "IN")
            has(value, 0x0A00, 0x0A7F) -> Locale("pa", "IN")
            has(value, 0x0A80, 0x0AFF) -> Locale("gu", "IN")
            has(value, 0x0B00, 0x0B7F) -> Locale("or", "IN")
            has(value, 0x0B80, 0x0BFF) -> Locale("ta", "IN")
            has(value, 0x0C00, 0x0C7F) -> Locale("te", "IN")
            has(value, 0x0C80, 0x0CFF) -> Locale("kn", "IN")
            has(value, 0x0D00, 0x0D7F) -> Locale("ml", "IN")
            has(value, 0x0D80, 0x0DFF) -> Locale("si", "LK")
            has(value, 0x0E00, 0x0E7F) -> Locale("th", "TH")
            has(value, 0x0E80, 0x0EFF) -> Locale("lo", "LA")
            has(value, 0x0F00, 0x0FFF) -> Locale("bo", "IN")
            has(value, 0x0590, 0x05FF) -> Locale("he", "IL")
            has(value, 0x0600, 0x06FF) -> {
                if (Regex("[ٹڈڑںھچژگ]").containsMatchIn(value)) Locale("ur", "PK")
                else if (Regex("[پچژگ]").containsMatchIn(value)) Locale("fa", "IR")
                else Locale("ar", "SA")
            }
            has(value, 0x3040, 0x30FF) -> Locale("ja", "JP")
            has(value, 0xAC00, 0xD7AF) -> Locale("ko", "KR")
            has(value, 0x4E00, 0x9FFF) -> Locale("zh", "CN")
            has(value, 0x0400, 0x052F) -> Locale("ru", "RU")
            has(value, 0x0370, 0x03FF) -> Locale("el", "GR")
            else -> resolveLatin(value)
        }
    }

    private fun resolveLatin(text: String): Locale {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            Regex("[ñ¿¡]").containsMatchIn(lower) ||
                containsWord(lower, "hola", "gracias", "porque", "mañana", "buenos") ->
                Locale("es", "ES")
            Regex("[ãõ]").containsMatchIn(lower) ||
                containsWord(lower, "obrigado", "obrigada", "você", "não", "bom dia") ->
                Locale("pt", "BR")
            Regex("[äöüß]").containsMatchIn(lower) ||
                containsWord(lower, "danke", "bitte", "und", "nicht", "guten tag") ->
                Locale("de", "DE")
            Regex("[àâçéèêëîïôûùüÿœ]").containsMatchIn(lower) ||
                containsWord(lower, "bonjour", "merci", "avec", "être", "vous") ->
                Locale("fr", "FR")
            containsWord(lower, "ciao", "grazie", "buongiorno", "perché", "sono") ->
                Locale("it", "IT")
            containsWord(lower, "hello", "please", "thanks", "what", "where", "how") ->
                Locale("en", "IN")
            else -> Locale.getDefault().takeIf { it.language.isNotBlank() } ?: Locale("en", "IN")
        }
    }

    private fun containsWord(text: String, vararg words: String): Boolean =
        words.any { Regex("(?<![\\p{L}])" + Regex.escape(it) + "(?![\\p{L}])").containsMatchIn(text) }

    private fun has(text: String, start: Int, end: Int): Boolean =
        text.any { it.code in start..end }
}
