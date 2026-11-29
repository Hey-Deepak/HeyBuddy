package com.heybuddy.base.ui.theme

import androidx.compose.ui.graphics.Color

// "Terminal Warmth". Every colour means one thing: teal = done/live, amber = in progress or waiting
// for the user, red = failed (always shown with its fix), dim = not yet.
object HeyColors {
    val Background = Color(0xFF080A10)
    val Card = Color(0xFF0E1018)
    val Border = Color(0xFF1A1D2E)
    val Input = Color(0xFF0A0C15)

    val Text = Color(0xFFE8E6DF)
    val TextMid = Color(0xFF9CA3AF)
    val TextDim = Color(0xFF6B7280)

    val Amber = Color(0xFFF5A623)
    val Teal = Color(0xFF00D4B4)
    val Red = Color(0xFFFF4D6A)
    val Blue = Color(0xFF3B82F6)

    val AmberTint = Color(0xFF1C1200)
    val TealTint = Color(0xFF001512)
    val RedTint = Color(0xFF1A0008)

    // The terminal page uses the same two values.
    val TerminalBackground = Color(0xFF080A10)
    val OnAmber = Color(0xFF14100A)
}
