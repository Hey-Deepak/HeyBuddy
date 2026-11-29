package com.heybuddy.base.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val colorScheme = darkColorScheme(
    primary = HeyColors.Amber,
    onPrimary = HeyColors.OnAmber,
    secondary = HeyColors.Teal,
    onSecondary = HeyColors.Background,
    tertiary = HeyColors.Blue,
    error = HeyColors.Red,
    background = HeyColors.Background,
    onBackground = HeyColors.Text,
    surface = HeyColors.Background,
    onSurface = HeyColors.Text,
    surfaceVariant = HeyColors.Card,
    onSurfaceVariant = HeyColors.TextMid,
    surfaceContainer = HeyColors.Card,
    surfaceContainerHigh = HeyColors.Card,
    surfaceContainerHighest = HeyColors.Card,
    outline = HeyColors.Border,
    outlineVariant = HeyColors.Border
)

// Mono for chrome (titles, labels, codes), the platform sans for sentences.
private val typography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = FontFamily.Monospace),
        labelLarge = labelLarge.copy(fontFamily = FontFamily.Monospace),
        labelMedium = labelMedium.copy(fontFamily = FontFamily.Monospace),
        labelSmall = labelSmall.copy(fontFamily = FontFamily.Monospace)
    )
}

val CodeTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 28.sp,
    letterSpacing = 2.sp
)

@Composable
fun HeyBuddyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
