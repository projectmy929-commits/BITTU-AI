package com.bittu.ai

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebView
import android.webkit.WebSettings

class BittuDashboard(
    private val activity: Activity,
    private val statusView: TextView,
    private val conversationView: TextView,
    private val onSend: (String) -> Unit,
    private val onBhashaX: () -> Unit,
    private val onChooseImage: (String) -> Unit,
    private val onSearchPosters: (String) -> Unit,
    private val onListen: () -> Unit,
    private val onWakeWord: () -> Unit,
    private val onAssistantSetup: () -> Unit,
    private val onProfile: () -> Unit,
    private val onLocation: () -> Unit,
    private val onNotifications: () -> Unit,
    private val onDiagnostics: () -> Unit,
    private val onStopListening: () -> Unit,
    private val onStopSpeech: () -> Unit,
    private val onToggleMute: () -> Unit,
    private val onLogout: () -> Unit,
    private val onPrivacyPolicy: () -> Unit,
    private val onDeleteAccount: () -> Unit
) {
    private val blue = Color.rgb(58, 94, 255)
    private val cyan = Color.rgb(69, 231, 245)
    private val bg = Color.rgb(5, 8, 17)
    private val muted = Color.rgb(155, 166, 190)
    private lateinit var page: LinearLayout
    private lateinit var input: EditText
    private lateinit var pageBody: LinearLayout
    private var activeTab = 0
    private var activePage = "home"
    private var posterResultsJson = "[]"

    fun create(): View {
        page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(18), dp(22), dp(18), dp(12))
        }
        page.addView(header(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        page.addView(statusView.apply {
            text = "●  CHECKING BITTU SERVER..."
            textSize = 11f
            setTextColor(cyan)
            setPadding(dp(4), dp(12), 0, dp(8))
        })
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            clipToPadding = false
        }
        pageBody = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(14))
        }
        scroll.addView(pageBody)
        page.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        page.addView(bottomNav(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(62)))
        showTab(0)
        return page
    }

    private fun header(): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val ghost = ImageView(activity).apply {
            setImageResource(R.drawable.ic_bittu_ghost)
            contentDescription = "BITTU ghost mascot"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(ghost, lp(dp(42), dp(42)))
        val title = column().apply {
            addView(label("BITTU AI", 19f, Color.WHITE, true))
            addView(label("Your personal Android AI agent", 10f, muted))
        }
        row.addView(title, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) })
        row.addView(pill("●  PERSONAL", blue))
        return row
    }

    private fun bottomNav(): View {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(15, 20, 35), 24)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        listOf("⌂\nHome", "▤\nChat", "◉\nVoice", "⌘\nTools").forEachIndexed { index, title ->
            val item = TextView(activity).apply {
                text = title
                gravity = Gravity.CENTER
                textSize = 10f
                setTextColor(if (activeTab == index) Color.WHITE else muted)
                background = if (activeTab == index) rounded(blue, 20) else null
                setOnClickListener { showTab(index) }
            }
            bar.addView(item, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
        }
        return bar
    }

    private fun showTab(tab: Int) {
        activeTab = tab
        openPage(
            when (tab) {
                0 -> "home"
                1 -> "chat"
                2 -> "voice"
                else -> "tools"
            }
        )
    }

    /** Each workspace feature gets its own focused page; bottom navigation remains persistent. */
    private fun openPage(destination: String) {
        activePage = destination
        pageBody.removeAllViews()
        when (destination) {
            "home" -> homeScreen()
            "chat" -> chatScreen()
            "voice" -> voiceScreen()
            "tools" -> toolsScreen()
            "bhashax" -> bhashaXScreen()
            "creator" -> creatorStudioScreen()
            "search" -> searchScreen()
            "visual" -> visualStudioScreen()
            "assistant" -> assistantSetupScreen()
            "privacy" -> privacyScreen()
            else -> homeScreen()
        }
        if (page.childCount > 0) {
            page.removeViewAt(page.childCount - 1)
        }
        page.addView(bottomNav(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(62)))
    }

    private fun pageHeader(title: String, subtitle: String) {
        pageBody.addView(actionCard("←  HOME", View.OnClickListener { openPage("home") }),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply { bottomMargin = dp(12) })
        pageBody.addView(label(title, 23f, Color.WHITE, true))
        pageBody.addView(label(subtitle, 11f, muted).apply {
            setPadding(0, dp(2), 0, dp(12))
        })
    }

    private fun moduleCard(title: String, subtitle: String, action: () -> Unit): View =
        column().apply {
            background = roundedGradient(
                intArrayOf(Color.rgb(22, 39, 73), Color.rgb(14, 21, 39)), 20
            )
            setPadding(dp(15), dp(13), dp(15), dp(13))
            addView(label(title, 15f, Color.WHITE, true))
            addView(label(subtitle, 10f, muted).apply {
                setPadding(0, dp(3), 0, 0)
            })
            setOnClickListener { action() }
        }

    private fun homeScreen() {
        pageBody.addView(label("Hello, welcome back 👋", 22f, Color.WHITE, true))
        pageBody.addView(label("Aapka private personal AI agent taiyaar hai.", 12f, muted))
        val hero = column().apply {
            gravity = Gravity.CENTER
            background = roundedGradient(intArrayOf(Color.rgb(19, 37, 85), Color.rgb(12, 18, 39)), 26)
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        val character = ImageView(activity).apply {
            val bitmap = loadBittuHero()
            if (bitmap != null) {
                setImageBitmap(bitmap)
            } else {
                setImageResource(R.drawable.ic_bittu_ghost)
            }
            contentDescription = "BITTU 3D AI assistant with futuristic holographic controls"
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }
        hero.addView(character, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(286)))
        hero.addView(label("BITTU AI", 20f, Color.WHITE, true))
        hero.addView(label("Your 3D personal Android assistant", 11f, muted))
        hero.addView(pill("START A CHAT  →", blue).apply {
            setOnClickListener { showTab(1) }
        })
        pageBody.addView(hero, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
            topMargin = dp(18); bottomMargin = dp(18)
        })
        pageBody.addView(label("YOUR WORKSPACES", 11f, cyan, true).apply {
            setPadding(0, dp(12), 0, dp(7))
        })
        pageBody.addView(moduleCard(
            "📘  Bhasha-X · PDF Translator",
            "English PDF ko Hindi mein translate karein",
        ) { openPage("bhashax") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "✍  BITTU Creator Studio",
            "Writing, research, code review aur custom agents",
        ) { openPage("creator") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "⌕  Web Search",
            "SearXNG-powered search from the BITTU server",
        ) { openPage("search") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "🖼  Photo & Poster Studio",
            "Image understanding aur movie-poster gallery status",
        ) { openPage("visual") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "🎙  Voice Assistant",
            "Hindi, Hinglish aur English voice controls",
        ) { showTab(2) }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "⏻  Power Button Assistant",
            "BITTU ko Android ka default digital assistant set karein",
        ) { openPage("assistant") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "⌘  Command Center",
            "Phone actions, routines, memory aur app connections",
        ) { showTab(3) }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })
        pageBody.addView(moduleCard(
            "🛡  Privacy & Security",
            "Permissions, account safety aur data controls",
        ) { openPage("privacy") }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply {
            bottomMargin = dp(8)
        })

        pageBody.addView(label("QUICK ACTIONS", 11f, cyan, true).apply {
            setPadding(0, dp(14), 0, dp(4))
        })
        val actions = listOf(
            "✦  Ask Bittu" to { showTab(1) },
            "◉  Talk to Bittu" to onListen,
            "⌁  Hey Bittu · Wake word" to onWakeWord,
            "♙  Personal Agent & Privacy" to onProfile,
            "⌖  Location / Maps" to onLocation,
            "♧  Notifications" to onNotifications,
            "▦  Installed Apps · bolo 'Apps dikhao'" to { onSend("installed apps dikhao") },
            "🧪  BITTU Self Check" to onDiagnostics,
            "⏹  Stop listening" to onStopListening,
            "◼  Stop speaking" to onStopSpeech,
            "🔇  Mute / unmute voice" to onToggleMute,
            "↪  Sign out" to onLogout
        )
        actions.forEach { (name, action) ->
            pageBody.addView(actionCard(name, action), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply {
                topMargin = dp(7)
            })
        }
    }

    private fun chatScreen() {
        pageHeader("AI CHAT", "Aapke personal BITTU assistant ke saath private conversation.")
        pageBody.addView(label("AI CHAT", 12f, cyan, true))
        pageBody.addView(label("Talk naturally with Bittu", 22f, Color.WHITE, true))
        val chatCard = column().apply {
            background = rounded(Color.rgb(13, 18, 31), 22)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            // The same conversation view is reused when the user revisits the Chat tab.
            // Detach it from the previous card before adding it to this card.
            (conversationView.parent as? ViewGroup)?.removeView(conversationView)
            addView(conversationView.apply {
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        pageBody.addView(chatCard, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
            topMargin = dp(14); bottomMargin = dp(14)
        })
        input = EditText(activity).apply {
            hint = "Message Bittu..."
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 14f
            setSingleLine(false)
            background = rounded(Color.rgb(22, 29, 48), 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(input, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))
        pageBody.addView(actionCard("➤  SEND MESSAGE", View.OnClickListener {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                input.setText("")
                onSend(text)
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })
        pageBody.addView(actionCard("◉  Speak instead", onListen), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply {
            topMargin = dp(8)
        })
    }

    private fun voiceScreen() {
        pageBody.gravity = Gravity.CENTER_HORIZONTAL
        pageHeader("BITTU VOICE", "Tap to speak. Mic permission aur Android speech service zaroori hain.")
        pageBody.addView(label("BITTU VOICE", 11f, cyan, true))
        pageBody.addView(label("I'm listening", 24f, Color.WHITE, true))
        pageBody.addView(label("Tap the microphone and speak naturally", 11f, muted))
        pageBody.addView(OrbView(activity), lp(dp(210), dp(210)).apply {
            topMargin = dp(26); bottomMargin = dp(24)
        })
        pageBody.addView(pill("●  TAP TO SPEAK", blue).apply {
            textSize = 14f
            setPadding(dp(28), dp(16), dp(28), dp(16))
            setOnClickListener { onListen() }
        })
        pageBody.addView(label("Hindi · Hinglish · English", 11f, muted).apply {
            gravity = Gravity.CENTER
        })
        pageBody.addView(actionCard("Hey Bittu · Wake word", onWakeWord), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(actionCard("⏹  Stop listening", onStopListening), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(actionCard("◼  Stop speaking", onStopSpeech), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(actionCard("🔇  Mute / unmute voice", onToggleMute), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
            topMargin = dp(8)
        })
    }

    /**
     * Command Center: run existing Android-native commands before sending
     * general questions to the authenticated BITTU AI service.
     */
    private fun toolsScreen() {
        pageHeader("COMMAND CENTER", "Phone ke local actions aur personal tools ek jagah.")
        pageBody.addView(label("BITTU COMMAND CENTER", 12f, cyan, true))
        pageBody.addView(label("Command Mode", 24f, Color.WHITE, true))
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
            background = rounded(Color.rgb(22, 29, 48), 18)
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
            background = rounded(Color.rgb(22, 29, 48), 18)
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

    private fun bhashaXScreen() {
        pageHeader("BHASHA-X PDF TRANSLATOR", "PDF text extract, Hindi translation aur export.")
        pageBody.addView(moduleCard(
            "📘  Open Bhasha-X",
            "Browser mein translator khulega. OCR/translation mein third-party services use hoti hain.",
        ) { onBhashaX() }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(78)).apply {
            bottomMargin = dp(12)
        })
        pageBody.addView(label(
            "Privacy note: confidential, financial, medical ya personal PDF upload na karein. Is translator ka OCR/translation text external service ko bhej sakta hai.",
            12f, muted
        ))
    }

    private fun creatorStudioScreen() {
        pageHeader("BITTU CREATOR STUDIO", "Writing, research, code review aur custom-agent templates — ek focused workspace.")
        pageBody.addView(label("BUILD YOUR OWN AGENT", 11f, cyan, true))
        val description = EditText(activity).apply {
            hint = "Example: Hindi science tutor, website helper, writing assistant..."
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            minLines = 2
            maxLines = 4
            background = rounded(Color.rgb(22, 29, 48), 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(description, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(92)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(actionCard("＋  DESIGN MY AGENT", View.OnClickListener {
            val goal = description.text.toString().trim()
            if (goal.isBlank()) {
                Toast.makeText(activity, "Agent ka purpose likhein.", Toast.LENGTH_SHORT).show()
            } else {
                description.setText("")
                onSend("Mere liye ek original AI agent design karo jiska purpose hai: $goal. Iska role, instructions, capabilities, safety limits aur 5 test prompts do.")
                showTab(1)
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })

        pageBody.addView(label("SPECIALIST WORKSPACES", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(5))
        })
        val templates = listOf(
            "✍  Writing Assistant" to "Act as my writing assistant. Ask what I want to write, then help me prepare and improve a clear draft.",
            "⌨  Code Reviewer" to "Act as a careful code reviewer. Ask me to paste code, then review correctness, security, bugs and tests.",
            "⌕  Research Analyst" to "Act as a research analyst. Clarify my question, separate evidence from assumptions, and cite sources for current facts.",
            "📚  Study Partner" to "Act as my Hindi-friendly study partner. Explain the topic simply, show an example, then give a short practice exercise.",
            "🗒  Meeting Notes" to "Help me organize meeting notes I provide. Extract topics, decisions, open questions and action items.",
            "🧳  Travel Planner" to "Help me plan a safe, practical trip. Ask for destination and dates, then organize a realistic itinerary.",
            "🎬  Content Planner" to "Help me develop an original content idea, outline, caption and visual brief."
        )
        templates.forEach { (title, prompt) ->
            pageBody.addView(actionCard(title, View.OnClickListener {
                onSend(prompt)
                showTab(1)
            }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply {
                topMargin = dp(7)
            })
        }
        pageBody.addView(label(
            "Ye templates BITTU chat prompts hain; abhi persistent custom-agent runtime, remix/publish feed ya creator payouts integration nahi hai.",
            10f, muted
        ).apply { setPadding(0, dp(12), 0, 0) })
    }

    private fun searchScreen() {
        pageHeader("WEB SEARCH", "BITTU ke self-hosted SearXNG backend se web results maangein.")
        val queryInput = EditText(activity).apply {
            hint = "Kya search karna hai?"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 14f
            minLines = 2
            maxLines = 3
            background = rounded(Color.rgb(22, 29, 48), 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(queryInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(82)))
        pageBody.addView(actionCard("⌕  SEARCH THE WEB", View.OnClickListener {
            val query = queryInput.text.toString().trim()
            if (query.isBlank()) {
                Toast.makeText(activity, "Search query likhein.", Toast.LENGTH_SHORT).show()
            } else {
                queryInput.setText("")
                onSend("Search the web for $query")
                showTab(1)
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })
        pageBody.addView(label("QUICK SEARCHES", 11f, cyan, true).apply {
            setPadding(0, dp(18), 0, dp(4))
        })
        listOf(
            "Latest technology news" to "Search the web for latest technology news",
            "Learn a science topic" to "Search the web for beginner-friendly resources about science learning",
            "Official documentation" to "Search the web for official documentation about Android development"
        ).forEach { (title, prompt) ->
            pageBody.addView(actionCard(title, View.OnClickListener {
                onSend(prompt)
                showTab(1)
            }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })
        }
        pageBody.addView(label(
            "For image previews and movie posters, open Photo & Poster Studio from Home.",
            10f, muted
        ).apply { setPadding(0, dp(12), 0, 0) })
    }

    private fun visualStudioScreen() {
        pageHeader("PHOTO & POSTER STUDIO", "Choose a photo and ask BITTU to explain what is visible.")
        val questionInput = EditText(activity).apply {
            hint = "Example: Is photo mein kya dikh raha hai? Hindi mein samjhao."
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            minLines = 2
            maxLines = 3
            background = rounded(Color.rgb(22, 29, 48), 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(questionInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(82)))
        pageBody.addView(actionCard("🖼  CHOOSE PHOTO & ASK BITTU", View.OnClickListener {
            val question = questionInput.text.toString().trim()
                .ifBlank { "Is photo mein kya dikh raha hai? Simple Hindi mein samjhao." }
            onChooseImage(question)
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(9) })
        pageBody.addView(label(
            "Privacy: photo BITTU server se OpenRouter ke free vision route par analyze hogi. BITTU is API par image ko chat memory mein save nahi karta. Confidential documents, IDs, passwords ya private photos upload na karein.",
            11f, muted
        ).apply { setPadding(0, dp(12), 0, dp(18)) })

        pageBody.addView(label("MOVIE POSTER SEARCH", 11f, cyan, true).apply {
            setPadding(0, dp(16), 0, dp(5))
        })
        val movieInput = EditText(activity).apply {
            hint = "Movie title likhein — e.g. Interstellar"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            background = rounded(Color.rgb(22, 29, 48), 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pageBody.addView(movieInput, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))
        pageBody.addView(actionCard("🎞  SEARCH MOVIE POSTERS", View.OnClickListener {
            val title = movieInput.text.toString().trim()
            if (title.isBlank()) {
                Toast.makeText(activity, "Movie ka naam likhein.", Toast.LENGTH_SHORT).show()
            } else {
                onSearchPosters(title)
            }
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })
        pageBody.addView(label(
            "Poster gallery SearXNG image results par depend karti hai. Kuch movies ke liye image preview na milna possible hai.",
            10f, muted
        ).apply { setPadding(0, dp(8), 0, dp(10)) })
        renderPosterGallery()
    }

    fun showPosterResults(resultsJson: String) {
        posterResultsJson = resultsJson
        if (activePage == "visual") openPage("visual")
    }

    private fun renderPosterGallery() {
        val results = runCatching { org.json.JSONArray(posterResultsJson) }.getOrNull()
        if (results == null || results.length() == 0) {
            pageBody.addView(label("Abhi poster results nahi hain. Movie title search karein.", 11f, muted))
            return
        }
        val html = StringBuilder()
        html.append(
            "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; img-src https:; style-src 'unsafe-inline';\">" +
            "<style>body{margin:0;background:#080e1e;color:#fff;font-family:Arial,sans-serif}" +
            ".grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px;padding:4px}" +
            ".card{background:#121b30;border-radius:14px;overflow:hidden;padding:7px}" +
            "img{width:100%;height:210px;object-fit:contain;background:#0b1224;border-radius:8px}" +
            ".title{font-size:12px;line-height:1.4;padding:7px 2px;}</style></head><body><div class='grid'>"
        )
        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val rawImage = item.optString("thumbnail_url", item.optString("image_url", ""))
            val uri = runCatching { android.net.Uri.parse(rawImage) }.getOrNull() ?: continue
            if (uri.scheme != "https" || uri.host.isNullOrBlank()) continue
            val title = htmlEscape(item.optString("title", "Movie poster"))
            val image = htmlEscape(rawImage)
            html.append("<div class='card'><img loading='lazy' referrerpolicy='no-referrer' src='")
                .append(image)
                .append("' alt='Movie poster'><div class='title'>")
                .append(title)
                .append("</div></div>")
        }
        html.append("</div></body></html>")
        val webView = WebView(activity).apply {
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (android.os.Build.VERSION.SDK_INT >= 26) settings.safeBrowsingEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        pageBody.addView(webView, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(440)).apply {
            topMargin = dp(8)
        })
        webView.loadDataWithBaseURL(
            "https://bittu-ai.onrender.com/",
            html.toString(),
            "text/html",
            "UTF-8",
            null
        )
    }

    private fun htmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun assistantSetupScreen() {
        pageHeader("POWER BUTTON ASSISTANT", "Android settings se BITTU ko default digital assistant banayein.")
        pageBody.addView(label(
            "1. Neeche setup dabakar Android ka assistant selection kholein.\n2. BITTU AI select karein.\n3. Samsung Settings → Advanced features → Side button → Long press → Digital assistant set karein.\n4. Mic permission allow karke side button hold karke test karein.",
            12f, Color.WHITE
        ))
        pageBody.addView(actionCard("⏻  SET BITTU AS DEFAULT ASSISTANT", onAssistantSetup),
            lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(14) })
        pageBody.addView(label(
            "Note: Android/Samsung settings ke bina app khud power-button mapping force nahi kar sakta.",
            10f, muted
        ).apply { setPadding(0, dp(10), 0, 0) })
    }

    private fun privacyScreen() {
        pageHeader("PRIVACY & SECURITY", "Security controls server aur Android platform par enforce hote hain, CSS se nahi.")
        listOf(
            "✓ Supabase sign-in and bearer-token verification",
            "✓ User-scoped database Row Level Security",
            "✓ HTTPS for BITTU API traffic",
            "✓ Input and session validation",
            "✓ Server-side model/search credentials",
            "△ Current API rate limiter is process-local, not distributed",
            "△ External PDF translator sends OCR/translation text to third-party services"
        ).forEach { item ->
            pageBody.addView(actionCard(item, View.OnClickListener { }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = dp(7)
            })
        }
        pageBody.addView(label(
            "Never put API keys or Supabase service-role credentials in the APK. No app can be guaranteed unhackable; keep the backend updated and monitored.",
            10f, muted
        ).apply { setPadding(0, dp(12), 0, 0) })
    }

    private fun addPluginHub() {
        pageBody.addView(label("APP CONNECTIONS · PLUGIN HUB", 11f, cyan, true).apply {
            setPadding(0, dp(20), 0, dp(4))
        })
        pageBody.addView(label(
            "Connect karne par BITTU is phone par us app ko launch kar sakta hai. Yeh app ke private messages, email, files ya account data ko read nahi karta.",
            11f, muted
        ))
        val registry = BittuPluginRegistry(activity)
        val plugins = registry.availablePlugins().take(16)
        if (plugins.isEmpty()) {
            pageBody.addView(label("Koi launchable app nahi mili.", 12f, muted))
            return
        }
        plugins.forEach { plugin ->
            val connected = registry.isConnected(plugin)
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.rgb(18, 25, 42), 16)
                setPadding(dp(12), dp(8), dp(8), dp(8))
            }
            val details = column().apply {
                addView(label(plugin.name, 13f, Color.WHITE, true))
                addView(label(
                    if (connected) "CONNECTED ON THIS DEVICE" else "AVAILABLE · NOT CONNECTED",
                    9f, if (connected) cyan else muted
                ))
            }
            card.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            val connectButton = compactButton(if (connected) "OFF" else "CONNECT").apply {
                setOnClickListener {
                    if (registry.isConnected(plugin)) {
                        registry.disconnect(plugin)
                        Toast.makeText(activity, "${plugin.name} disconnected.", Toast.LENGTH_SHORT).show()
                    } else {
                        val ok = registry.connect(plugin)
                        Toast.makeText(
                            activity,
                            if (ok) "${plugin.name} connected on this device." else "App connect nahi ho paya.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    showTab(3)
                }
            }
            card.addView(connectButton, lp(dp(78), dp(38)))
            val openButton = compactButton("OPEN").apply {
                isEnabled = connected
                alpha = if (connected) 1f else .45f
                setOnClickListener {
                    if (registry.open(plugin)) {
                        Toast.makeText(activity, "${plugin.name} khol raha hoon.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(activity, "App launch nahi ho paya.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            card.addView(openButton, lp(dp(66), dp(38)).apply { leftMargin = dp(5) })
            pageBody.addView(card, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply {
                topMargin = dp(7)
            })
        }
        pageBody.addView(label(
            "Plugin access: open-app handoff only. Real Gmail, Calendar, Drive ya messaging account sync ke liye alag OAuth/API setup aur user consent chahiye.",
            10f, muted
        ).apply { setPadding(0, dp(9), 0, 0) })
    }

    private fun deviceStatusSummary(): String {
        val battery = runCatching {
            val manager = activity.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrDefault(-1)
        val connectivity = runCatching {
            val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            when {
                capabilities == null -> "Offline"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data connected"
                else -> "Internet route available"
            }
        }.getOrDefault("Network status unavailable")
        val batteryText = if (battery in 0..100) "Battery: $battery%" else "Battery: unavailable"
        return "$batteryText\n$connectivity"
    }

    private fun compactButton(text: String): TextView = TextView(activity).apply {
        this.text = text
        textSize = 9f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = rounded(blue, 12)
        setPadding(dp(5), dp(4), dp(5), dp(4))
    }

    /**
     * The generated hero artwork ships inside the APK as text-safe Base64 chunks.
     * It is decoded locally once per Home view and never requires a network request.
     */
    private fun loadBittuHero(): Bitmap? = runCatching {
        val encoded = (1..4).joinToString(separator = "") { part ->
            activity.assets.open("bittu_hero_%02d.txt".format(java.util.Locale.ROOT, part))
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText().trim() }
        }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    private fun actionCard(text: String, action: () -> Unit): View =
        actionCard(text, View.OnClickListener { action() })

    private fun actionCard(text: String, action: View.OnClickListener): View =
        TextView(activity).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(12), 0)
            background = rounded(Color.rgb(18, 25, 42), 17)
            setOnClickListener(action)
        }

    private fun pill(text: String, color: Int): TextView = TextView(activity).apply {
        this.text = text
        textSize = 10f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = rounded(color, 30)
        setPadding(dp(14), dp(9), dp(14), dp(9))
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun roundedGradient(colors: IntArray, radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, colors
    ).apply { cornerRadius = dp(radius).toFloat() }

    private fun lp(width: Int, height: Int) = LinearLayout.LayoutParams(width, height)
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private class OrbView(activity: Activity) : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = minOf(width, height) * .39f
            paint.shader = RadialGradient(cx, cy, radius * 1.35f,
                intArrayOf(Color.argb(130, 35, 92, 255), Color.argb(28, 22, 62, 210), Color.TRANSPARENT),
                floatArrayOf(0f, .65f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius * 1.35f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.2f
            paint.color = Color.rgb(63, 127, 255)
            canvas.drawOval(cx-radius, cy-radius*.82f, cx+radius, cy+radius*.82f, paint)
            paint.color = Color.rgb(69, 231, 245)
            paint.strokeWidth = 1.8f
            canvas.save()
            canvas.rotate(-32f, cx, cy)
            canvas.drawOval(cx-radius*.92f, cy-radius*.42f, cx+radius*.92f, cy+radius*.42f, paint)
            canvas.restore()
            paint.color = Color.rgb(104, 82, 255)
            canvas.save()
            canvas.rotate(32f, cx, cy)
            canvas.drawOval(cx-radius*.88f, cy-radius*.38f, cx+radius*.88f, cy+radius*.38f, paint)
            canvas.restore()
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, 2.8f, paint)
        }
    }
}
