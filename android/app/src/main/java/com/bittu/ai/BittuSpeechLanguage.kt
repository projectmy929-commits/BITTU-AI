package com.bittu.ai

import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import java.util.Locale

/**
 * Shared language policy for BITTU voice input and output.
 *
 * Language switching is not restricted to an app-maintained allow-list:
 * Android may use any language model supported and installed by the active
 * RecognitionService. The recognizer reports the language it actually detects.
 */
internal object BittuSpeechLanguage {
    const val DEFAULT_TAG = "hi-IN"

    private val languageTagPattern =
        Regex("^[A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,8}){0,3}$")

    fun normalizeTag(value: String?, fallback: String = DEFAULT_TAG): String {
        val candidate = value?.trim().orEmpty()
        if (candidate.isBlank() || !languageTagPattern.matches(candidate)) return fallback
        val locale = Locale.forLanguageTag(candidate)
        return if (locale.language.isNullOrBlank()) fallback else locale.toLanguageTag()
    }

    fun recognizerIntent(languageTag: String, maxResults: Int = 1): Intent {
        val tag = normalizeTag(languageTag)
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults)

            if (Build.VERSION.SDK_INT >= 34) {
                // No allowed-language list: let the installed recognition
                // service switch among every language model it actually supports.
                putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                    RecognizerIntent.LANGUAGE_SWITCH_QUICK_RESPONSE
                )
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
            }
        }
    }

    fun ttsLocale(text: String, detectedTag: String?): Locale {
        val scriptLocale = when {
            containsRange(text, 0x0900, 0x097F) -> Locale.forLanguageTag("hi-IN")
            containsRange(text, 0x0980, 0x09FF) -> Locale.forLanguageTag("bn-IN")
            containsRange(text, 0x0A00, 0x0A7F) -> Locale.forLanguageTag("pa-IN")
            containsRange(text, 0x0A80, 0x0AFF) -> Locale.forLanguageTag("gu-IN")
            containsRange(text, 0x0B00, 0x0B7F) -> Locale.forLanguageTag("or-IN")
            containsRange(text, 0x0B80, 0x0BFF) -> Locale.forLanguageTag("ta-IN")
            containsRange(text, 0x0C00, 0x0C7F) -> Locale.forLanguageTag("te-IN")
            containsRange(text, 0x0C80, 0x0CFF) -> Locale.forLanguageTag("kn-IN")
            containsRange(text, 0x0D00, 0x0D7F) -> Locale.forLanguageTag("ml-IN")
            containsRange(text, 0x0E00, 0x0E7F) -> Locale.forLanguageTag("th-TH")
            containsRange(text, 0x0E80, 0x0EFF) -> Locale.forLanguageTag("lo-LA")
            containsRange(text, 0x1000, 0x109F) -> Locale.forLanguageTag("my-MM")
            containsRange(text, 0x3040, 0x30FF) -> Locale.forLanguageTag("ja-JP")
            containsRange(text, 0xAC00, 0xD7AF) -> Locale.forLanguageTag("ko-KR")
            containsRange(text, 0x0590, 0x05FF) -> Locale.forLanguageTag("he-IL")
            containsRange(text, 0x0600, 0x06FF) -> Locale.forLanguageTag(
                normalizeArabicTag(detectedTag)
            )
            containsRange(text, 0x0370, 0x03FF) -> Locale.forLanguageTag("el-GR")
            containsRange(text, 0x0400, 0x04FF) -> Locale.forLanguageTag(
                normalizeTag(detectedTag, "ru-RU")
            )
            containsHan(text) -> Locale.forLanguageTag("zh-CN")
            else -> Locale.forLanguageTag(normalizeTag(detectedTag, "en-IN"))
        }
        return if (scriptLocale.language.isNullOrBlank()) Locale.getDefault() else scriptLocale
    }

    private fun normalizeArabicTag(value: String?): String {
        val normalized = normalizeTag(value, "ar-SA")
        return if (normalized.startsWith("ar", ignoreCase = true)) normalized else "ar-SA"
    }

    // Keep this helper compatible with BITTU's minSdk 23 without extra
    // core-library desugaring; the language scripts we inspect are BMP ranges.
    private fun containsRange(text: String, start: Int, end: Int): Boolean =
        text.any { it.code in start..end }

    private fun containsHan(text: String): Boolean =
        text.any {
            it.code in 0x3400..0x4DBF ||
                it.code in 0x4E00..0x9FFF ||
                it.code in 0xF900..0xFAFF
        }
}
