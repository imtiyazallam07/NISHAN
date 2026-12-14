package com.nishan.attendance.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NishanColors {
    val BgSurface = Color(0xFFF8F9FE)
    val CardWhite = Color(0xFFFFFFFF)
    val HeroMidnight = Color(0xFF1A174B)
    val HeroBorder = Color(0xFF2D296B)
    val PrimaryIndigo = Color(0xFF4038C7)
    val LavenderTint = Color(0xFFEAE8FC)
    val TextPrimary = Color(0xFF111827)
    val TextMuted = Color(0xFF64748B)
    val BorderLight = Color(0xFFE2E8F0)

    val GreenText = Color(0xFF047857)
    val GreenBg = Color(0xFFD1FAE5)
    val RedText = Color(0xFFDC2626)
    val RedButton = Color(0xFFC82333)
    val RedBg = Color(0xFFFEE2E2)
    val AmberText = Color(0xFF92400E)
    val AmberSolid = Color(0xFFE07A00)
    val AmberBg = Color(0xFFFEF3C7)
}

private val LightColors = lightColorScheme(
    primary = NishanColors.PrimaryIndigo,
    onPrimary = Color.White,
    primaryContainer = NishanColors.LavenderTint,
    onPrimaryContainer = NishanColors.PrimaryIndigo,
    background = NishanColors.BgSurface,
    onBackground = NishanColors.TextPrimary,
    surface = NishanColors.CardWhite,
    onSurface = NishanColors.TextPrimary,
    surfaceVariant = NishanColors.LavenderTint,
    onSurfaceVariant = NishanColors.TextMuted,
    outline = NishanColors.BorderLight
)

@Composable
fun NishanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
