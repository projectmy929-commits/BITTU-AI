package com.bittu.ai

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.view.View
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal fun BittuDashboard.renderSchedulerPage() {
    pageHeader("BITTU SCHEDULER", "Local reminders ya scheduled BITTU AI tasks.")
    pageBody.addView(statePanel(
        "ON-DEVICE REMINDERS",
        "Reminder mode sirf notification deta hai. AI task mode scheduled time par network-aware JobScheduler ke through BITTU API ko prompt bhejta hai; internet aur valid sign-in chahiye. Android battery/network rules delivery ko delay kar sakte hain.",
        cyan,
        "◷"
    ), lp(-1, -2).apply { bottomMargin = dp(12) })

    val title = EditText(activity).apply {
        hint = "Reminder ka naam, jaise: Kal notes revise karna"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 14f
        maxLines = 2
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }
    pageBody.addView(label("REMINDER TITLE", 10f, cyan, true))
    pageBody.addView(title, lp(-1, dp(58)).apply { topMargin = dp(6); bottomMargin = dp(10) })

    pageBody.addView(label("TASK TYPE", 10f, cyan, true).apply {
        setPadding(0, dp(8), 0, dp(3))
    })
    val taskMode = Spinner(activity).apply {
        adapter = ArrayAdapter(
            activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Reminder only · notification", "Run BITTU AI task in background")
        )
        setSelection(0)
    }
    pageBody.addView(taskMode, lp(-1, dp(48)))

    val aiPrompt = EditText(activity).apply {
        hint = "Scheduled AI task: BITTU se kya karwana hai?\nExample: Is topic ke 5 revision questions taiyar karo."
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        minLines = 4
        maxLines = 7
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        visibility = View.GONE
    }
    pageBody.addView(aiPrompt, lp(-1, dp(126)).apply {
        topMargin = dp(6)
        bottomMargin = dp(8)
    })
    taskMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            aiPrompt.visibility = if (position == 1) View.VISIBLE else View.GONE
        }
        override fun onNothingSelected(parent: AdapterView<*>?) {
            aiPrompt.visibility = View.GONE
        }
    }
    pageBody.addView(label(
        "AI prompts phone par private storage mein save hote hain aur scheduled time par authenticated BITTU API ko bheje jaate hain. Ye WhatsApp send, payment ya doosre external actions khud se nahi karega.",
        10f, muted
    ).apply { setPadding(0, dp(4), 0, dp(8)) })

    val selected = Calendar.getInstance().apply {
        add(Calendar.HOUR_OF_DAY, 1)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val dateFormat = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())
    val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
    val dateButton = actionCard("DATE  ·  ${dateFormat.format(selected.time)}") {} as TextView
    val timeButton = actionCard("TIME  ·  ${timeFormat.format(selected.time)}") {} as TextView
    dateButton.setOnClickListener {
        DatePickerDialog(
            activity,
            { _, year, month, day ->
                selected.set(Calendar.YEAR, year)
                selected.set(Calendar.MONTH, month)
                selected.set(Calendar.DAY_OF_MONTH, day)
                dateButton.text = "DATE  ·  ${dateFormat.format(selected.time)}"
            },
            selected.get(Calendar.YEAR),
            selected.get(Calendar.MONTH),
            selected.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = System.currentTimeMillis() }.show()
    }
    timeButton.setOnClickListener {
        TimePickerDialog(
            activity,
            { _, hour, minute ->
                selected.set(Calendar.HOUR_OF_DAY, hour)
                selected.set(Calendar.MINUTE, minute)
                selected.set(Calendar.SECOND, 0)
                selected.set(Calendar.MILLISECOND, 0)
                timeButton.text = "TIME  ·  ${timeFormat.format(selected.time)}"
            },
            selected.get(Calendar.HOUR_OF_DAY),
            selected.get(Calendar.MINUTE),
            false
        ).show()
    }
    pageBody.addView(dateButton, lp(-1, dp(48)).apply { topMargin = dp(5) })
    pageBody.addView(timeButton, lp(-1, dp(48)).apply { topMargin = dp(7) })

    val repeat = Spinner(activity).apply {
        adapter = ArrayAdapter(
            activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Does not repeat", "Daily", "Weekly")
        )
        setSelection(0)
    }
    pageBody.addView(label("REPEAT", 10f, cyan, true).apply { setPadding(0, dp(12), 0, dp(2)) })
    pageBody.addView(repeat, lp(-1, dp(48)))

    val list = column()
    pageBody.addView(actionCard("＋  SAVE REMINDER", View.OnClickListener {
        val cleanTitle = title.text.toString().trim()
        if (cleanTitle.isBlank()) {
            Toast.makeText(activity, "Reminder ka naam likhein.", Toast.LENGTH_SHORT).show()
            return@OnClickListener
        }
        if (selected.timeInMillis <= System.currentTimeMillis()) {
            Toast.makeText(activity, "Future date aur time choose karein.", Toast.LENGTH_SHORT).show()
            return@OnClickListener
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4091)
            Toast.makeText(activity, "Notification permission allow karke Save Reminder dobara dabayein.", Toast.LENGTH_LONG).show()
            return@OnClickListener
        }
        val aiTaskPrompt = if (taskMode.selectedItemPosition == 1) aiPrompt.text.toString().trim() else null
        if (aiTaskPrompt != null && aiTaskPrompt.length < 3) {
            Toast.makeText(activity, "AI task ke liye prompt likhein.", Toast.LENGTH_SHORT).show()
            return@OnClickListener
        }
        if (aiTaskPrompt != null && currentUserId.isNullOrBlank()) {
            Toast.makeText(activity, "Background AI task ke liye BITTU mein sign in zaroori hai.", Toast.LENGTH_LONG).show()
            return@OnClickListener
        }
        val repeatDays = when (repeat.selectedItemPosition) { 1 -> 1; 2 -> 7; else -> 0 }
        val saved = BittuReminderScheduler.add(activity, cleanTitle, selected.timeInMillis, repeatDays, aiTaskPrompt)
        if (saved == null) {
            Toast.makeText(activity, "Reminder save nahi hua. Date/time check karein.", Toast.LENGTH_LONG).show()
        } else {
            title.setText("")
            aiPrompt.setText("")
            Toast.makeText(activity, if (aiTaskPrompt == null) "Reminder schedule ho gaya." else "Background AI task schedule ho gaya.", Toast.LENGTH_SHORT).show()
            renderReminderList(this, list)
        }
    }), lp(-1, dp(52)).apply { topMargin = dp(12); bottomMargin = dp(18) })

    pageBody.addView(label("SAVED REMINDERS", 11f, cyan, true).apply { setPadding(0, dp(10), 0, dp(7)) })
    pageBody.addView(list, lp(-1, -2))
    renderReminderList(this, list)
}

private fun renderReminderList(dashboard: BittuDashboard, target: LinearLayout) {
    target.removeAllViews()
    val reminders = BittuReminderScheduler.all(dashboard.activity).sortedBy { it.triggerAtMillis }
    if (reminders.isEmpty()) {
        target.addView(dashboard.statePanel(
            "NO REMINDERS YET",
            "Yahan aapke saved reminders dikhenge.",
            dashboard.muted,
            "◌"
        ))
        return
    }
    val dateFormat = SimpleDateFormat("dd MMM yyyy · hh:mm a", Locale.getDefault())
    reminders.forEach { reminder ->
        val item = dashboard.column().apply {
            background = dashboard.rounded(BittuDesignSystem.Surface, 14)
            setPadding(dashboard.dp(13), dashboard.dp(10), dashboard.dp(13), dashboard.dp(9))
            addView(dashboard.label(reminder.title, 13f, dashboard.primaryText, true))
            val repeatText = when (reminder.repeatEveryDays) { 1 -> "Daily"; 7 -> "Weekly"; else -> "Once" }
            val taskType = if (reminder.aiPrompt.isNullOrBlank()) "REMINDER" else "AI TASK"
            addView(dashboard.label(
                taskType + " · " + dateFormat.format(Date(reminder.triggerAtMillis)) + " · " + repeatText,
                10f,
                dashboard.muted
            ))
        }
        item.addView(dashboard.actionCard("CANCEL REMINDER") {
            BittuReminderScheduler.cancel(dashboard.activity, reminder.id)
            renderReminderList(dashboard, target)
        }, dashboard.lp(-1, dashboard.dp(38)).apply {
            topMargin = dashboard.dp(5)
        })
        target.addView(item, dashboard.lp(-1, -2).apply { bottomMargin = dashboard.dp(8) })
    }
}

internal fun BittuDashboard.renderContentStudioPage() {
    pageHeader("CONTENT STUDIO", "Captions, scripts, email drafts, product copy aur study outlines banayein.")
    pageBody.addView(statePanel(
        "AI DRAFT WORKSPACE",
        "BITTU tumhare diye hue facts se draft banayega. Missing prices, dates, reviews aur contact details placeholders rahenge.",
        cyan,
        "✎"
    ), lp(-1, -2).apply { bottomMargin = dp(12) })

    val types = listOf("Social media caption", "Short video script", "Blog outline", "Email draft", "Product description", "Study explainer", "Presentation outline")
    val type = Spinner(activity).apply {
        adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, types)
    }
    pageBody.addView(label("CONTENT TYPE", 10f, cyan, true))
    pageBody.addView(type, lp(-1, dp(48)))

    val audience = EditText(activity).apply {
        hint = "Audience (optional)"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(13), dp(10), dp(13), dp(10))
    }
    val brief = EditText(activity).apply {
        hint = "Topic, key points, facts, length aur requirements likhein…"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 13f
        minLines = 5
        maxLines = 8
        background = rounded(BittuDesignSystem.Field, 14)
        setPadding(dp(13), dp(12), dp(13), dp(12))
    }
    pageBody.addView(label("AUDIENCE", 10f, cyan, true).apply { setPadding(0, dp(12), 0, dp(3)) })
    pageBody.addView(audience, lp(-1, dp(50)))
    pageBody.addView(label("YOUR BRIEF", 10f, cyan, true).apply { setPadding(0, dp(12), 0, dp(3)) })
    pageBody.addView(brief, lp(-1, dp(150)))

    pageBody.addView(actionCard("✦  GENERATE CONTENT WITH BITTU", View.OnClickListener {
        val request = brief.text.toString().trim()
        if (request.isBlank()) {
            Toast.makeText(activity, "Pehle content brief likhein.", Toast.LENGTH_SHORT).show()
        } else {
            val prompt = "You are BITTU Content Studio. Create an original ${types[type.selectedItemPosition].lowercase(Locale.ROOT)}. Use only user-provided facts; never invent prices, contact details, reviews, dates or performance claims. Use [placeholders] for missing facts. Audience: ${audience.text.toString().trim().ifBlank { "Not specified" }}. Tone: clear and helpful. User brief:\n${request}"
            openPage("chat")
            onSend(prompt)
        }
    }), lp(-1, dp(54)).apply { topMargin = dp(12) })

    pageBody.addView(label(
        "Draft chat mein khulega. Use share karne se pehle facts review karein.",
        10f,
        muted
    ).apply { setPadding(0, dp(10), 0, dp(8)) })
}
