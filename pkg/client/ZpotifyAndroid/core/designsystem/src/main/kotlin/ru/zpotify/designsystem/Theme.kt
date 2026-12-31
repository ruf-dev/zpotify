package ru.zpotify.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.zpotify.core.designsystem.R
import ru.zpotify.designsystem.tokens.BrandColors
import ru.zpotify.designsystem.tokens.BrandTypography

val LocalReducedMotion = staticCompositionLocalOf { false }

private val comfortaa =
    FontFamily(
        Font(R.font.comfortaa, FontWeight.Normal),
        Font(R.font.comfortaa, FontWeight.Medium),
        Font(R.font.comfortaa, FontWeight.Bold),
    )

private val colors =
    darkColorScheme(
        primary = BrandColors.ColorFgAccent,
        onPrimary = BrandColors.ColorFgWhite,
        primaryContainer = BrandColors.ColorBgLogpass,
        onPrimaryContainer = BrandColors.ColorFgPrimary,
        secondary = BrandColors.ColorTelegram,
        onSecondary = BrandColors.ColorFgWhite,
        background = BrandColors.ColorBgBase,
        onBackground = BrandColors.ColorFgPrimary,
        surface = BrandColors.ColorBgAuth,
        onSurface = BrandColors.ColorFgPrimary,
        surfaceVariant = BrandColors.ColorBgAccent,
        onSurfaceVariant = BrandColors.ColorFgSecondary,
        outline = BrandColors.ColorFgTertiary,
        error = BrandColors.ColorError,
        onError = BrandColors.ColorFgWhite,
    )

private val typography =
    Typography(
        displaySmall =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Normal,
                fontSize = 32.sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Bold,
                fontSize = BrandTypography.FontSize4xl,
            ),
        titleLarge =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Bold,
                fontSize = BrandTypography.FontSize3xl,
            ),
        titleMedium =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Medium,
                fontSize = BrandTypography.FontSize2xl,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = comfortaa,
                fontSize = BrandTypography.FontSizeLg,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = comfortaa,
                fontSize = BrandTypography.FontSizeMd,
            ),
        bodySmall =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Light,
                fontSize = BrandTypography.FontSizeSm,
            ),
        labelSmall =
            TextStyle(
                fontFamily = comfortaa,
                fontSize = BrandTypography.FontSizeXs,
            ),
        labelLarge =
            TextStyle(
                fontFamily = comfortaa,
                fontWeight = FontWeight.Bold,
                fontSize = BrandTypography.FontSizeLg,
            ),
    )

@Composable
fun ZpotifyTheme(
    reducedMotion: Boolean = rememberReducedMotion(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            content = content,
        )
    }
}
