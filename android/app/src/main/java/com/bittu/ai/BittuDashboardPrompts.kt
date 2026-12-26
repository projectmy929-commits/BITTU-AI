package com.bittu.ai

import android.app.AlertDialog
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private data class BittuSavedPrompt(
    val id: String,
    val name: String,
    val body: String,
    val updatedAt: Long
)

private object BittuPromptLibraryStore {
    private const val MAX_PROMPTS = 50
    private fun prefs(dashboard: BittuDashboard) =
        dashboard.activity.getSharedPreferences(
            "bittu_prompt_library_v1_" + (dashboard.currentUserId ?: "guest"),
            android.content.Context.MODE_PRIVATE
        )

    fun all(dashboard: BittuDashboard): List<BittuSavedPrompt> = runCatching {
        val raw = prefs(dashboard).getString("prompts", "[]") ?: "[]"
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("name").trim()
                val body = item.optString("body").trim()
                if (id.isNotBlank() && name.isNotBlank() && name.length <= 60 &&
                    body.isNotBlank() && body.length <= 4000
                ) add(BittuSavedPrompt(id, name, body, item.optLong("updatedAt", 0L)))
            }
        }.take(MAX_PROMPTS)
    }.getOrDefault(emptyList())

    fun save(dashboard: BittuDashboard, prompt: BittuSavedPrompt): Boolean {
        val current = all(dashboard).toMutableList()
        val index = current.indexOfFirst { it.id == prompt.id }
        if (index >= 0) current[index] = prompt else {
            if (current.size >= MAX_PROMPTS) return false
            current.add(0, prompt)
        }
        val array = JSONArray()
        current.forEach {
            array.put(JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("body", it.body)
                .put("updatedAt", it.updatedAt))
        }
        return prefs(dashboard).edit().putString("prompts", array.toString()).commit()
    }

    fun delete(dashboard: BittuDashboard, id: String): Boolean {
        val current = all(dashboard).filterNot { it.id == id }
        val array = JSONArray()
        current.forEach {
            array.put(JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("body", it.body)
                .put("updatedAt", it.updatedAt))
        }
        return prefs(dashboard).edit().putString("prompts", array.toString()).commit()
    }
}

internal fun BittuDashboard.renderPromptLibraryPage() {
    pageHeader("PROMPT LIBRARY", "Apne reusable prompts banao, save karo, edit karo aur BITTU chat mein use karo.")
    pageBody.addView(statePanel(
        "PRIVATE · THIS DEVICE",
        "Prompts app-private storage mein account ke hisaab se save hote hain. Selected prompt task ke saath BITTU ko bheja jata hai.",
        cyan,
        "♧"
    ), lp(-1, -2).apply { bottomMargin = dp(12) })

    val name = EditText(activity).apply {
        hint = "Prompt ka naam"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        maxLines = 1
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(13), dp(10), dp(13), dp(10))
    }
    val instructions = EditText(activity).apply {
        hint = "Reusable prompt instructions likhein…"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        minLines = 4
        maxLines = 8
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(13), dp(12), dp(13), dp(12))
    }
    val task = EditText(activity).apply {
        hint = "Task/topic (optional, Use dabane par saath bheja jayega)"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        minLines = 2
        maxLines = 4
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(13), dp(10), dp(13), dp(10))
    }
    pageBody.addView(label("PROMPT NAME", 10f, cyan, true))
    pageBody.addView(name, lp(-1, dp(48)).apply { topMargin = dp(5) })
    pageBody.addView(label("INSTRUCTIONS", 10f, cyan, true).apply { setPadding(0, dp(12), 0, dp(4)) })
    pageBody.addView(instructions, lp(-1, dp(150)))
    pageBody.addView(label("TASK TO APPLY THIS PROMPT TO", 10f, cyan, true).apply { setPadding(0, dp(12), 0, dp(4)) })
    pageBody.addView(task, lp(-1, dp(88)))

    val editingId = arrayOf<String?>(null)
    val list = column()
    lateinit var saveButton: TextView
    saveButton = actionCard("＋  SAVE PROMPT") {
        val cleanName = name.text.toString().trim()
        val cleanBody = instructions.text.toString().trim()
        if (cleanName.isBlank() || cleanBody.isBlank()) {
            Toast.makeText(activity, "Prompt ka naam aur instructions dono likhein.", Toast.LENGTH_SHORT).show()
            return@actionCard
        }
        val existing = BittuPromptLibraryStore.all(this).firstOrNull { it.id == editingId[0] }
        val prompt = BittuSavedPrompt(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = cleanName.take(60),
            body = cleanBody.take(4000),
            updatedAt = System.currentTimeMillis()
        )
        if (BittuPromptLibraryStore.save(this, prompt)) {
            Toast.makeText(activity, "Prompt save ho gaya.", Toast.LENGTH_SHORT).show()
            editingId[0] = null
            name.setText("")
            instructions.setText("")
            saveButton.text = "＋  SAVE PROMPT"
            renderSavedPromptList(this, list, name, instructions, task, editingId, saveButton)
        } else {
            Toast.makeText(activity, "Prompt limit 50 hai ya storage unavailable hai.", Toast.LENGTH_LONG).show()
        }
    } as TextView
    pageBody.addView(saveButton, lp(-1, dp(48)).apply { topMargin = dp(10); bottomMargin = dp(16) })

    pageBody.addView(label("QUICK START PROMPTS", 10f, cyan, true).apply { setPadding(0, dp(4), 0, dp(6)) })
    val starters = listOf(
        "Simple Hindi explainer" to "Is topic ko simple Hindi mein step-by-step samjhao. Zaroori textbook terms rakho, ek example do aur ant mein 3 short practice questions do.",
        "Social media caption" to "Is topic par original, clear aur audience-friendly social media caption likho. Sirf diye gaye facts use karo; missing details invent mat karo.",
        "Blog outline" to "Is subject par useful blog outline banao: clear title, audience, sections, key points aur conclusion. Unverified facts ko assumptions ke roop mein label karo.",
        "Professional email" to "Is purpose ke liye polite, concise professional email draft karo. Missing names, dates aur commitments ke liye placeholders use karo."
    )
    starters.forEach { (starterName, starterBody) ->
        pageBody.addView(actionCard("＋  $starterName") {
            name.setText(starterName)
            instructions.setText(starterBody)
            editingId[0] = null
            saveButton.text = "＋  SAVE PROMPT"
            Toast.makeText(activity, "Starter loaded. Save karne se pehle edit kar sakte hain.", Toast.LENGTH_SHORT).show()
        }, lp(-1, dp(42)).apply { bottomMargin = dp(6) })
    }

    pageBody.addView(label("MY SAVED PROMPTS", 11f, cyan, true).apply { setPadding(0, dp(18), 0, dp(7)) })
    pageBody.addView(list, lp(-1, -2))
    renderSavedPromptList(this, list, name, instructions, task, editingId, saveButton)
}

private fun renderSavedPromptList(
    dashboard: BittuDashboard,
    target: LinearLayout,
    name: EditText,
    instructions: EditText,
    task: EditText,
    editingId: Array<String?>,
    saveButton: TextView
) {
    target.removeAllViews()
    val prompts = BittuPromptLibraryStore.all(dashboard)
    if (prompts.isEmpty()) {
        target.addView(dashboard.statePanel("NO SAVED PROMPTS", "Upar se starter choose karo ya apna prompt save karo.", dashboard.muted, "◌"))
        return
    }
    prompts.forEach { prompt ->
        val card = dashboard.column().apply {
            background = dashboard.rounded(BittuDesignSystem.Surface, 14)
            setPadding(dashboard.dp(12), dashboard.dp(10), dashboard.dp(12), dashboard.dp(9))
            addView(dashboard.label(prompt.name, 13f, dashboard.primaryText, true))
            addView(dashboard.label(prompt.body.take(240), 10f, dashboard.muted))
        }
        card.addView(dashboard.actionCard("USE IN BITTU CHAT") {
            val userTask = task.text.toString().trim()
            val composed = if (userTask.isBlank()) prompt.body else prompt.body + "\n\nUser task/topic:\n" + userTask
            dashboard.openPage("chat")
            dashboard.onSend(composed)
        }, dashboard.lp(-1, dashboard.dp(38)).apply { topMargin = dashboard.dp(5) })
        card.addView(dashboard.actionCard("EDIT PROMPT") {
            editingId[0] = prompt.id
            name.setText(prompt.name)
            instructions.setText(prompt.body)
            saveButton.text = "✓  UPDATE PROMPT"
        }, dashboard.lp(-1, dashboard.dp(38)).apply { topMargin = dashboard.dp(5) })
        card.addView(dashboard.actionCard("DELETE PROMPT") {
            AlertDialog.Builder(dashboard.activity)
                .setTitle("Delete saved prompt?")
                .setMessage("This removes '${prompt.name}' from this device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ ->
                    BittuPromptLibraryStore.delete(dashboard, prompt.id)
                    if (editingId[0] == prompt.id) {
                        editingId[0] = null
                        name.setText("")
                        instructions.setText("")
                    }
                    renderSavedPromptList(dashboard, target, name, instructions, task, editingId, saveButton)
                }.show()
        }, dashboard.lp(-1, dashboard.dp(38)).apply { topMargin = dashboard.dp(5) })
        target.addView(card, dashboard.lp(-1, -2).apply { bottomMargin = dashboard.dp(8) })
    }
}
