package com.bittu.ai

import android.widget.LinearLayout

/** Simplified More tab: important settings first; routine routing stays automatic in BITTU. */
internal fun BittuDashboard.renderMoreTab() {
    pageHeader("BITTU", "Zaroori settings sabse upar. Baaki kaam BITTU ko bolkar karwayein.")

    pageBody.addView(
        moduleCard("⚙  Main Settings", "Assistant, profile, permissions aur privacy", cyan) {
            openPage("settings")
        },
        lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(76)).apply { bottomMargin = dp(10) }
    )

    pageBody.addView(
        statePanel(
            "AUTOMATIC AI CONTROL",
            "Provider, model aur search routing BITTU zaroorat ke hisaab se khud choose karega. Manual model switching roz ke use ke liye hidden rakhi gayi hai.",
            cyan,
            "✦"
        ),
        lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply { bottomMargin = dp(12) }
    )

    pageBody.addView(sectionHeader("MORE FEATURES"), lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        bottomMargin = dp(7)
    })
    val sections = listOf(
        Triple("Semester Study Solver", "Question solve, explanation aur revision", "study"),
        Triple("Photo aur Poster", "Photo questions aur visual tools", "visual"),
        Triple("Writing aur Coding", "Drafts, ideas aur code help", "prompt_lab"),
        Triple("Phone ke tools", "Timer, torch aur supported phone actions", "tools"),
        Triple("BITTU Memory", "Saved notes dekhein ya delete karein", "memory"),
        Triple("BhashaX PDF", "PDF translate aur text samjhein", "bhashax")
    )
    sections.forEach { (title, subtitle, route) ->
        pageBody.addView(moduleCard(title, subtitle, blue) { openPage(route) },
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply { bottomMargin = dp(7) })
    }

    // Admin remains hidden unless the backend verifies the signed-in account.
    if (!currentUserId.isNullOrBlank()) {
        val verifiedAdminSlot = column()
        pageBody.addView(verifiedAdminSlot, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2))
        onCheckAdminStatus { isAdmin, _ ->
            pageBody.post {
                if (activePage == "more" && isAdmin == true && verifiedAdminSlot.childCount == 0) {
                    verifiedAdminSlot.addView(moduleCard(
                        "Admin Console",
                        "Server aur users ke administrative controls",
                        skullRed
                    ) { openPage("admin") },
                        lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply {
                            topMargin = dp(12)
                        })
                }
            }
        }
    }
}
