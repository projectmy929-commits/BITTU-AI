package com.bittu.ai

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class BittuSpeechLanguageTest {
    @Test
    fun normalizesSupportedLanguageTags() {
        assertEquals("en-US", BittuSpeechLanguage.normalizeTag("en-us"))
        assertEquals("hi-IN", BittuSpeechLanguage.normalizeTag("invalid tag"))
    }

    @Test
    fun selectsHindiForDevanagariEvenWhenRecognizerWasEnglish() {
        assertEquals(
            Locale.forLanguageTag("hi-IN"),
            BittuSpeechLanguage.ttsLocale("नमस्ते, BITTU!", "en-IN")
        )
    }

    @Test
    fun selectsDetectedLanguageForRomanizedSpeech() {
        assertEquals(
            Locale.forLanguageTag("fr-FR"),
            BittuSpeechLanguage.ttsLocale("Bonjour, comment ça va?", "fr-FR")
        )
    }

    @Test
    fun detectsJapaneseAndArabicScripts() {
        assertEquals(
            Locale.forLanguageTag("ja-JP"),
            BittuSpeechLanguage.ttsLocale("こんにちは", "en-IN")
        )
        assertEquals(
            Locale.forLanguageTag("ar-EG"),
            BittuSpeechLanguage.ttsLocale("مرحبا", "ar-EG")
        )
    }
}
