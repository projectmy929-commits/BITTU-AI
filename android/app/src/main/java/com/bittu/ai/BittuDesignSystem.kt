package com.bittu.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * Shared native Android design tokens for all BITTU workspaces.
 * Keep palette, surfaces and spacing here so standalone workspaces match the dashboard.
 */
internal object BittuDesignSystem {
    val Background: Int = Color.rgb(9, 9, 13)        // #09090D
    val Surface: Int = Color.rgb(23, 23, 29)         // #17171D
    val SurfaceElevated: Int = Color.rgb(30, 30, 37)
    val Field: Int = Color.rgb(32, 32, 39)
    val Accent: Int = Color.rgb(181, 18, 42)         // #B5122A
    val AccentSoft: Int = Color.rgb(225, 117, 133)
    val TextPrimary: Int = Color.rgb(237, 237, 242) // #EDEDF2
    val TextSecondary: Int = Color.rgb(158, 158, 168)
    val Border: Int = Color.rgb(43, 43, 51)
    val Success: Int = Color.rgb(72, 160, 125)
    val Warning: Int = Color.rgb(206, 156, 72)
    val Error: Int = Color.rgb(211, 83, 96)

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
            intArrayOf(Accent, Color.rgb(93, 17, 34))
        ).apply { cornerRadius = dp(context, radiusDp).toFloat() }
}
