package com.bittu.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BittuAssistantIntentPolicyTest {
    @Test
    fun systemAssistActionStartsListening() {
        assertTrue(
            BittuAssistantIntentPolicy.shouldStartListening(
                BittuAssistantIntentPolicy.ACTION_ASSIST,
                startListeningExtra = false,
                assistantInvocationExtra = false
            )
        )
    }

    @Test
    fun explicitSessionExtraStartsListening() {
        assertTrue(
            BittuAssistantIntentPolicy.shouldStartListening(
                action = null,
                startListeningExtra = true,
                assistantInvocationExtra = false
            )
        )
    }

    @Test
    fun assistantFlagStartsListening() {
        assertTrue(
            BittuAssistantIntentPolicy.shouldStartListening(
                action = null,
                startListeningExtra = false,
                assistantInvocationExtra = true
            )
        )
    }

    @Test
    fun ordinaryLauncherIntentDoesNotStartMicrophone() {
        assertFalse(
            BittuAssistantIntentPolicy.shouldStartListening(
                action = "android.intent.action.MAIN",
                startListeningExtra = false,
                assistantInvocationExtra = false
            )
        )
    }
}
