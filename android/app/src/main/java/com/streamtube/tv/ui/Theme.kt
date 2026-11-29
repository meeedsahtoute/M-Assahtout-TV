package com.streamtube.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Official YouTube for TV (Cobalt) design tokens paired with M. ASSAHTOUT TV brand polish.
 */
object StColors {
    val Background = Color(0xFF0F0F0F)
    val Surface = Color(0xFF1A1A1A)
    val SurfaceElevated = Color(0xFF272727)
    val SurfaceFocus = Color(0xFF333333)
    val Hover = Color(0xFF3A3A3A)
    val Border = Color(0xFF2A2A2A)
    val Divider = Color(0xFF2A2A2A)
    val Chip = Color(0xFF272727)
    val ChipActiveBg = Color(0xFFF1F1F1)
    val ChipActiveFg = Color(0xFF0F0F0F)
    val FocusRing = Color(0xFFFFFFFF)
    val FocusPillBg = Color(0xFFF1F1F1)
    val FocusPillFg = Color(0xFF0F0F0F)
    val OsdButtonBg = Color(0xCC272727)
    val BadgeDark = Color(0xCC000000)
    val YouTubeRed = Color(0xFFFF0000)
    val TextPrimary = Color(0xFFF1F1F1)
    val TextSecondary = Color(0xFFAAAAAA)
    val TextMuted = Color(0xFF717171)
    val LinkBlue = Color(0xFF3EA6FF)
    val LiveRed = Color(0xFFFF0000)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFEF4444)
}

@Composable
fun StreamTubeTheme(
    accentHex: Long = 0xFF0000,
    content: @Composable () -> Unit
) {
    val accent = Color((0xFF000000L or (accentHex and 0xFFFFFFL)).toInt())
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = Color.White,
        secondary = StColors.FocusPillBg,
        onSecondary = StColors.FocusPillFg,
        background = StColors.Background,
        onBackground = StColors.TextPrimary,
        surface = StColors.Surface,
        onSurface = StColors.TextPrimary,
        surfaceVariant = StColors.SurfaceElevated,
        onSurfaceVariant = StColors.TextSecondary,
        border = StColors.Border
    )
    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
