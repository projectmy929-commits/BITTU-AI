package com.bittu.ai

import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Compact ChatGPT-style chat tab with an on-demand attachment menu. */
internal fun BittuDashboard.renderChatTab() {
    pageBody.addView(label("CHAT", 10f, cyan, true))
    pageBody.addView(label("BITTU AI", 21f, primaryText, true))

    val modelRow = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    modelRow.addView(compactButton("☷ HISTORY").apply {
        setOnClickListener { onShowChatHistory() }
    }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(4) })
    modelRow.addView(compactButton("＋ NEW CHAT").apply {
        setOnClickListener { onStartNewChat() }
    }, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
        leftMargin = dp(4); rightMargin = dp(4)
    })
    modelRow.addView(compactButton("MODEL ⚙").apply {
        setOnClickListener { openPage("multi_ai") }
    }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { leftMargin = dp(4) })
    pageBody.addView(modelRow, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply {
        topMargin = dp(5); bottomMargin = dp(8)
    })

    val chatCard = column().apply {
        background = rounded(surface, 20).apply {
            setStroke(dp(1), BittuDesignSystem.Border)
        }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        (conversationView.parent as? ViewGroup)?.removeView(conversationView)
        val transcript = android.text.SpannableString(conversationView.text.toString())
        Regex("(?m)^(BITTU:|YOU:|USER:)").findAll(transcript).forEach { match ->
            transcript.setSpan(
                android.text.style.ForegroundColorSpan(cyan),
                match.range.first, match.range.last + 1,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            transcript.setSpan(
                android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                match.range.first, match.range.last + 1,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        conversationView.text = transcript
        addView(ScrollView(activity).apply {
            isFillViewport = false
            isNestedScrollingEnabled = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(conversationView.apply {
                maxLines = Int.MAX_VALUE
                ellipsize = null
                setTextColor(primaryText)
                textSize = 15f
                setLineSpacing(dp(3).toFloat(), 1.04f)
                setPadding(dp(2), dp(4), dp(2), dp(4))
            })
        }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(330)))
    }
    pageBody.addView(chatCard, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        bottomMargin = dp(8)
    })

    val thinkingPanel = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = BittuDesignSystem.elevatedPanel(activity, 15)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        visibility = if (thinking) View.VISIBLE else View.GONE
        val spinner = android.widget.ProgressBar(activity).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(cyan)
            contentDescription = "BITTU is generating a reply"
        }
        addView(spinner, lp(dp(22), dp(22)).apply { rightMargin = dp(10) })
        addView(label("BITTU जवाब तैयार कर रहा है…", 11f, primaryText, true))
    }
    thinkingIndicator = thinkingPanel
    pageBody.addView(thinkingPanel, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        bottomMargin = dp(7)
    })

    val composer = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.BOTTOM or Gravity.CENTER_VERTICAL
    }
    val attach = pill("＋", surface).apply {
        textSize = 22f
        setPadding(dp(12), dp(10), dp(12), dp(10))
        contentDescription = "Attach photo, camera or PDF"
        setOnClickListener {
            val choices = arrayOf("📷  Camera", "▧  Gallery / Photos", "📄  PDF document")
            AlertDialog.Builder(activity)
                .setTitle("Attach to BITTU")
                .setItems(choices) { _, which ->
                    when (which) {
                        0 -> onCapturePhoto()
                        1 -> onPickGalleryPhoto()
                        2 -> onPickPdf()
                    }
                }
                .setNegativeButton("CANCEL", null)
                .show()
        }
    }
    composer.addView(attach, lp(dp(48), dp(48)).apply { rightMargin = dp(6) })

    input = EditText(activity).apply {
        hint = "Message BITTU…"
        setHintTextColor(muted)
        setTextColor(primaryText)
        textSize = 14f
        minLines = 1
        maxLines = 4
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(fieldSurface, 22)
        setPadding(dp(14), dp(11), dp(14), dp(11))
        contentDescription = "Message input"
    }
    composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f).apply {
        rightMargin = dp(6)
    })

    val mic = pill("🎙", surface).apply {
        textSize = 17f
        setPadding(dp(10), dp(12), dp(10), dp(12))
        contentDescription = "Speak to BITTU"
        setOnClickListener { onListen() }
    }
    composer.addView(mic, lp(dp(46), dp(46)).apply { rightMargin = dp(5) })

    val send = pill("↑", blue).apply {
        textSize = 21f
        setPadding(dp(13), dp(10), dp(13), dp(10))
        contentDescription = "Send message"
        setOnClickListener {
            val message = input.text.toString().trim()
            if (message.isBlank()) {
                Toast.makeText(activity, "Message likhein.", Toast.LENGTH_SHORT).show()
            } else {
                input.setText("")
                onSend(message)
            }
        }
    }
    composer.addView(send, lp(dp(48), dp(46)))

    pageBody.addView(composer, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
        topMargin = dp(5); bottomMargin = dp(5)
    })
    pageBody.addView(label(
        "＋ se Camera, Gallery ya PDF attach karein. Photo analysis ke liye image AI service ko bheji jaati hai; private photos, IDs ya passwords na bhejein.",
        10f, muted
    ).apply { setPadding(dp(3), dp(3), dp(3), dp(7)) })
}
