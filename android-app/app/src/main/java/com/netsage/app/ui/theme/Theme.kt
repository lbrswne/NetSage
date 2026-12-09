package com.netsage.app.ui.theme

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.netsage.app.util.AppearanceSettings
import com.netsage.app.util.ThemeStyleOption

val NetSagePageBackground = Color(0xFFF2F5FA)
val NetSageCardBackground = Color(0xFFFFFFFF)
val NetSageSoftHighlight = Color(0xFFEEF5FF)
val NetSageSoftHighlightBorder = Color(0xFFBDD4F6)

val NetSageHeroGradient = Brush.linearGradient(
    colors = listOf(Color(0xFF0B1324), Color(0xFF162C52), Color(0xFF1D5D7E))
)

@Immutable
data class NetSageSemanticColors(
    val healthy: Color,
    val healthyContainer: Color,
    val onHealthyContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val indigo: Color,
    val indigoContainer: Color,
    val onIndigoContainer: Color,
    val teal: Color,
    val violet: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val highlightSurface: Color,
    val highlightBorder: Color,
    val chartGrid: Color,
)

private val LightSemanticColors = NetSageSemanticColors(
    healthy = Color(0xFF0E9F6E),
    healthyContainer = Color(0xFFE6F7F1),
    onHealthyContainer = Color(0xFF065F46),
    warning = Color(0xFFD97706),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF92400E),
    danger = Color(0xFFDC2626),
    dangerContainer = Color(0xFFFEE2E2),
    onDangerContainer = Color(0xFF991B1B),
    indigo = Color(0xFF4338CA),
    indigoContainer = Color(0xFFEEF2FF),
    onIndigoContainer = Color(0xFF312E81),
    teal = Color(0xFF0D9488),
    violet = Color(0xFF7C3AED),
    neutral = Color(0xFF64748B),
    neutralContainer = Color(0xFFF1F5F9),
    highlightSurface = Color(0xFFEEF5FF),
    highlightBorder = Color(0xFFBDD4F6),
    chartGrid = Color(0xFFE2E8F0),
)

private val DarkSemanticColors = NetSageSemanticColors(
    healthy = Color(0xFF34D399),
    healthyContainer = Color(0xFF0B3226),
    onHealthyContainer = Color(0xFFA7F3D0),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF3B2908),
    onWarningContainer = Color(0xFFFDE68A),
    danger = Color(0xFFF87171),
    dangerContainer = Color(0xFF3F1316),
    onDangerContainer = Color(0xFFFECACA),
    indigo = Color(0xFF818CF8),
    indigoContainer = Color(0xFF1E224A),
    onIndigoContainer = Color(0xFFC7D2FE),
    teal = Color(0xFF2DD4BF),
    violet = Color(0xFFA78BFA),
    neutral = Color(0xFF94A3B8),
    neutralContainer = Color(0xFF1E293B),
    highlightSurface = Color(0xFF132238),
    highlightBorder = Color(0xFF28466E),
    chartGrid = Color(0xFF243247),
)

val LocalNetSageColors = staticCompositionLocalOf { LightSemanticColors }

object NetSageColors {
    val current: NetSageSemanticColors
        @Composable get() = LocalNetSageColors.current
}

private fun buildLightColors(themeStyle: ThemeStyleOption) = when (themeStyle) {
    ThemeStyleOption.DEFAULT -> lightColorScheme(
        primary = Color(0xFF1D4ED8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDBEAFE),
        onPrimaryContainer = Color(0xFF1E3A8A),
        secondary = Color(0xFF0D9488),
        onSecondary = Color(0xFFFFFFFF),
        background = NetSagePageBackground,
        surface = NetSageCardBackground,
        surfaceVariant = Color(0xFFE9EFF7),
        outlineVariant = Color(0xFFD2DCEB),
        onSurface = Color(0xFF0F172A),
        onSurfaceVariant = Color(0xFF475569),
        error = Color(0xFFDC2626),
        errorContainer = Color(0xFFFEE2E2),
        onErrorContainer = Color(0xFF991B1B),
    )
    ThemeStyleOption.FOREST -> lightColorScheme(
        primary = Color(0xFF1E6F50),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD8F3E5),
        onPrimaryContainer = Color(0xFF124734),
        secondary = Color(0xFF2E8B6E),
        background = Color(0xFFF3F8F5),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFE6F0EA),
        outlineVariant = Color(0xFFCEE0D5),
        onSurface = Color(0xFF13231B),
        onSurfaceVariant = Color(0xFF51665A),
    )
    ThemeStyleOption.SUNSET -> lightColorScheme(
        primary = Color(0xFFC2511F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFE5D6),
        onPrimaryContainer = Color(0xFF7A2D0E),
        secondary = Color(0xFFD97706),
        background = Color(0xFFFFF7F2),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFBECE1),
        outlineVariant = Color(0xFFEED5C3),
        onSurface = Color(0xFF291B13),
        onSurfaceVariant = Color(0xFF6E584B),
    )
}

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0B1C38),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF2DD4BF),
    onSecondary = Color(0xFF042F2E),
    background = Color(0xFF0B111A),
    surface = Color(0xFF111A27),
    surfaceVariant = Color(0xFF182334),
    outlineVariant = Color(0xFF27364C),
    onSurface = Color(0xFFE6EEF8),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF3F1316),
    onErrorContainer = Color(0xFFFECACA),
)

private fun scaleText(style: TextStyle, scale: Float): TextStyle {
    val fontSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize * scale else style.fontSize
    val lineHeight = if (style.lineHeight != TextUnit.Unspecified) style.lineHeight * scale else style.lineHeight
    return style.copy(fontSize = fontSize, lineHeight = lineHeight)
}

private fun buildTypography(scale: Float): Typography {
    val base = Typography(
        displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp, letterSpacing = (-0.25).sp),
        displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
        displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 44.sp),
        headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
        headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = 0.01.em),
        titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.01.em),
        bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.01.em),
        bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.01.em),
        bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.02.em),
        labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.01.em),
        labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.03.em),
        labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.03.em)
    )

    return Typography(
        displayLarge = scaleText(base.displayLarge, scale),
        displayMedium = scaleText(base.displayMedium, scale),
        displaySmall = scaleText(base.displaySmall, scale),
        headlineLarge = scaleText(base.headlineLarge, scale),
        headlineMedium = scaleText(base.headlineMedium, scale),
        headlineSmall = scaleText(base.headlineSmall, scale),
        titleLarge = scaleText(base.titleLarge, scale),
        titleMedium = scaleText(base.titleMedium, scale),
        titleSmall = scaleText(base.titleSmall, scale),
        bodyLarge = scaleText(base.bodyLarge, scale),
        bodyMedium = scaleText(base.bodyMedium, scale),
        bodySmall = scaleText(base.bodySmall, scale),
        labelLarge = scaleText(base.labelLarge, scale),
        labelMedium = scaleText(base.labelMedium, scale),
        labelSmall = scaleText(base.labelSmall, scale)
    )
}

@Composable
fun NetSageTheme(
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalNetSageColors provides semanticColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else buildLightColors(appearanceSettings.themeStyle),
            typography = buildTypography(scale = appearanceSettings.fontScale.scale),
            content = content
        )
    }
}
