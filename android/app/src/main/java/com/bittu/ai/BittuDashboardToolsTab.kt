package com.bittu.ai

import android.graphics.Color
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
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
        val commandNav = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val commandNavRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val navItems = listOf(
            "✦ AI Agents" to { openPage("creator") },
            "▦ All Features" to { openPage("labs") },
            "▣ Content" to { openPage("content_studio") },
            "♧ Prompts" to { openPage("prompt_library") },
            "◷ Scheduler" to { openPage("scheduler") },
            "Chat" to { openPage("chat") }
        )
        navItems.forEachIndexed { index, item ->
            commandNavRow.addView(pill(item.first, if (index == 0) blue else surface).apply {
                setOnClickListener { item.second() }
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, lp(-2, dp(42)).apply {
                rightMargin = dp(6)
            })
        }
        commandNav.addView(commandNavRow)
        pageBody.addView(commandNav, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
            bottomMargin = dp(12)
        })

        pageBody.addView(label("SPECIALIST AI TEAM", 11f, cyan, true).apply {
            setPadding(0, dp(4), 0, dp(8))
        })
        val specialistAgents = listOf(
            "Brand Strategist" to "brand-strategist",
            "Content Creator" to "content-creator",
            "Social Media Manager" to "social-media-manager",
            "E-commerce Optimizer" to "etsy-optimizer",
            "Email Marketing" to "email-marketing",
            "Visual Designer" to "visual-designer",
            "Analytics Assistant" to "analytics-assistant",
            "Launch Coordinator" to "launch-coordinator",
            "Community Manager" to "community-manager",
            "Course Creator" to "course-creator"
        )
        specialistAgents.chunked(2).forEach { pair ->
            val cardRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            pair.forEach { (agentName, templateId) ->
                val tile = moduleCard(agentName, "Tap to add this specialist agent", blue) {
                    addAgentTemplate(templateId)
                }
                cardRow.addView(tile, LinearLayout.LayoutParams(0, dp(105), 1f).apply {
                    setMargins(0, 0, dp(7), dp(7))
                })
            }
            pageBody.addView(cardRow, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2))
        }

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
                (activity as? MainActivity)?.saveSemanticMemory(note)
                onSend("yaad rakhna: $note")
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })

        pageBody.addView(actionCard("▤  ADD PDF / DOCX / PPTX / XLSX TO KNOWLEDGE", View.OnClickListener {
            val host = activity as? MainActivity
            if (host != null) host.chooseKnowledgeFile()
            else Toast.makeText(activity, "Knowledge file picker available nahi hai.", Toast.LENGTH_LONG).show()
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(label(
            "PDF, Word, PowerPoint, Excel, CSV aur text files se readable text extract hota hai. Original file store nahi hoti; extracted text Supabase mein rahega. Semantic embeddings external OpenRouter/NVIDIA free service se banti hain aur us provider ke terms ke mutabik process ho sakti hain. Passwords, private keys ya confidential documents upload na karein. Scanned PDFs ke liye pehle Bhasha-X OCR use karein.",
            10f, muted
        ))
        pageBody.addView(actionCard("▤  SHOW MY SAVED MEMORY", View.OnClickListener {
            onSend("meri memory dikhao")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })

        pageBody.addView(label("SEMANTIC MEMORY + KNOWLEDGE SEARCH", 11f, cyan, true).apply {
            setPadding(0, dp(16), 0, dp(6))
        })
        val memorySearchInput = EditText(activity).apply {
            hint = "Example: Pascal law, study preferences, saved notes..."
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            minLines = 2
            maxLines = 3
            background = rounded(BittuDesignSystem.Field, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(memorySearchInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            topMargin = dp(6)
        })
        pageBody.addView(actionCard("⌕  SEARCH SAVED MEMORY + KNOWLEDGE", View.OnClickListener {
            val query = memorySearchInput.text.toString().trim()
            if (query.length < 2) {
                Toast.makeText(activity, "Search ke liye apna sawaal likhein.", Toast.LENGTH_SHORT).show()
            } else {
                val host = activity as? MainActivity
                if (host != null) host.searchSemanticMemory(query)
                else Toast.makeText(activity, "Semantic search abhi available nahi hai.", Toast.LENGTH_LONG).show()
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(7) })
        pageBody.addView(label(
            "Yeh saved memories aur uploaded documents par hybrid vector + keyword search chalata hai. Free embedding endpoint unavailable ho to keyword search fallback hota hai.",
            10f, muted
        ))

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
