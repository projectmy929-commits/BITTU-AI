package com.bittu.ai

/**
 * Pure intent gate for system assistant entry. Kept independent of Activity state
 * so the cold-start and onNewIntent paths can share the same tested policy.
 */
internal object BittuAssistantIntentPolicy {
    const val ACTION_ASSIST = "android.intent.action.ASSIST"

    fun shouldStartListening(
        action: String?,
        startListeningExtra: Boolean,
        assistantInvocationExtra: Boolean
    ): Boolean {
        return startListeningExtra ||
            assistantInvocationExtra ||
            action == ACTION_ASSIST
    }
}
