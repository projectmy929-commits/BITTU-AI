package com.bittu.ai

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Tiny Bot is the compact front door for BITTU.
 * It reuses the existing chat, voice and workspace handlers; it does not create
 * a second model, duplicate account, or bypass existing permissions.
 */
internal fun BittuDashboard.renderTinyBotTab() {
    pageBody.addView(label("TINY BOT", 23f, primaryText, true).apply {
        setPadding(0, dp(4), 0, dp(2))
    })
    pageBody.addView(label(
        "BITTU ke saare zaroori tools ek hi jagah.",
        12f,
        muted
    ).apply {
        setPadding(0, 0, 0, dp(12))
    })

    val composer = column().apply {
        background = BittuDesignSystem.elevatedPanel(activity, 18)
        setPadding(dp(13), dp(12), dp(13), dp(13))
        addView(label("ASK TINY BOT", 10f, cyan, true))
        addView(label(
            "Sawaal, phone command, study ya kaam — yahin likhein.",
            11f,
            muted
        ).apply {
            setPadding(0, dp(3), 0, dp(9))
        })
    }
    val prompt = EditText(activity).apply {
        hint = "Bittu, mere liye kya kar sakte ho?"
        setHintTextColor(muted)
        setTextColor(Color.WHITE)
        textSize = 14f
        minLines = 2
        maxLines = 4
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE
        background = BittuDesignSystem.input(activity, 14)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        contentDescription = "Tiny Bot ko message bhejein"
    }
    composer.addView(prompt, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(78)))
    composer.addView(attachmentActions(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
        topMargin = dp(7)
    })
    composer.addView(pill("BHEJO  ↑", blue).apply {
        textSize = 13f
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnClickListener {
            val message = prompt.text.toString().trim()
            if (message.isBlank()) {
                Toast.makeText(activity, "Pehle apna sawaal likhein.", Toast.LENGTH_SHORT).show()
            } else {
                prompt.setText("")
                openPage("chat")
                onSend(message)
            }
        }
    }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
        topMargin = dp(8)
    })
    pageBody.addView(composer, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        bottomMargin = dp(12)
    })

    val voiceRow = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    voiceRow.addView(moduleCard("Live Talk", "Bolkar BITTU se baat karein", cyan) {
        openPage("voice")
    }, LinearLayout.LayoutParams(0, dp(70), 1f).apply { rightMargin = dp(5) })
    voiceRow.addView(moduleCard("Phone Tools", "Torch, timer aur commands", blue) {
        openPage("tools")
    }, LinearLayout.LayoutParams(0, dp(70), 1f).apply { leftMargin = dp(5) })
    pageBody.addView(voiceRow, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(70)).apply {
        bottomMargin = dp(14)
    })

    fun addToolGroup(
        title: String,
        tools: List<Triple<String, String, String>>
    ) {
        pageBody.addView(label(title, 10f, cyan, true).apply {
            letterSpacing = .08f
            setPadding(0, dp(5), 0, dp(7))
        })
        tools.chunked(2).forEach { pair ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            pair.forEachIndexed { index, item ->
                val card = moduleCard(item.first, item.second, blue) {
                    openPage(item.third)
                }
                row.addView(
                    card,
                    LinearLayout.LayoutParams(0, dp(70), 1f).apply {
                        if (index == 0) rightMargin = dp(5) else leftMargin = dp(5)
                    }
                )
            }
            if (pair.size == 1) {
                row.addView(View(activity), LinearLayout.LayoutParams(0, dp(70), 1f).apply {
                    leftMargin = dp(5)
                })
            }
            pageBody.addView(row, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(70)).apply {
                bottomMargin = dp(7)
            })
        }
        pageBody.addView(View(activity), lp(1, dp(5)))
    }

    addToolGroup("AI AUR CREATION", listOf(
        Triple("AI Agents", "Apne specialist bots", "creator"),
        Triple("WhatsApp / AI Employee", "Bot aur task workspace", "home_studio"),
        Triple("Multi-AI", "Available model options", "multi_ai"),
        Triple("Content Studio", "Content aur documents", "content_studio"),
        Triple("Feature Studio", "Study aur AI utilities", "labs"),
        Triple("Prompt Library", "Saved prompts", "prompt_library"),
        Triple("BITTU Studio Web", "Web workspace", "platform")
    ))

    addToolGroup("STUDY AUR RESEARCH", listOf(
        Triple("Study Solver", "Question aur revision", "study"),
        Triple("Research", "Web search aur sources", "search"),
        Triple("BhashaX PDF", "PDF translate karein", "bhashax"),
        Triple("Photo Studio", "Photo aur poster tools", "visual")
    ))

    addToolGroup("PERSONAL AUR SETTINGS", listOf(
        Triple("Memory Vault", "Saved notes aur knowledge", "memory"),
        Triple("Scheduler", "Reminders aur tasks", "scheduler"),
        Triple("Assistant Setup", "Voice assistant controls", "assistant"),
        Triple("Main Settings", "Profile, permissions aur privacy", "settings"),
        Triple("More & App Connections", "Plugins aur account controls", "more")
    ))

    pageBody.addView(statePanel(
        "EK HI BITTU ACCOUNT",
        "Tiny Bot existing BITTU chat, memory, voice aur services use karta hai. Koi doosra bot account ya paid AI provider add nahi kiya gaya.",
        BittuDesignSystem.Success,
        "✓"
    ), lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        topMargin = dp(2)
    })
}
