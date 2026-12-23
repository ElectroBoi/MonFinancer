package com.monfinancer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

data class Extra(val warning: Color, val onWarningSoft: Color, val warningSoft: Color, val track: Color)

private val Light = lightColorScheme(
    primary = Color(0xFF1E6B52), onPrimary = Color.White, primaryContainer = Color(0xFFE3EFE9), onPrimaryContainer = Color(0xFF174F3D),
    secondary = Color(0xFF1E6B52), onSecondary = Color.White, secondaryContainer = Color(0xFFE3EFE9), onSecondaryContainer = Color(0xFF174F3D),
    background = Color(0xFFF4F5F1), onBackground = Color(0xFF15191E), surface = Color(0xFFF4F5F1), onSurface = Color(0xFF15191E),
    surfaceVariant = Color(0xFFEEF0EB), onSurfaceVariant = Color(0xFF565E66),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFEEF0EB),
    outline = Color(0xFF7B847C), outlineVariant = Color(0xFFDDE1DA), error = Color(0xFFA1271B), onError = Color.White
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8AD1B4), onPrimary = Color(0xFF00382A), primaryContainer = Color(0xFF1D4A3A), onPrimaryContainer = Color(0xFFC5EBDB),
    secondary = Color(0xFF8AD1B4), onSecondary = Color(0xFF00382A), secondaryContainer = Color(0xFF1D4A3A), onSecondaryContainer = Color(0xFFC5EBDB),
    background = Color(0xFF101412), onBackground = Color(0xFFE4E8E4), surface = Color(0xFF101412), onSurface = Color(0xFFE4E8E4),
    surfaceVariant = Color(0xFF29302C), onSurfaceVariant = Color(0xFFB3BCB5),
    surfaceContainerLowest = Color(0xFF1A201D), surfaceContainerLow = Color(0xFF1A201D), surfaceContainer = Color(0xFF1A201D),
    surfaceContainerHigh = Color(0xFF222925), surfaceContainerHighest = Color(0xFF29302C),
    outline = Color(0xFF8A948D), outlineVariant = Color(0xFF343C37), error = Color(0xFFFFB4A8), onError = Color(0xFF680A03)
)
private val LocalExtra = staticCompositionLocalOf { Extra(Color.Red, Color.Red, Color.White, Color.Gray) }

val extra: Extra @Composable get() = LocalExtra.current

@Composable
fun MonFinancerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val more = if (dark) Extra(Color(0xFFF2B66D), Color(0xFFF6D3A6), Color(0xFF3A2B17), Color(0xFF343C37))
    else Extra(Color(0xFFB45309), Color(0xFF5F3F14), Color(0xFFFDF1E3), Color(0xFFE4E8E1))
    CompositionLocalProvider(LocalExtra provides more) { MaterialTheme(if (dark) Dark else Light, content = content) }
}
