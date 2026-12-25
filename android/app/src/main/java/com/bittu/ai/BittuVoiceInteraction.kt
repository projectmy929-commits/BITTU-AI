package com.bittu.ai

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/**
 * System entry point for BITTU when the user chooses it as the device assistant.
 * The service itself stays lightweight; the session launches the visible app UI.
 */
class BittuVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // Do not receive foreground-app text or screenshots for this assistant.
        setDisabledShowContext(
            VoiceInteractionSession.SHOW_WITH_ASSIST or
                VoiceInteractionSession.SHOW_WITH_SCREENSHOT
        )
    }
}

class BittuVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return BittuVoiceInteractionSession(this)
    }
}

private class BittuVoiceInteractionSession(
    private val hostContext: Context
) : VoiceInteractionSession(hostContext) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)

        val assistantIntent = Intent(hostContext, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            putExtra(MainActivity.EXTRA_START_LISTENING, true)
            putExtra(MainActivity.EXTRA_ASSISTANT_INVOCATION, true)
            addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }

        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14+ gives assistant activities a system-managed foreground surface.
            setUiEnabled(false)
            startAssistantActivity(assistantIntent, Bundle.EMPTY)
        } else {
            // Compatibility path for Android 10–13, where the assistant session
            // is already the system-initiated foreground interaction.
            assistantIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            hostContext.startActivity(assistantIntent)
            hide()
        }
    }
}
