package com.bittu.ai

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Home Studio provides local WhatsApp-flow drafting and on-demand AI employee
 * task composition. It does not claim live WhatsApp delivery or unattended
 * background execution until those provider integrations exist.
 */
internal class HomeStudioPage(
    private val activity: Activity,
    private val onRunWithBittu: (String) -> Unit
) {
    private val prefs by lazy {
        activity.getSharedPreferences("bittu_home_studio_v1", Context.MODE_PRIVATE)
    }
    private val screenBackground = BittuDesignSystem.Background
    private val panel = BittuDesignSystem.Surface
    private val inputBackground = BittuDesignSystem.Field
    private val accent = BittuDesignSystem.Accent
    private val cyan = BittuDesignSystem.AccentSoft
    private val muted = BittuDesignSystem.TextSecondary
    private val white = BittuDesignSystem.TextPrimary
    private lateinit var root: LinearLayout

    fun create(): View {
        root = column().apply { setBackgroundColor(screenBackground) }
        showLanding()
        return root
    }

    private fun showLanding() {
        root.removeAllViews()
        root.addView(title("✦ HOME STUDIO", 24f, white, true))
        root.addView(label(
            "Apne business ke bot flows aur AI team workflows yahin design karein.",
            12f, muted
        ), params(bottom = 14))
        root.addView(infoPanel(
            "HOME STUDIO · BETA",
            "Drafts phone par save hote hain. Live integrations tabhi chalengi jab unke official APIs connect honge."
        ), params(bottom = 14))
        root.addView(featureCard(
            "🤖  WHATSAPP BOT FLOW BUILDER",
            "Welcome message, menu, booking/prices options aur human handoff ka no-code flow banayein, preview karein aur save karein.",
            "OPEN BOT BUILDER",
            accent
        ) { showWhatsAppBuilder() }, params(bottom = 10))
        root.addView(featureCard(
            "🧠  AI EMPLOYEE STUDIO",
            "Research, content, data analysis aur workflow planning ke liye apna AI employee setup karein aur task BITTU se run karayein.",
            "OPEN EMPLOYEE STUDIO",
            BittuDesignSystem.AccentSoft
        ) { showEmployeeStudio() }, params(bottom = 14))
        root.addView(label("STUDIO CAPABILITIES", 11f, cyan, true), params(bottom = 6))
        listOf(
            "• WhatsApp customer journey ka flow draft",
            "• Greeting, menu, FAQs aur human handoff",
            "• Research, writing, data aur workflow task prompts",
            "• Local draft saving aur BITTU chat handoff"
        ).forEach { root.addView(label(it, 11f, muted), params(bottom = 5)) }
        root.addView(label(
            "Integration status: WhatsApp Business Cloud API abhi connected nahi hai. AI Employee abhi tap-to-run hai; automatic 24×7 background jobs, scheduled execution aur external account actions ke liye alag secure integrations chahiye.",
            10f, muted
        ), params(top = 12))
    }

    private fun showWhatsAppBuilder() {
        root.removeAllViews()
        backHeader("WHATSAPP BOT BUILDER", "No-code style flow designer · local draft")
        root.addView(infoPanel(
            "DRAFT MODE",
            "Flow ko design, preview aur save kar sakte hain. Is screen se WhatsApp par real message send nahi hota."
        ), params(bottom = 12))
        val business = editField("Business / Bot name", prefs.getString("wa_business", "") ?: "", true)
        val greeting = editField(
            "Welcome message",
            prefs.getString("wa_greeting", "Hi! Welcome. How can we help you today?") ?: "",
            false
        )
        val menu = editField(
            "Menu options · one option per line",
            prefs.getString("wa_menu", "Book an appointment\nSee prices\nTalk to us") ?: "",
            false
        )
        val handoff = editField(
            "Human handoff message",
            prefs.getString("wa_handoff", "I will connect you with a team member.") ?: "",
            false
        )
        addField(root, "1. BUSINESS NAME", business, 54)
        addField(root, "2. WELCOME MESSAGE", greeting, 92)
        addField(root, "3. CUSTOMER MENU", menu, 116)
        addField(root, "4. HUMAN HANDOFF", handoff, 82)
        val preview = label("Your flow preview yahan dikhega.", 12f, white)
        preview.setPadding(dp(14), dp(14), dp(14), dp(14))
        preview.background = rounded(panel, 18)
        root.addView(label("FLOW CANVAS PREVIEW", 11f, cyan, true), params(top = 14, bottom = 6))
        root.addView(preview, params(bottom = 10))
        addButton(root, "▣  PREVIEW FLOW") {
            preview.text = buildWhatsAppPreview(
                business.text.toString(), greeting.text.toString(),
                menu.text.toString(), handoff.text.toString()
            )
        }
        addButton(root, "💾  SAVE BOT DRAFT") {
            saveWhatsAppDraft(business, greeting, menu, handoff)
            Toast.makeText(activity, "WhatsApp bot draft phone par save ho gaya.", Toast.LENGTH_SHORT).show()
        }
        addButton(root, "✦  ASK BITTU TO IMPROVE THIS FLOW") {
            val prompt = buildWhatsAppPrompt(business, greeting, menu, handoff)
            if (prompt == null) {
                Toast.makeText(activity, "Business name aur menu options bharein.", Toast.LENGTH_SHORT).show()
            } else {
                saveWhatsAppDraft(business, greeting, menu, handoff)
                onRunWithBittu(prompt)
            }
        }
        root.addView(label(
            "Live WhatsApp connection ke liye Meta WhatsApp Business Platform, verified business setup, phone number registration, access token aur secure backend webhook chahiye. Credentials app mein paste na karein.",
            10f, muted
        ), params(top = 10))
    }

    private fun showEmployeeStudio() {
        root.removeAllViews()
        backHeader("AI EMPLOYEE STUDIO", "Create your on-demand AI teammate")
        root.addView(infoPanel(
            "ON-DEMAND MODE",
            "Employee profile save hoga. Run dabane par task BITTU ke selected AI model ko bheja jayega; abhi background mein 24×7 kaam nahi karta."
        ), params(bottom = 12))
        val role = editField(
            "Employee role · e.g. Research Analyst",
            prefs.getString("employee_role", "AI Business Assistant") ?: "",
            true
        )
        val objective = editField(
            "Main responsibility",
            prefs.getString("employee_objective", "Research, organize information and prepare useful drafts.") ?: "",
            false
        )
        val task = editField("Task likhein…", "", false)
        addField(root, "1. EMPLOYEE ROLE", role, 54)
        addField(root, "2. RESPONSIBILITY", objective, 90)
        root.addView(label("QUICK TASK TEMPLATES", 11f, cyan, true), params(top = 14, bottom = 6))
        val templates = listOf(
            "⌕  Research" to "Is task par research brief banao. Current facts ko web search se verify karo, reliable sources cite karo, aur unknowns clearly batao.",
            "✍  Create content" to "Is task ke liye original, clear aur audience-appropriate content draft karo. Unsupported claims mat jodo.",
            "📊  Analyze data" to "Diye gaye data ko carefully analyze karo. Calculations verify karo, missing values aur limitations batao.",
            "⚙  Plan automation" to "Is workflow ko steps, triggers, required integrations, permissions aur human approval points mein break karo. Abhi koi external action execute mat karo."
        )
        templates.forEach { pair ->
            addButton(root, pair.first) {
                task.setText(pair.second + "\n\nTask details: ")
                task.setSelection(task.text.length)
            }
        }
        addField(root, "3. TASK / INSTRUCTIONS", task, 126)
        addButton(root, "💾  SAVE EMPLOYEE PROFILE") {
            val roleText = role.text.toString().trim()
            val objectiveText = objective.text.toString().trim()
            if (roleText.isBlank() || objectiveText.isBlank()) {
                Toast.makeText(activity, "Role aur responsibility dono bharein.", Toast.LENGTH_SHORT).show()
            } else {
                prefs.edit()
                    .putString("employee_role", roleText)
                    .putString("employee_objective", objectiveText)
                    .apply()
                Toast.makeText(activity, "AI employee profile phone par save ho gaya.", Toast.LENGTH_SHORT).show()
            }
        }
        addButton(root, "▶  RUN AI EMPLOYEE TASK") {
            val roleText = role.text.toString().trim()
            val objectiveText = objective.text.toString().trim()
            val taskText = task.text.toString().trim()
            if (roleText.isBlank() || objectiveText.isBlank() || taskText.isBlank()) {
                Toast.makeText(activity, "Role, responsibility aur task bharein.", Toast.LENGTH_SHORT).show()
            } else {
                prefs.edit()
                    .putString("employee_role", roleText)
                    .putString("employee_objective", objectiveText)
                    .apply()
                onRunWithBittu(
                    "Act as my on-demand AI employee. Role: " + roleText +
                    ". Responsibility: " + objectiveText + ". Complete this task now: " + taskText +
                    ". Work carefully, state assumptions, verify calculations and current facts when relevant, " +
                    "cite sources for research, and ask before any external or irreversible action."
                )
            }
        }
        root.addView(label(
            "External automation (WhatsApp replies, Gmail/Calendar actions, scheduled jobs, CRM updates) abhi connected nahi hai. Pehle provider OAuth/API, minimum permissions, user approval aur secure server-side execution add karna hoga.",
            10f, muted
        ), params(top = 10))
    }

    private fun backHeader(titleText: String, subtitle: String) {
        addButton(root, "←  HOME STUDIO") { showLanding() }
        root.addView(title(titleText, 22f, white, true), params(top = 10, bottom = 2))
        root.addView(label(subtitle, 11f, muted), params(bottom = 12))
    }

    private fun saveWhatsAppDraft(
        business: EditText, greeting: EditText, menu: EditText, handoff: EditText
    ) {
        prefs.edit()
            .putString("wa_business", business.text.toString().trim())
            .putString("wa_greeting", greeting.text.toString().trim())
            .putString("wa_menu", menu.text.toString().trim())
            .putString("wa_handoff", handoff.text.toString().trim())
            .apply()
    }

    private fun buildWhatsAppPreview(
        business: String, greeting: String, menu: String, handoff: String
    ): String {
        val choices = menu.lines().map { it.trim() }.filter { it.isNotBlank() }
        return buildString {
            appendLine("TRIGGER  →  Customer sends “Hi”")
            appendLine()
            appendLine("WELCOME  →  " + greeting.ifBlank { "Welcome message not set." })
            appendLine()
            appendLine("MENU  →  " + business.ifBlank { "Your business" })
            if (choices.isEmpty()) {
                appendLine("  • No menu options added")
            } else {
                choices.forEachIndexed { index, choice ->
                    appendLine("  " + (index + 1) + ". " + choice)
                }
            }
            appendLine()
            appendLine("HANDOFF  →  " + handoff.ifBlank { "Human support message not set." })
            append("END  →  Wait for the customer's next reply")
        }
    }

    private fun buildWhatsAppPrompt(
        business: EditText, greeting: EditText, menu: EditText, handoff: EditText
    ): String? {
        val name = business.text.toString().trim()
        val greetingText = greeting.text.toString().trim()
        val menuText = menu.text.toString().trim()
        val handoffText = handoff.text.toString().trim()
        if (name.isBlank() || menuText.isBlank()) return null
        return "Design and improve a WhatsApp customer-support bot flow for this business. " +
            "Business: " + name + ". Welcome message: " + greetingText + ". Menu options: " + menuText +
            ". Human handoff: " + handoffText + ". Return a clear node-by-node flow, intents, expected user replies, " +
            "fallback handling, privacy notice, and test cases. Do not claim the bot is connected or send messages. " +
            "Also list the official WhatsApp Business Cloud API and webhook integration steps separately."
    }

    private fun addField(parent: LinearLayout, caption: String, field: EditText, heightDp: Int) {
        parent.addView(label(caption, 10f, cyan, true), params(top = 8, bottom = 5))
        parent.addView(field, params(height = heightDp, bottom = 4))
    }

    private fun editField(hintText: String, initial: String, singleLine: Boolean): EditText =
        EditText(activity).apply {
            hint = hintText
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 13f
            setText(initial)
            isSingleLine = singleLine
            if (!singleLine) {
                minLines = 2
                maxLines = 5
                gravity = Gravity.TOP or Gravity.START
            }
            background = rounded(inputBackground, 15)
            setPadding(dp(13), dp(11), dp(13), dp(11))
            minHeight = dp(48)
            contentDescription = hintText
        }

    private fun featureCard(
        heading: String, description: String, cta: String, color: Int, onClick: () -> Unit
    ): View = column().apply {
        background = BittuDesignSystem.elevatedPanel(activity, 20)
        setPadding(dp(15), dp(15), dp(15), dp(15))
        addView(label(heading, 15f, white, true), params(bottom = 7))
        addView(label(description, 11f, muted), params(bottom = 12))
        addView(title(cta + "  →", 11f, color, true))
        setOnClickListener { onClick() }
    }

    private fun infoPanel(heading: String, message: String): View = column().apply {
        background = rounded(BittuDesignSystem.SurfaceElevated, 16)
        setPadding(dp(13), dp(11), dp(13), dp(11))
        addView(label(heading, 10f, cyan, true), params(bottom = 4))
        addView(label(message, 10f, muted))
    }

    private fun addButton(parent: LinearLayout, text: String, onClick: () -> Unit) {
        val button = label(text, 12f, white, true).apply {
            gravity = Gravity.CENTER
            background = roundedGradient(intArrayOf(accent, BittuDesignSystem.Selection), 15)
            setPadding(dp(12), dp(14), dp(12), dp(14))
            minHeight = dp(48)
            setOnClickListener { onClick() }
        }
        parent.addView(button, params(height = 50, top = 7, bottom = 2))
    }

    private fun column(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }

    private fun title(text: String, size: Float, color: Int, bold: Boolean): TextView =
        label(text, size, color, bold)

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun params(
        height: Int = -2, top: Int = 0, bottom: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        if (height == -2) LinearLayout.LayoutParams.WRAP_CONTENT else dp(height)
    ).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun rounded(color: Int, radius: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun roundedGradient(colors: IntArray, radius: Int) =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, colors
        ).apply {
            cornerRadius = dp(radius).toFloat()
        }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt().coerceAtLeast(1)
}
