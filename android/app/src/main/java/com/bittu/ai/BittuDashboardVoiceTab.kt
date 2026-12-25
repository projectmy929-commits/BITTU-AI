package com.bittu.ai

import android.view.Gravity

import android.widget.LinearLayout

/** voice tab renderer extracted from BittuDashboard. */
internal fun BittuDashboard.renderVoiceTab() {
        pageHeader("Live Talk", "BITTU se bina type kiye baat karein.")
        pageBody.gravity = Gravity.CENTER_HORIZONTAL
        val voicePanel = column().apply {
            gravity = Gravity.CENTER
            background = rounded(surface, 24).apply { setStroke(dp(1), BittuDesignSystem.Border) }
            setPadding(dp(16), dp(20), dp(16), dp(20))
        }
        voicePanel.addView(label("READY TO LISTEN", 10f, cyan, true))
        voicePanel.addView(BittuDashboard.OrbView(activity), lp(dp(184), dp(184)).apply {
            topMargin = dp(12); bottomMargin = dp(12)
        })
        voicePanel.addView(label("Tap to start speaking", 19f, primaryText, true))
        voicePanel.addView(label("Microphone starts only after you choose a voice action.", 11f, muted))
        voicePanel.addView(pill("◉  START LIVE TALK", blue).apply {
            textSize = 13f
            setPadding(dp(24), dp(15), dp(24), dp(15))
            setOnClickListener { onLiveTalk() }
        })
        pageBody.addView(voicePanel, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
            topMargin = dp(10)
        })
        pageBody.addView(actionCard("🎙  TAP-TO-SPEAK · ONE QUESTION", onListen),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(10) })
        pageBody.addView(label("VOICE CONTROLS", 10f, cyan, true).apply {
            setPadding(0, dp(21), 0, dp(7))
        })
        pageBody.addView(actionCard("Hey Bittu · Wake word", onWakeWord),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(7) })
        pageBody.addView(actionCard("⏹  Stop listening", onStopListening),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(7) })
        pageBody.addView(actionCard("◼  Stop speaking", onStopSpeech),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { bottomMargin = dp(7) })
        pageBody.addView(actionCard("🔇  Mute / unmute voice", onToggleMute),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        pageBody.addView(label(
            "Hey Bittu starts only after you enable it and grant microphone + notification permission. It can resume when you reopen BITTU; the visible notification stays available. Tap Stop or say 'Bittu band' to turn it off.",
            10f, muted
        ).apply { setPadding(0, dp(12), 0, dp(8)) })
    
}
