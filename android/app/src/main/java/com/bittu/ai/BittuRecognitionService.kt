package com.bittu.ai

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Metadata-linked recognition endpoint required for a VoiceInteractionService
 * on older Android releases. BITTU's own UI uses the device's normal
 * SpeechRecognizer API; this endpoint does not capture or store audio.
 */
class BittuRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onStopListening(listener: Callback?) = Unit

    override fun onCancel(listener: Callback?) = Unit
}
