package com.zager.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.zager.app.data.AccentPreset

@Composable
fun ZagerTheme(
    darkTheme: Boolean = true,
    accentPreset: AccentPreset = AccentPreset.CYAN,
    content: @Composable () -> Unit
) {
    val accent = Color(accentPreset.colorHex)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF071014),
            primaryContainer = accent.copy(alpha = 0.20f),
            onPrimaryContainer = accent,
            secondary = accent.copy(alpha = 0.85f),
            onSecondary = Color(0xFF071014),
            background = Color(0xFF0A0E16),
            onBackground = Color(0xFFF3F6FC),
            surface = Color(0xFF131A26),
            onSurface = Color(0xFFF3F6FC),
            surfaceVariant = Color(0xFF1C2536),
            onSurfaceVariant = Color(0xFF9AA8BE),
            outline = Color(0xFF2D3A52),
            error = Color(0xFFF87171),
            onError = Color(0xFF1F0909)
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color(0xFF071014),
            primaryContainer = accent.copy(alpha = 0.20f),
            onPrimaryContainer = Color(0xFF0F172A),
            secondary = accent,
            onSecondary = Color(0xFF071014),
            background = Color(0xFFF1F5FB),
            onBackground = Color(0xFF0F172A),
            surface = Color(0xFFFBFCFF),
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFE7EEF8),
            onSurfaceVariant = Color(0xFF52627A),
            outline = Color(0xFFCFD9E8),
            error = Color(0xFFDC2626),
            onError = Color.White
        )
    }

    MaterialTheme(colorScheme = colorScheme, content = content)
}
