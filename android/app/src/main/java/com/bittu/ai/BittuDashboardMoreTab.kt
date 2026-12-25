package com.bittu.ai

import android.widget.LinearLayout

/** more tab renderer extracted from BittuDashboard. */
internal fun BittuDashboard.renderMoreTab() {
        pageHeader("Aur features", "Kaam chunein. Har feature ka apna alag page hai.")
        val sections = listOf(
            Triple("Semester Study Solver", "Question solve, step-by-step explanation, notes aur revision", "study"),
            Triple("AI Model Settings", "BITTU ke available server model ko chunein", "multi_ai"),
            Triple("Photo aur Poster", "Tasveer se sawaal aur poster tools", "visual"),
            Triple("Writing aur Coding", "Likhein, ideas aur code par kaam karein", "prompt_lab"),
            Triple("Phone ke tools", "Timer, torch aur phone commands", "tools"),
            Triple("Voice settings", "Hey Bittu, bolna aur microphone controls", "voice"),
            Triple("My saved memory", "BITTU kya yaad rakhta hai dekhein aur delete karein", "memory"),
            Triple("BhashaX PDF", "PDF translate aur text samjhein", "bhashax"),
            Triple("Account aur Settings", "Profile, privacy aur permissions", "settings")
        )
        sections.forEach { (title, subtitle, route) ->
            pageBody.addView(moduleCard(title, subtitle, blue) { openPage(route) },
                lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(68)).apply { bottomMargin = dp(8) })
        }

        // Admin stays separate and is shown only after server-side role verification.
        if (!currentUserId.isNullOrBlank()) {
            val verifiedAdminSlot = column()
            pageBody.addView(verifiedAdminSlot, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2))
            onCheckAdminStatus { isAdmin, _ ->
                pageBody.post {
                    if (activePage == "more" && isAdmin == true && verifiedAdminSlot.childCount == 0) {
                        verifiedAdminSlot.addView(moduleCard(
                            "Admin Console",
                            "Admin ke liye server aur users ka control panel",
                            skullRed
                        ) { openPage("admin") },
                            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(68)).apply {
                                topMargin = dp(12)
                            })
                    }
                }
            }
        }
    
}
