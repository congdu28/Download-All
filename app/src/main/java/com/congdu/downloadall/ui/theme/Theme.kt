package com.congdu.downloadall.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.congdu.downloadall.R

val GoogleSansFontFamily = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
    Font(R.font.google_sans_bold, FontWeight.ExtraBold)
)

private val DefaultTypography = Typography()

val DownloadAllTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = GoogleSansFontFamily),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = GoogleSansFontFamily),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = GoogleSansFontFamily),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = GoogleSansFontFamily),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = GoogleSansFontFamily),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = GoogleSansFontFamily),
    titleLarge = DefaultTypography.titleLarge.copy(fontFamily = GoogleSansFontFamily),
    titleMedium = DefaultTypography.titleMedium.copy(fontFamily = GoogleSansFontFamily),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = GoogleSansFontFamily),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = GoogleSansFontFamily),
    bodyMedium = DefaultTypography.bodyMedium.copy(fontFamily = GoogleSansFontFamily),
    bodySmall = DefaultTypography.bodySmall.copy(fontFamily = GoogleSansFontFamily),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = GoogleSansFontFamily),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = GoogleSansFontFamily),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = GoogleSansFontFamily)
)

val BrandCyan = Color(0xFF06B6D4)
val BrandBlue = Color(0xFF3B82F6)
val BrandViolet = Color(0xFF8B5CF6)
val BrandPink = Color(0xFFEC4899)
val BrandEmerald = Color(0xFF10B981)
val BrandAmber = Color(0xFFF59E0B)

// Cohesive deep-slate dark palette (eliminates muddy default Material 3 gray cards)
private val VibrantDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF022031),
    primaryContainer = Color(0xFF103754),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF1E103B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFF38BDF8),
    tertiary = Color(0xFFF472B6),
    background = Color(0xFF080C15),
    surface = Color(0xFF111827),
    surfaceContainer = Color(0xFF111827),
    surfaceContainerLow = Color(0xFF0D1320),
    surfaceContainerHigh = Color(0xFF162033),
    surfaceContainerHighest = Color(0xFF1B263B),
    surfaceVariant = Color(0xFF1E293B),
    outline = Color(0xFF28354D),
    outlineVariant = Color(0xFF1E293B),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF3F0D1D),
    onErrorContainer = Color(0xFFFFE4E6)
)

private val VibrantLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0284C7),
    tertiary = Color(0xFFDB2777),
    background = Color(0xFFF4F7FB),
    surface = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainerHigh = Color(0xFFEEF2F7),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFFE2E8F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFE11D48),
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337)
)

@Composable
fun DownloadAllTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) VibrantDarkColors else VibrantLightColors,
        typography = DownloadAllTypography,
        content = content
    )
}
