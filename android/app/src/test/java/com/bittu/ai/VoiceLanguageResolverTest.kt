package com.bittu.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceLanguageResolverTest {
    @Test
    fun resolvesCommonIndianScripts() {
        assertEquals("hi", VoiceLanguageResolver.resolve("नमस्ते").language)
        assertEquals("bn", VoiceLanguageResolver.resolve("তুমি কেমন আছো").language)
        assertEquals("pa", VoiceLanguageResolver.resolve("ਸਤ ਸ੍ਰੀ ਅਕਾਲ").language)
        assertEquals("gu", VoiceLanguageResolver.resolve("કેમ છો").language)
        assertEquals("ta", VoiceLanguageResolver.resolve("வணக்கம்").language)
        assertEquals("te", VoiceLanguageResolver.resolve("నమస్కారం").language)
        assertEquals("kn", VoiceLanguageResolver.resolve("ನಮಸ್ಕಾರ").language)
        assertEquals("ml", VoiceLanguageResolver.resolve("നമസ്കാരം").language)
    }

    @Test
    fun resolvesSeveralWorldScripts() {
        assertEquals("ar", VoiceLanguageResolver.resolve("مرحبا").language)
        assertEquals("ja", VoiceLanguageResolver.resolve("こんにちは").language)
        assertEquals("ko", VoiceLanguageResolver.resolve("안녕하세요").language)
        assertEquals("zh", VoiceLanguageResolver.resolve("你好").language)
        assertEquals("ru", VoiceLanguageResolver.resolve("Привет").language)
        assertEquals("th", VoiceLanguageResolver.resolve("สวัสดี").language)
    }

    @Test
    fun recognizesCommonLatinLanguageHints() {
        assertEquals("es", VoiceLanguageResolver.resolve("¡Hola, gracias!").language)
        assertEquals("fr", VoiceLanguageResolver.resolve("Bonjour, merci beaucoup").language)
        assertEquals("de", VoiceLanguageResolver.resolve("Guten Tag, danke").language)
        assertEquals("pt", VoiceLanguageResolver.resolve("Olá, não").language)
        assertEquals("en", VoiceLanguageResolver.resolve("Hello, how are you?").language)
    }
}
