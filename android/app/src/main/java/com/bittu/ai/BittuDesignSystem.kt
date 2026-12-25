package com.bittu.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * BITTU Mint Studio design system.
 * Shared palette and spacing tokens keep every native workspace consistent.
 */
internal object BittuDesignSystem {
    // Deep charcoal surfaces with restrained green accents, inspired by the supplied references.
    val Background: Int = Color.rgb(17, 23, 19)          // #111713
    val Surface: Int = Color.rgb(29, 37, 31)             // #1D251F
    val SurfaceElevated: Int = Color.rgb(39, 49, 41)     // #273129
    val Field: Int = Color.rgb(21, 29, 23)               // #151D17
    val Accent: Int = Color.rgb(67, 133, 87)             // #438557
    val AccentDeep: Int = Color.rgb(48, 105, 66)         // #306942
    val AccentSoft: Int = Color.rgb(185, 229, 197)       // #B9E5C5
    val Violet: Int = Color.rgb(105, 165, 119)            // green companion for legacy gradient surfaces
    val TextPrimary: Int = Color.rgb(245, 248, 244)      // #F5F8F4
    val TextSecondary: Int = Color.rgb(174, 190, 177)    // #AEBEB1
    val Border: Int = Color.rgb(58, 74, 61)               // #3A4A3D
    val Success: Int = Color.rgb(133, 211, 151)           // #85D397
    val Warning: Int = Color.rgb(255, 190, 82)
    val Error: Int = Color.rgb(255, 101, 129)
    val Selection: Int = Color.rgb(40, 59, 44)            // #283B2C

    // Light mint surface used for the main creation/featured cards.
    val MintSurface: Int = Color.rgb(199, 232, 205)       // #C7E8CD
    val MintSurfaceSoft: Int = Color.rgb(224, 242, 226)   // #E0F2E2
    val MintInk: Int = Color.rgb(24, 45, 29)              // #182D1D
    val MintMuted: Int = Color.rgb(60, 91, 65)            // #3C5B41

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

    fun mintPanel(context: Context, radiusDp: Int = 20): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(MintSurface, MintSurfaceSoft)
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), Color.rgb(215, 239, 219))
        }

    fun softAccentPanel(context: Context, radiusDp: Int = 18): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(42, 74, 50), Color.rgb(35, 58, 41))
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), Border)
        }
}
