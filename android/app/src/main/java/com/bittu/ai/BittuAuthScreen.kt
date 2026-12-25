package com.bittu.ai

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Native sign-in screen used before the authenticated assistant dashboard. */
class BittuAuthScreen(
    context: Context,
    private val onSignIn: (String, String) -> Unit,
    private val onSignUp: (String, String) -> Unit,
    private val onForgotPassword: (String) -> Unit,
    private val onOffline: () -> Unit
) {
    private val activityContext = context
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView
    private lateinit var signInButton: Button
    private lateinit var signUpButton: Button
    private lateinit var forgotPasswordButton: TextView
    private lateinit var passwordVisibilityToggle: TextView
    private lateinit var offlineButton: Button
    private var passwordVisible = false

    fun create(): View {
        val page = LinearLayout(activityContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
            setBackgroundColor(BittuDesignSystem.Background)
        }
        val scroll = ScrollView(activityContext).apply { isFillViewport = true }
        val content = LinearLayout(activityContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val brand = LinearLayout(activityContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(8))
            addView(ImageView(activityContext).apply {
                setImageResource(R.drawable.ic_bittu_logo)
                contentDescription = "BITTU AI mascot logo"
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, lp(dp(76), dp(76)))
            addView(TextView(activityContext).apply {
                text = "BITTU AI"
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(BittuDesignSystem.TextPrimary)
                gravity = Gravity.CENTER
            }, lp(-1, dp(42)))
        }
        content.addView(brand, lp(-1, dp(126)))
        content.addView(TextView(activityContext).apply {
            text = "Your personal Hindi + English assistant"
            textSize = 13f
            setTextColor(BittuDesignSystem.TextSecondary)
            gravity = Gravity.CENTER
        }, lp(-1, dp(32)))

        content.addView(TextView(activityContext).apply {
            text = "Sign in or create your account"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, lp(-1, dp(64)))

        email = EditText(activityContext).apply {
            hint = "Email address"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(BittuDesignSystem.TextSecondary)
            background = fieldBackground()
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        content.addView(email, lp(-1, dp(54)))

        password = EditText(activityContext).apply {
            hint = "Password (minimum 6 characters)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
            setSingleLine(true)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(BittuDesignSystem.TextSecondary)
            background = fieldBackground()
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        content.addView(password, lp(-1, dp(54)).apply { topMargin = dp(12) })

        passwordVisibilityToggle = TextView(activityContext).apply {
            text = "SHOW PASSWORD"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BittuDesignSystem.AccentSoft)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
            isClickable = true
            setOnClickListener {
                passwordVisible = !passwordVisible
                password.inputType = InputType.TYPE_CLASS_TEXT or
                    (if (passwordVisible) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_TEXT_VARIATION_PASSWORD)
                password.transformationMethod = if (passwordVisible) null
                    else PasswordTransformationMethod.getInstance()
                password.setSelection(password.text?.length ?: 0)
                text = if (passwordVisible) "HIDE PASSWORD" else "SHOW PASSWORD"
            }
        }
        content.addView(passwordVisibilityToggle, lp(-1, dp(28)))

        signInButton = Button(activityContext).apply {
            text = "SIGN IN"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = BittuDesignSystem.accentPanel(activityContext, 14)
            setOnClickListener { submit(onSignIn) }
        }
        content.addView(signInButton, lp(-1, dp(52)).apply { topMargin = dp(18) })

        forgotPasswordButton = TextView(activityContext).apply {
            text = "Forgot password?"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BittuDesignSystem.AccentSoft)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            isClickable = true
            setOnClickListener {
                val address = email.text.toString().trim()
                if (address.isBlank()) {
                    showMessage("Password reset ke liye pehle apna email enter karein.")
                } else {
                    onForgotPassword(address)
                }
            }
        }
        content.addView(forgotPasswordButton, lp(-1, dp(34)))

        signUpButton = Button(activityContext).apply {
            text = "CREATE ACCOUNT"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = buttonBackground(BittuDesignSystem.SurfaceElevated)
            setOnClickListener { submit(onSignUp) }
        }
        content.addView(signUpButton, lp(-1, dp(52)).apply { topMargin = dp(8) })

        status = TextView(activityContext).apply {
            text = "Your chats and saved memory are protected by your account."
            textSize = 12f
            setTextColor(BittuDesignSystem.TextSecondary)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(12), dp(4), dp(12))
        }
        content.addView(status, lp(-1, -2))

        offlineButton = Button(activityContext).apply {
            text = "Continue offline"
            isAllCaps = false
            setTextColor(BittuDesignSystem.TextSecondary)
            background = buttonBackground(BittuDesignSystem.Surface)
            setOnClickListener { onOffline() }
        }
        content.addView(offlineButton, lp(-1, dp(48)).apply { topMargin = dp(12) })

        content.addView(TextView(activityContext).apply {
            text = "Offline mode supports local commands only. Sign in is required for AI chat and cloud memory."
            textSize = 11f
            setTextColor(BittuDesignSystem.TextSecondary)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), 0)
        }, lp(-1, -2))

        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return page
    }

    fun setBusy(busy: Boolean) {
        if (!::signInButton.isInitialized) return
        signInButton.isEnabled = !busy
        signUpButton.isEnabled = !busy
        offlineButton.isEnabled = !busy
        forgotPasswordButton.isEnabled = !busy
        passwordVisibilityToggle.isEnabled = !busy
        signInButton.text = if (busy) "PLEASE WAIT…" else "SIGN IN"
        signUpButton.text = if (busy) "PLEASE WAIT…" else "CREATE ACCOUNT"
    }

    fun showMessage(message: String) {
        if (::status.isInitialized) status.text = message
    }

    private fun submit(action: (String, String) -> Unit) {
        val emailText = email.text.toString().trim()
        val passwordText = password.text.toString()
        if (emailText.isBlank() || passwordText.isBlank()) {
            showMessage("Email aur password dono enter karein.")
            return
        }
        action(emailText, passwordText)
    }

    private fun fieldBackground() = BittuDesignSystem.input(activityContext, 14)

    private fun buttonBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun lp(width: Int, height: Int) = LinearLayout.LayoutParams(width, height)
    private fun dp(value: Int): Int =
        (value * activityContext.resources.displayMetrics.density).toInt()
}
