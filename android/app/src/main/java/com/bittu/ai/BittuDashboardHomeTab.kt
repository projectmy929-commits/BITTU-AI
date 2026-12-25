package com.bittu.ai

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** Home tab UI, kept separate from dashboard navigation and page lifecycle. */
internal fun BittuDashboard.renderHomeTab() {
        pageBody.addView(label("Namaste 👋", 13f, cyan, true))
        pageBody.addView(label("Main BITTU hoon. Kya madad chahiye?", 22f, primaryText, true))
        pageBody.addView(label("Seedha apna sawaal likhein ya bolkar poochhein.", 12f, muted))

        val composer = column().apply {
            background = BittuDesignSystem.elevatedPanel(activity, 20)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val prompt = EditText(activity).apply {
            hint = "Yahan sawaal likhein…"
            setHintTextColor(muted)
            setTextColor(primaryText)
            textSize = 16f
            minLines = 2
            maxLines = 4
            background = rounded(fieldSurface, 15)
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
            topMargin = dp(18)
        })

        pageBody.addView(label("BOLKAR BAAT KAREIN", 11f, cyan, true).apply {
            setPadding(0, dp(20), 0, dp(7))
        })
        pageBody.addView(actionCard("🎙  BITTU se bolkar poochhein", View.OnClickListener {
            onLiveTalk()
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)))
        pageBody.addView(statePanel(
            "BITTU kaise chalayein?",
            "1. Likhein aur SEND dabayein — jawab text mein aayega.  2. Bolna ho to mic dabayein.  3. Photo ya PDF bhejne ke liye Camera, Gallery ya PDF chunein. Jawab sunne ke liye “जवाब सुनें” dabayein.",
            cyan,
            "✓"
        ), lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply { topMargin = dp(10) })

        pageBody.addView(label("POPULAR FEATURES", 11f, cyan, true).apply {
            setPadding(0, dp(20), 0, dp(7))
        })
        val features = listOf(
            Triple("PDF ka anuvaad", "Hindi aur English mein PDF samjhein", "bhashax"),
            Triple("Padhai aur quiz", "Notes, questions aur revision", "labs"),
            Triple("Internet par khojein", "Web research aur latest jaankari", "search")
        )
        features.forEach { (title, subtitle, route) ->
            pageBody.addView(moduleCard(title, subtitle, blue) { openPage(route) },
                lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(68)).apply { bottomMargin = dp(7) })
        }
        pageBody.addView(actionCard("Saare features aur settings dekhein  →", View.OnClickListener {
            openPage("more")
        }), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })
    
}
