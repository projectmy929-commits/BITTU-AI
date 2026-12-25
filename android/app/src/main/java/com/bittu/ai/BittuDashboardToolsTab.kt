package com.bittu.ai

import android.graphics.Color
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** tools tab renderer extracted from BittuDashboard. */
internal fun BittuDashboard.renderToolsTab() {
        pageHeader("COMMAND CENTER", "Phone ke local actions aur personal tools ek jagah.")
        pageBody.addView(statePanel(
            "ON-DEVICE COMMAND ROUTER",
            "Local phone actions are handled before cloud AI. Permissions and Android system confirmation remain under your control.",
            cyan,
            "⌘"
        ), lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply { bottomMargin = dp(10) })
        pageBody.addView(label("Command Mode", 24f, primaryText, true))
        pageBody.addView(label(
            "Hindi, Hinglish ya English mein command likhein. Phone actions local router se chalti hain.",
            12f, muted
        ))
        val commandInput = EditText(activity).apply {
            hint = "Example: WhatsApp kholo / torch chalu / 10 minute timer"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            minLines = 2
            maxLines = 3
            background = rounded(BittuDesignSystem.Field, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(commandInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(76)).apply {
            topMargin = dp(12)
        })
        pageBody.addView(actionCard("⌘  EXECUTE COMMAND", View.OnClickListener {
            val command = commandInput.text.toString().trim()
            if (command.isBlank()) {
                Toast.makeText(activity, "Pehle command likhein.", Toast.LENGTH_SHORT).show()
            } else {
                commandInput.setText("")
                onSend(command)
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })

        pageBody.addView(label("ONE-TAP COMMANDS", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        val commands = listOf(
            "▶  Open YouTube" to "youtube kholo",
            "✉  Open WhatsApp" to "whatsapp kholo",
            "🔦  Flashlight ON" to "torch chalu",
            "◼  Flashlight OFF" to "torch band",
            "⌁  Wi-Fi settings" to "wifi settings",
            "ᛒ  Bluetooth settings" to "bluetooth settings",
            "⏱  25-minute timer" to "set timer 25 minutes",
            "▦  Show installed apps" to "installed apps dikhao",
            "⌕  Search latest AI news" to "Search the web for latest AI news",
            "🧠  View saved memory" to "meri memory dikhao"
        )
        commands.forEach { (title, command) ->
            pageBody.addView(actionCard(title, View.OnClickListener { onSend(command) }),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })
        }

        pageBody.addView(label("STUDY TOOLS", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        pageBody.addView(actionCard("📘  Bhasha-X · PDF Translator", View.OnClickListener { openPage("bhashax") }),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(label(
            "Bhasha-X browser mein khulega. OCR aur translation ke waqt PDF text third-party services ko bheja ja sakta hai.",
            10f, muted
        ))

        pageBody.addView(label("SMART ROUTINES", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        pageBody.addView(label(
            "Routine start karne par BITTU sirf selected safe commands chalata hai. Timer aur alarm ko Clock app mein review karke confirm karein.",
            11f, muted
        ))
        pageBody.addView(actionCard("📚  STUDY SPRINT · volume down + 25-minute timer", View.OnClickListener {
            onSend("volume down")
            onSend("set timer 25 minutes")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(7) })
        pageBody.addView(actionCard("☕  QUICK BREAK · 5-minute timer", View.OnClickListener {
            onSend("set timer 5 minutes")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })

        pageBody.addView(label("PERSONAL MEMORY VAULT", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        val noteInput = EditText(activity).apply {
            hint = "Koi baat yaad rakhni hai..."
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            minLines = 2
            maxLines = 3
            background = rounded(BittuDesignSystem.Field, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(noteInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(actionCard("＋  SAVE TO MY MEMORY", View.OnClickListener {
            val note = noteInput.text.toString().trim()
            if (note.isBlank()) {
                Toast.makeText(activity, "Pehle note likhein.", Toast.LENGTH_SHORT).show()
            } else {
                noteInput.setText("")
                onSend("yaad rakhna: $note")
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })
        pageBody.addView(actionCard("▤  SHOW MY SAVED MEMORY", View.OnClickListener {
            onSend("meri memory dikhao")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })

        pageBody.addView(label("DEVICE STATUS", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        pageBody.addView(actionCard(deviceStatusSummary(), View.OnClickListener {
            Toast.makeText(activity, deviceStatusSummary(), Toast.LENGTH_LONG).show()
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)))

        pageBody.addView(label("ADVANCED AI WORKSPACES", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        pageBody.addView(actionCard("✦  OPEN AI FEATURE STUDIO", View.OnClickListener {
            openPage("labs")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(7) })

        pageBody.addView(label("ACCOUNT & PRIVACY", 11f, cyan, true).apply {
            setPadding(0, dp(20), 0, dp(4))
        })
        pageBody.addView(actionCard("🔒  READ BITTU PRIVACY POLICY", onPrivacyPolicy),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(actionCard("↪  SIGN OUT", onLogout),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(actionCard("⚠  DELETE MY BITTU ACCOUNT", onDeleteAccount),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(label(
            "Account deletion permanently removes your BITTU account and associated cloud chat, memory and request records.",
            10f, muted
        ))
        addPluginHub()
    
}
