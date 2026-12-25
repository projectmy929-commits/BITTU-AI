package com.bittu.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * BITTU Nebula design system.
 * Every native workspace uses these shared tokens so layouts stay visually consistent.
 */
internal object BittuDesignSystem {
    val Background: Int = Color.rgb(7, 10, 24)          // #070A18
    val Surface: Int = Color.rgb(15, 21, 43)           // #0F152B
    val SurfaceElevated: Int = Color.rgb(26, 34, 66)    // #1A2242
    val Field: Int = Color.rgb(12, 19, 42)             // #0C132A
    val Accent: Int = Color.rgb(106, 91, 255)           // #6A5BFF
    val AccentDeep: Int = Color.rgb(76, 55, 205)        // #4C37CD
    val AccentSoft: Int = Color.rgb(65, 220, 238)       // #41DCEE
    val Violet: Int = Color.rgb(176, 92, 255)            // #B05CFF
    val TextPrimary: Int = Color.rgb(246, 248, 255)     // #F6F8FF
    val TextSecondary: Int = Color.rgb(166, 179, 213)  // #A6B3D5
    val Border: Int = Color.rgb(48, 61, 103)            // #303D67
    val Success: Int = Color.rgb(71, 207, 151)          // #47CF97
    val Warning: Int = Color.rgb(255, 190, 82)          // #FFBE52
    val Error: Int = Color.rgb(255, 101, 129)            // #FF6581
    val Selection: Int = Color.rgb(40, 37, 91)          // #28255B

    // Shared 4dp spacing scale and touch-friendly control metrics.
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
            intArrayOf(Accent, Violet)
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    fun softAccentPanel(context: Context, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(32, 53, 113), Color.rgb(48, 34, 96))
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), Border)
        }
}
