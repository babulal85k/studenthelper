package com.studenthelper.app.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ExamSaathiColors {
    val PrimaryBlue = Color(0xFF155EEF)
    val OnPrimaryBlue = Color(0xFFFFFFFF)
    val PrimaryContainerBlue = Color(0xFFDCE7FF)
    val OnPrimaryContainerBlue = Color(0xFF001B4D)

    val SecondarySky = Color(0xFF0284C7)
    val SecondaryContainerSky = Color(0xFFE0F2FE)
    val TertiaryTeal = Color(0xFF0F766E)
    val TertiaryContainerTeal = Color(0xFFCCFBF1)

    val LightBackground = Color(0xFFF8FAFC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFEFF4FB)
    val LightOnSurface = Color(0xFF0F172A)
    val LightOnSurfaceVariant = Color(0xFF475569)
    val LightOutline = Color(0xFFCBD5E1)

    val DarkPrimaryBlue = Color(0xFF8AB4FF)
    val DarkOnPrimaryBlue = Color(0xFF002C7A)
    val DarkPrimaryContainerBlue = Color(0xFF0D44B8)
    val DarkOnPrimaryContainerBlue = Color(0xFFDCE7FF)
    val DarkBackground = Color(0xFF0B1220)
    val DarkSurface = Color(0xFF111A2E)
    val DarkSurfaceVariant = Color(0xFF1E293B)
    val DarkOnSurface = Color(0xFFF1F5F9)
    val DarkOnSurfaceVariant = Color(0xFF94A3B8)
    val DarkOutline = Color(0xFF334155)

    val VerifiedGreen = Color(0xFF15803D)
    val VerifiedGreenContainer = Color(0xFFDCFCE7)
    val WarningAmber = Color(0xFFB45309)
    val WarningAmberContainer = Color(0xFFFEF3C7)
    val ErrorRed = Color(0xFFDC2626)
    val ErrorRedContainer = Color(0xFFFEE2E2)
}

private val ExamSaathiLightColorScheme = lightColorScheme(
    primary = ExamSaathiColors.PrimaryBlue,
    onPrimary = ExamSaathiColors.OnPrimaryBlue,
    primaryContainer = ExamSaathiColors.PrimaryContainerBlue,
    onPrimaryContainer = ExamSaathiColors.OnPrimaryContainerBlue,
    secondary = ExamSaathiColors.SecondarySky,
    onSecondary = Color.White,
    secondaryContainer = ExamSaathiColors.SecondaryContainerSky,
    onSecondaryContainer = Color(0xFF082F49),
    tertiary = ExamSaathiColors.TertiaryTeal,
    onTertiary = Color.White,
    tertiaryContainer = ExamSaathiColors.TertiaryContainerTeal,
    onTertiaryContainer = Color(0xFF042F2E),
    background = ExamSaathiColors.LightBackground,
    onBackground = ExamSaathiColors.LightOnSurface,
    surface = ExamSaathiColors.LightSurface,
    onSurface = ExamSaathiColors.LightOnSurface,
    surfaceVariant = ExamSaathiColors.LightSurfaceVariant,
    onSurfaceVariant = ExamSaathiColors.LightOnSurfaceVariant,
    outline = ExamSaathiColors.LightOutline,
    error = ExamSaathiColors.ErrorRed,
    errorContainer = ExamSaathiColors.ErrorRedContainer
)

private val ExamSaathiDarkColorScheme = darkColorScheme(
    primary = ExamSaathiColors.DarkPrimaryBlue,
    onPrimary = ExamSaathiColors.DarkOnPrimaryBlue,
    primaryContainer = ExamSaathiColors.DarkPrimaryContainerBlue,
    onPrimaryContainer = ExamSaathiColors.DarkOnPrimaryContainerBlue,
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    background = ExamSaathiColors.DarkBackground,
    onBackground = ExamSaathiColors.DarkOnSurface,
    surface = ExamSaathiColors.DarkSurface,
    onSurface = ExamSaathiColors.DarkOnSurface,
    surfaceVariant = ExamSaathiColors.DarkSurfaceVariant,
    onSurfaceVariant = ExamSaathiColors.DarkOnSurfaceVariant,
    outline = ExamSaathiColors.DarkOutline,
    error = Color(0xFFFCA5A5),
    errorContainer = Color(0xFF7F1D1D)
)

@Suppress("DEPRECATION")
private val ScriptSafePlatformStyle = PlatformTextStyle(includeFontPadding = true)
private val ScriptSafeLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

val ExamSaathiTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 34.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 29.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 25.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        platformStyle = ScriptSafePlatformStyle,
        lineHeightStyle = ScriptSafeLineHeightStyle
    )
)

val ExamSaathiShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun ExamSaathiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ExamSaathiDarkColorScheme
        else -> ExamSaathiLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ExamSaathiTypography,
        shapes = ExamSaathiShapes,
        content = content
    )
}
