package com.bittu.ai

import android.view.ViewGroup
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** chat tab renderer extracted from BittuDashboard. */
internal fun BittuDashboard.renderChatTab() {
        pageBody.addView(label("CHAT", 10f, cyan, true))
        pageBody.addView(label("Yahan apni baat likhein", 23f, primaryText, true))
        pageBody.addView(label("Likhein, ya mic dabakar bolkar poochhein.", 11f, muted))
        val modelRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        modelRow.addView(compactButton("☷  HISTORY").apply {
            setOnClickListener { onShowChatHistory() }
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(4) })
        modelRow.addView(compactButton("＋  NEW").apply {
            setOnClickListener { onStartNewChat() }
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        modelRow.addView(compactButton("AI MODEL  ⚙").apply {
            setOnClickListener { openPage("multi_ai") }
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(4) })
        pageBody.addView(modelRow, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply {
            topMargin = dp(9)
        })
        val chatCard = column().apply {
            background = rounded(surface, 20).apply { setStroke(dp(1), BittuDesignSystem.Border) }
            setPadding(dp(13), dp(12), dp(13), dp(12))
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
                // Keep long conversations readable on small phones. This nested
                // scroller must participate in scrolling instead of clipping text.
                isFillViewport = false
                isNestedScrollingEnabled = true
                isVerticalScrollBarEnabled = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(conversationView.apply {
                    maxLines = Int.MAX_VALUE
                    ellipsize = null
                    setTextColor(primaryText)
                    textSize = 14f
                    setLineSpacing(dp(4).toFloat(), 1.05f)
                    setPadding(dp(2), dp(4), dp(2), dp(4))
                })
            }, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(360)))
        }
        pageBody.addView(chatCard, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
            topMargin = dp(11); bottomMargin = dp(8)
        })
        val thinkingPanel = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BittuDesignSystem.elevatedPanel(activity, 16)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            visibility = if (thinking) View.VISIBLE else View.GONE
            val spinner = android.widget.ProgressBar(activity).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(cyan)
                contentDescription = "BITTU is generating a reply"
            }
            addView(spinner, lp(dp(24), dp(24)).apply { rightMargin = dp(12) })
            addView(column().apply {
                addView(label("BITTU सोच रहा है…", 12f, primaryText, true))
                addView(label("Aapke sawaal ka jawab tayyar ho raha hai.", 10f, muted))
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        thinkingIndicator = thinkingPanel
        pageBody.addView(thinkingPanel, lp(LinearLayout.LayoutParams.MATCH_PARENT, -2).apply {
            bottomMargin = dp(10)
        })
        input = EditText(activity).apply {
            hint = "Apna sawaal yahan likhein…"
            setHintTextColor(muted)
            setTextColor(primaryText)
            textSize = 14f
            minLines = 2
            maxLines = 4
            background = rounded(fieldSurface, 17)
            setPadding(dp(13), dp(12), dp(13), dp(12))
        }
        pageBody.addView(input, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(78)))
        pageBody.addView(attachmentActions(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
            topMargin = dp(7)
        })
        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(compactButton("🎙 बोलें").apply {
            contentDescription = "Mic dabakar bolkar sawaal poochhein; jawab awaaz mein milega"
            setOnClickListener { onListen() }
        }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(4) })
        actions.addView(compactButton("🔊 जवाब सुनें").apply {
            contentDescription = "Latest BITTU text reply ko awaaz mein sunein"
            setOnClickListener { onSpeakLastReply() }
        }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        actions.addView(pill("SEND  ↑", blue).apply {
            textSize = 12f
            setPadding(dp(17), dp(13), dp(17), dp(13))
            setOnClickListener {
                val message = input.text.toString().trim()
                if (message.isBlank()) {
                    Toast.makeText(activity, "Message likhein.", Toast.LENGTH_SHORT).show()
                } else {
                    input.setText("")
                    onSend(message)
                }
            }
        }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(4) })
        pageBody.addView(actions, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
            topMargin = dp(8)
        })
        pageBody.addView(label(
            "Photo ka jawab dene ke liye image AI service ko bheji jaati hai. Private photo ya ID na bhejein.",
            10f, muted
        ).apply { setPadding(dp(2), dp(7), dp(2), dp(10)) })
    
}
