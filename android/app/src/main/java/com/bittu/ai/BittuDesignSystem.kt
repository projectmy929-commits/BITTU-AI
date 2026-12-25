package com.bittu.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * Shared native Android design tokens for all BITTU workspaces.
 * Keep palette, surfaces and spacing here so standalone workspaces match the dashboard.
 */
internal object BittuDesignSystem {
    // BITTU unified design system v2 — shared by every native workspace.
    // Indigo is the primary action color; cyan is reserved for highlights.
    val Background: Int = Color.rgb(10, 12, 22)       // #0A0C16
    val Surface: Int = Color.rgb(19, 23, 39)           // #131727
    val SurfaceElevated: Int = Color.rgb(27, 33, 54)   // #1B2136
    val Field: Int = Color.rgb(14, 19, 34)             // #0E1322
    val Accent: Int = Color.rgb(105, 125, 255)         // #697DFF
    val AccentSoft: Int = Color.rgb(89, 211, 222)      // #59D3DE
    val TextPrimary: Int = Color.rgb(245, 247, 255)    // #F5F7FF
    val TextSecondary: Int = Color.rgb(163, 173, 199)  // #A3ADC7
    val Border: Int = Color.rgb(48, 58, 87)            // #303A57
    val Success: Int = Color.rgb(72, 190, 145)
    val Warning: Int = Color.rgb(242, 184, 91)
    val Error: Int = Color.rgb(239, 103, 125)

    // Layout scale in dp: 4 / 8 / 12 / 16 / 20 / 24 / 32.
    val Space4 = 4
    val Space8 = 8
    val Space12 = 12
    val Space16 = 16
    val Space20 = 20
    val Space24 = 24
    val Space32 = 32
    val RadiusSmall = 12
    val RadiusMedium = 16
    val RadiusLarge = 22
    val RadiusPill = 999
    val ControlHeight = 48
    val TouchTarget = 48

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    fun panel(context: Context, radiusDp: Int = 18, outlined: Boolean = true): GradientDrawable =
        GradientDrawable().apply {
            setColor(Surface)
            cornerRadius = dp(context, radiusDp).toFloat()
            if (outlined) setStroke(dp(context, 1), Border)
        }

    fun elevatedPanel(context: Context, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(SurfaceElevated, Surface)
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), Border)
        }

    fun input(context: Context, radiusDp: Int = 15): GradientDrawable =
        GradientDrawable().apply {
            setColor(Field)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), Border)
        }

    fun accentPanel(context: Context, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Accent, Color.rgb(67, 83, 190))
        ).apply { cornerRadius = dp(context, radiusDp).toFloat() }
}
