package com.abdoelbanaa.obsidianstudio.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.model.AppLanguage
import com.abdoelbanaa.obsidianstudio.core.model.AppThemeMode
import java.util.Locale

val LocalIsArabic = staticCompositionLocalOf { true }

object ObsidianPalette {
    val Amethyst = Color(0xFFA78BFA)
    val AmethystDeep = Color(0xFF7C3AED)
    val Emerald = Color(0xFF34D399)
    val Cyan = Color(0xFF38BDF8)
    val Amber = Color(0xFFFBBF24)
    val Coral = Color(0xFFFB7185)
    val Crimson = Color(0xFFEF4444)
}

val ExpoArabicFamily = FontFamily(
    Font(R.font.expo_arabic_light, FontWeight.Light),
    Font(R.font.expo_arabic_book, FontWeight.Normal),
    Font(R.font.expo_arabic_medium, FontWeight.Medium),
    Font(R.font.expo_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.expo_arabic_bold, FontWeight.Bold)
)

private val ObsidianDarkScheme = darkColorScheme(
    primary = Color(0xFFB79CFF),
    onPrimary = Color(0xFF21005D),
    primaryContainer = Color(0xFF3B1E78),
    onPrimaryContainer = Color(0xFFECE2FF),
    secondary = Color(0xFF4ADEA8),
    onSecondary = Color(0xFF003824),
    secondaryContainer = Color(0xFF0F3D2D),
    onSecondaryContainer = Color(0xFFB5F7DC),
    tertiary = Color(0xFF56CCF2),
    onTertiary = Color(0xFF003547),
    tertiaryContainer = Color(0xFF0F384A),
    onTertiaryContainer = Color(0xFFC9EEFF),
    error = Color(0xFFFF7B89),
    onError = Color(0xFF5C0011),
    errorContainer = Color(0xFF541422),
    onErrorContainer = Color(0xFFFFD9DE),
    background = Color(0xFF0C0D14),
    onBackground = Color(0xFFECEEF8),
    surface = Color(0xFF0C0D14),
    onSurface = Color(0xFFECEEF8),
    surfaceVariant = Color(0xFF1D2030),
    onSurfaceVariant = Color(0xFFA8B0C8),
    outline = Color(0xFF353A52),
    outlineVariant = Color(0xFF23273A),
    surfaceContainerLowest = Color(0xFF08090F),
    surfaceContainerLow = Color(0xFF131520),
    surfaceContainer = Color(0xFF181B29),
    surfaceContainerHigh = Color(0xFF202436),
    surfaceContainerHighest = Color(0xFF292E44)
)

private val AmoledBlackScheme = ObsidianDarkScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0B10),
    surfaceContainer = Color(0xFF11131C),
    surfaceContainerHigh = Color(0xFF181B28),
    surfaceContainerHighest = Color(0xFF212536),
    outlineVariant = Color(0xFF1B1E2E)
)

private val ObsidianLightScheme = lightColorScheme(
    primary = Color(0xFF6338D8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9DDFF),
    onPrimaryContainer = Color(0xFF1E0060),
    secondary = Color(0xFF006C4A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF8EF7C7),
    onSecondaryContainer = Color(0xFF002114),
    tertiary = Color(0xFF006492),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCBE6FF),
    onTertiaryContainer = Color(0xFF001E30),
    background = Color(0xFFF6F5FC),
    onBackground = Color(0xFF161822),
    surface = Color(0xFFF6F5FC),
    onSurface = Color(0xFF161822),
    surfaceVariant = Color(0xFFE4E2F0),
    onSurfaceVariant = Color(0xFF494C60),
    outline = Color(0xFF797C92),
    outlineVariant = Color(0xFFD2D0E2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0EEF9),
    surfaceContainer = Color(0xFFEAE7F5),
    surfaceContainerHigh = Color(0xFFE2DFEE),
    surfaceContainerHighest = Color(0xFFDAD6E8)
)

private fun buildObsidianTypography(fontFamily: FontFamily): Typography = Typography(
    displaySmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 11.5.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp)
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ObsidianStudioTheme(
    themeMode: AppThemeMode,
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val isArabic = when (language) {
        AppLanguage.ARABIC -> true
        AppLanguage.ENGLISH -> false
        AppLanguage.SYSTEM -> Locale.getDefault().language.startsWith("ar", ignoreCase = true)
    }

    val colorScheme = when (themeMode) {
        AppThemeMode.OBSIDIAN_DARK -> ObsidianDarkScheme
        AppThemeMode.AMOLED_BLACK -> AmoledBlackScheme
        AppThemeMode.LIGHT -> ObsidianLightScheme
        AppThemeMode.DYNAMIC_SYSTEM -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) ObsidianDarkScheme else ObsidianLightScheme
            }
        }
    }

    val typography = buildObsidianTypography(
        if (isArabic) ExpoArabicFamily else FontFamily.SansSerif
    )
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalIsArabic provides isArabic,
        LocalLayoutDirection provides layoutDirection
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}
