package com.yourstudio.shared.designsystem.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Base = FontFamily.Default // Roboto on stock Android; OEM fonts elsewhere.

val PortfolioTypography = Typography(
    displaySmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.25).sp),
    headlineSmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Base, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Base, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Base, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Base, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

/** Tabular figures so columns of amounts line up and results don't jitter while typing. */
val NumericStyle = TextStyle(fontFeatureSettings = "tnum")

private val PortfolioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PortfolioTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val t = if (dark) DarkTokens else LightTokens
    val scheme = if (dark) {
        darkColorScheme(
            primary = t.primary, onPrimary = t.onPrimary, primaryContainer = t.primaryContainer, onPrimaryContainer = t.textPrimary,
            background = t.background, onBackground = t.textPrimary, surface = t.surface, onSurface = t.textPrimary,
            surfaceVariant = t.surfaceMuted, onSurfaceVariant = t.textSecondary, surfaceContainer = t.surface,
            surfaceContainerLow = t.surface, surfaceContainerHigh = t.surfaceMuted, surfaceContainerHighest = t.surfaceMuted,
            outline = t.border, outlineVariant = t.border, error = t.error, onError = t.background,
            secondaryContainer = t.primaryContainer, onSecondaryContainer = t.textPrimary,
        )
    } else {
        lightColorScheme(
            primary = t.primary, onPrimary = t.onPrimary, primaryContainer = t.primaryContainer, onPrimaryContainer = t.textPrimary,
            background = t.background, onBackground = t.textPrimary, surface = t.surface, onSurface = t.textPrimary,
            surfaceVariant = t.surfaceMuted, onSurfaceVariant = t.textSecondary, surfaceContainer = t.surface,
            surfaceContainerLow = t.surface, surfaceContainerHigh = t.surfaceMuted, surfaceContainerHighest = t.surfaceMuted,
            outline = t.border, outlineVariant = t.border, error = t.errorText, onError = t.surface,
            secondaryContainer = t.primaryContainer, onSecondaryContainer = t.textPrimary,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowInsetsControllerCompat(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalPortfolioColors provides t) {
        MaterialTheme(colorScheme = scheme, typography = PortfolioTypography, shapes = PortfolioShapes, content = content)
    }
}

object Portfolio {
    val colors: PortfolioColors
        @Composable @ReadOnlyComposable get() = LocalPortfolioColors.current
}
