package com.bittu.ai

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** Home tab UI with a unified mint workspace and direct feature shortcuts. */
internal fun BittuDashboard.renderHomeTab() {
    val hero = column().apply {
        background = BittuDesignSystem.mintPanel(activity, 22)
        setPadding(dp(17), dp(16), dp(17), dp(16))
        addView(label("BITTU AI  ·  PERSONAL WORKSPACE", 10f, BittuDesignSystem.MintMuted, true))
        addView(label("Namaste 👋", 25f, BittuDesignSystem.MintInk, true).apply {
            setPadding(0, dp(7), 0, dp(3))
        })
        addView(label(
            "Main BITTU hoon. Create karein, seekhein, research karein aur apne phone ke kaam ek jagah sambhalein.",
            12f, BittuDesignSystem.MintMuted
        ))
        addView(pill("✦  CREATE WITH AGENT  →", blue).apply {
            textSize = 12f
            setPadding(dp(17), dp(13), dp(17), dp(13))
            setOnClickListener { openPage("home_studio") }
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
            topMargin = dp(13)
        })
    }
    pageBody.addView(hero, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2))

    val composer = column().apply {
        background = BittuDesignSystem.elevatedPanel(activity, 20)
        setPadding(dp(14), dp(13), dp(14), dp(14))
        addView(label("ASK BITTU ANYTHING", 10f, cyan, true))
        addView(label("Likhein ya photo/PDF ke saath sawaal bhejein.", 11f, muted).apply {
            setPadding(0, dp(3), 0, dp(9))
        })
    }
    val prompt = EditText(activity).apply {
        hint = "Yahan apna sawaal likhein…"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 15f
        minLines = 2
        maxLines = 4
        background = BittuDesignSystem.input(activity, 15)
        setPadding(dp(13), dp(12), dp(13), dp(12))
        contentDescription = "Apna sawaal likhein"
        inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
    }
    composer.addView(prompt, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(82)))
    composer.addView(attachmentActions(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
        topMargin = dp(8)
    })
    composer.addView(pill("Bittu se poochhein  ↑", blue).apply {
        textSize = 14f
        setPadding(dp(18), dp(14), dp(18), dp(14))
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
    }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(9) })
    pageBody.addView(composer, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        topMargin = dp(13)
    })

    pageBody.addView(label("TALK TO BITTU", 10f, cyan, true).apply {
        setPadding(0, dp(17), 0, dp(7))
    })
    pageBody.addView(actionCard("🎙  START LIVE TALK", View.OnClickListener {
        onLiveTalk()
    }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))

    pageBody.addView(label("YOUR WORKSPACES", 10f, cyan, true).apply {
        setPadding(0, dp(18), 0, dp(8))
    })

    fun featureTile(
        icon: String,
        title: String,
        subtitle: String,
        route: String,
        highlighted: Boolean = false
    ): View = column().apply {
        background = if (highlighted) {
            BittuDesignSystem.mintPanel(activity, 18)
        } else {
            BittuDesignSystem.elevatedPanel(activity, 18)
        }
        setPadding(dp(12), dp(12), dp(11), dp(12))
        addView(label(icon, 22f,
            if (highlighted) BittuDesignSystem.MintMuted else cyan, true))
        addView(label(title, 13f,
            if (highlighted) BittuDesignSystem.MintInk else primaryText, true).apply {
            setPadding(0, dp(6), 0, dp(3))
        })
        addView(label(subtitle, 10f,
            if (highlighted) BittuDesignSystem.MintMuted else muted))
        minimumHeight = dp(112)
        isFocusable = true
        contentDescription = "$title. $subtitle"
        setOnClickListener { openPage(route) }
    }

    fun addTileRow(
        first: Triple<String, String, String>,
        second: Triple<String, String, String>,
        firstRoute: String,
        secondRoute: String,
        firstHighlight: Boolean = false
    ) {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        row.addView(
            featureTile(first.first, first.second, first.third, firstRoute, firstHighlight),
            LinearLayout.LayoutParams(0, dp(116), 1f).apply { rightMargin = dp(5) }
        )
        row.addView(
            featureTile(second.first, second.second, second.third, secondRoute),
            LinearLayout.LayoutParams(0, dp(116), 1f).apply { leftMargin = dp(5) }
        )
        pageBody.addView(row, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(116)).apply {
            bottomMargin = dp(9)
        })
    }

    addTileRow(
        Triple("✦", "Create with Agent", "AI teammates aur bot flows"),
        Triple("◈", "Multi-AI Hub", "BITTU model aur free options"),
        "home_studio", "multi_ai", true
    )
    addTileRow(
        Triple("文", "BhashaX PDF", "PDF translate aur samjhein"),
        Triple("📘", "Study Solver", "Step-by-step padhai"),
        "bhashax", "study"
    )
    addTileRow(
        Triple("⌕", "Research", "Web search aur sources"),
        Triple("▧", "Photo Studio", "Images aur poster tools"),
        "search", "visual"
    )
    addTileRow(
        Triple("⌘", "Phone Tools", "Timer, torch aur commands"),
        Triple("✎", "Writing & Code", "Drafts, ideas aur coding"),
        "tools", "prompt_lab"
    )
    addTileRow(
        Triple("✧", "Feature Studio", "AI workspaces explore karein"),
        Triple("🧠", "Memory Vault", "Apni saved notes dekhein"),
        "labs", "memory"
    )

    pageBody.addView(actionCard("⚙  MAIN SETTINGS & MORE", View.OnClickListener {
        openPage("more")
    }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
        topMargin = dp(4)
    })
}
