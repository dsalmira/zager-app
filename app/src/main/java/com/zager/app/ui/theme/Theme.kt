package com.zager.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.zager.app.R
import com.zager.app.data.AccentPreset
import com.zager.app.data.ZagerThemeMode

val BeVietnamProFamily = FontFamily(
    Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_bold, FontWeight.Bold)
)

val ZagerTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = BeVietnamProFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Immutable
data class ZagerColors(
    val themeMode: ZagerThemeMode,
    val isDark: Boolean,
    val accent: Color,
    val accentEnd: Color,
    val accentText: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassSurfaceAlt: Color,
    val pillNav: Color,
    val glassBorder: Color,
    val glassBorderStrong: Color,
    val bubbleOther: Color,
    val bubbleOtherBorder: Color,
    val subtleText: Color,
    val online: Color,
    val warning: Color,
    val danger: Color
) {
    val accentBrush: Brush
        get() = Brush.linearGradient(listOf(accent, accentEnd))

    val backdropBrush: Brush
        get() = Brush.verticalGradient(listOf(bgTop, bgMid, bgBottom))
}

private fun buildZagerColors(mode: ZagerThemeMode, preset: AccentPreset): ZagerColors {
    val accent = Color(preset.colorHex)
    val accentEnd = Color(preset.gradientEndHex)
    val lightText = Color(preset.lightTextHex)
    val onAccent = Color(0xFF061318)
    return when (mode) {
        ZagerThemeMode.DARK_NAVY -> ZagerColors(
            themeMode = mode,
            isDark = true,
            accent = accent,
            accentEnd = accentEnd,
            accentText = accent,
            accentSoft = accent.copy(alpha = 0.16f),
            onAccent = onAccent,
            bgTop = accent.copy(alpha = 0.11f),
            bgMid = Color(0xFF080C14),
            bgBottom = Color(0xFF0D1124),
            glassSurface = Color(0xFF121926).copy(alpha = 0.86f),
            glassSurfaceStrong = Color(0xFF141C2B).copy(alpha = 0.96f),
            glassSurfaceAlt = Color(0xFF1C2739).copy(alpha = 0.78f),
            pillNav = Color(0xFF0E141F).copy(alpha = 0.92f),
            glassBorder = Color.White.copy(alpha = 0.10f),
            glassBorderStrong = Color.White.copy(alpha = 0.18f),
            bubbleOther = Color(0xFF192232),
            bubbleOtherBorder = Color.White.copy(alpha = 0.08f),
            subtleText = Color(0xFF64748B),
            online = Color(0xFF34D399),
            warning = Color(0xFFFBBF24),
            danger = Color(0xFFF87171)
        )
        ZagerThemeMode.OLED_BLACK -> ZagerColors(
            themeMode = mode,
            isDark = true,
            accent = accent,
            accentEnd = accentEnd,
            accentText = accent,
            accentSoft = accent.copy(alpha = 0.16f),
            onAccent = onAccent,
            bgTop = accent.copy(alpha = 0.06f),
            bgMid = Color(0xFF000000),
            bgBottom = Color(0xFF000000),
            glassSurface = Color(0xFF101216).copy(alpha = 0.92f),
            glassSurfaceStrong = Color(0xFF12141A).copy(alpha = 0.98f),
            glassSurfaceAlt = Color(0xFF1A1E26).copy(alpha = 0.88f),
            pillNav = Color(0xFF0C0E12).copy(alpha = 0.96f),
            glassBorder = Color.White.copy(alpha = 0.12f),
            glassBorderStrong = Color.White.copy(alpha = 0.20f),
            bubbleOther = Color(0xFF161920),
            bubbleOtherBorder = Color.White.copy(alpha = 0.10f),
            subtleText = Color(0xFF6B7280),
            online = Color(0xFF34D399),
            warning = Color(0xFFFBBF24),
            danger = Color(0xFFFB7185)
        )
        ZagerThemeMode.LIGHT -> ZagerColors(
            themeMode = mode,
            isDark = false,
            accent = accent,
            accentEnd = accentEnd,
            accentText = lightText,
            accentSoft = accent.copy(alpha = 0.15f),
            onAccent = onAccent,
            bgTop = accent.copy(alpha = 0.11f),
            bgMid = Color(0xFFF2F6FC),
            bgBottom = Color(0xFFEAF0FA),
            glassSurface = Color.White.copy(alpha = 0.90f),
            glassSurfaceStrong = Color.White.copy(alpha = 0.97f),
            glassSurfaceAlt = Color(0xFFE5EDF8).copy(alpha = 0.86f),
            pillNav = Color.White.copy(alpha = 0.95f),
            glassBorder = Color(0xFF0F172A).copy(alpha = 0.09f),
            glassBorderStrong = Color(0xFF0F172A).copy(alpha = 0.15f),
            bubbleOther = Color.White,
            bubbleOtherBorder = Color(0xFF0F172A).copy(alpha = 0.08f),
            subtleText = Color(0xFF64748B),
            online = Color(0xFF059669),
            warning = Color(0xFFD97706),
            danger = Color(0xFFDC2626)
        )
    }
}

val LocalZagerColors = staticCompositionLocalOf {
    buildZagerColors(ZagerThemeMode.DARK_NAVY, AccentPreset.CYAN)
}

@Composable
fun ZagerTheme(
    darkTheme: Boolean = true,
    accentPreset: AccentPreset = AccentPreset.CYAN,
    themeMode: ZagerThemeMode? = null,
    content: @Composable () -> Unit
) {
    val resolvedMode = themeMode ?: if (darkTheme) ZagerThemeMode.DARK_NAVY else ZagerThemeMode.LIGHT
    val zc = buildZagerColors(resolvedMode, accentPreset)

    val colorScheme = when (resolvedMode) {
        ZagerThemeMode.DARK_NAVY -> darkColorScheme(
            primary = zc.accent,
            onPrimary = zc.onAccent,
            primaryContainer = zc.accentSoft,
            onPrimaryContainer = zc.accent,
            secondary = zc.accentEnd,
            onSecondary = Color.White,
            background = Color(0xFF080C14),
            onBackground = Color(0xFFF3F6FC),
            surface = Color(0xFF121926),
            onSurface = Color(0xFFF3F6FC),
            surfaceVariant = Color(0xFF1C2739),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF28354B),
            outlineVariant = Color.White.copy(alpha = 0.11f),
            error = zc.danger,
            onError = Color(0xFF1F0909)
        )
        ZagerThemeMode.OLED_BLACK -> darkColorScheme(
            primary = zc.accent,
            onPrimary = zc.onAccent,
            primaryContainer = zc.accentSoft,
            onPrimaryContainer = zc.accent,
            secondary = zc.accentEnd,
            onSecondary = Color.White,
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF101216),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF1A1E26),
            onSurfaceVariant = Color(0xFF9CA3AF),
            outline = Color(0xFF2B313D),
            outlineVariant = Color.White.copy(alpha = 0.14f),
            error = zc.danger,
            onError = Color(0xFF1F0909)
        )
        ZagerThemeMode.LIGHT -> lightColorScheme(
            primary = zc.accentText,
            onPrimary = Color.White,
            primaryContainer = zc.accentSoft,
            onPrimaryContainer = zc.accentText,
            secondary = zc.accentEnd,
            onSecondary = Color.White,
            background = Color(0xFFF2F6FC),
            onBackground = Color(0xFF0F172A),
            surface = Color.White,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFE5EDF8),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
            outlineVariant = Color(0xFF0F172A).copy(alpha = 0.12f),
            error = zc.danger,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalZagerColors provides zc) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ZagerTypography,
            content = content
        )
    }
}
