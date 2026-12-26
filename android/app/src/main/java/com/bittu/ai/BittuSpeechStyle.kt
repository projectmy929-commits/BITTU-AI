package com.bittu.ai

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/**
 * Selects the best installed system voice for Hindi or English.
 * Available voices and quality depend on the handset and installed speech data.
 */
object BittuSpeechStyle {
    private val HINDI = Locale("hi", "IN")
    private val ENGLISH = Locale("en", "IN")

    fun configure(engine: TextToSpeech, text: String) {
        val locale = if (text.any { it in '\u0900'..'\u097F' }) HINDI else ENGLISH
        val available = engine.isLanguageAvailable(locale)
        val target = when {
            available >= TextToSpeech.LANG_AVAILABLE -> locale
            locale.language == "en" && engine.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE ->
                Locale.ENGLISH
            else -> null
        }

        if (target != null) {
            val bestVoice: Voice? = runCatching {
                engine.voices
                    ?.asSequence()
                    ?.filter { it.locale.language == target.language }
                    ?.sortedWith(
                        compareByDescending<Voice> { it.quality }
                            .thenBy { it.latency }
                    )
                    ?.firstOrNull()
            }.getOrNull()

            if (bestVoice != null) {
                runCatching { engine.voice = bestVoice }
                    .onFailure { engine.language = target }
            } else {
                engine.language = target
            }
        }

        // Slightly slower articulation and neutral pitch reduce the default robotic feel.
        engine.setSpeechRate(0.96f)
        engine.setPitch(0.98f)
    }
}
