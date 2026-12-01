package com.yourstudio.shared.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Design tokens from the portfolio spec. Contrast was checked against WCAG 2.1 AA
 * (see documentation/design-system.md): spec values that fall below 4.5:1 as text
 * get a darker `*Text` variant; the spec value stays for fills and icons.
 */
@Immutable
data class PortfolioColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val success: Color,
    val successText: Color,
    val warning: Color,
    val warningText: Color,
    val error: Color,
    val errorText: Color,
    val isDark: Boolean,
)

val LightTokens = PortfolioColors(
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFF1F3F8),
    primary = Color(0xFF315EF7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6ECFF),
    textPrimary = Color(0xFF172033),
    textSecondary = Color(0xFF646D80), // spec #70798B is 4.16:1 on background
    border = Color(0xFFE7EAF0),
    success = Color(0xFF16865A),
    successText = Color(0xFF16865A),
    warning = Color(0xFFD99116),
    warningText = Color(0xFF8A5A00), // spec #D99116 is 2.6:1 as text
    error = Color(0xFFD94B4B),
    errorText = Color(0xFFC03A3A), // spec #D94B4B is 4.15:1 as text
    isDark = false,
)

val DarkTokens = PortfolioColors(
    background = Color(0xFF111318),
    surface = Color(0xFF1B1F27),
    surfaceMuted = Color(0xFF242934),
    primary = Color(0xFF7895FF),
    onPrimary = Color(0xFF111318), // white on #7895FF is only 2.9:1
    primaryContainer = Color(0xFF26315A),
    textPrimary = Color(0xFFF5F6FA),
    textSecondary = Color(0xFFA2A9B7),
    border = Color(0xFF303642),
    success = Color(0xFF3FBF8A),
    successText = Color(0xFF5FD3A0),
    warning = Color(0xFFE8A93A),
    warningText = Color(0xFFF0BD5E),
    error = Color(0xFFF07070),
    errorText = Color(0xFFFF8A8A),
    isDark = true,
)

val LocalPortfolioColors = staticCompositionLocalOf { LightTokens }

object Spacing {
    const val xs = 4
    const val sm = 8
    const val md = 12
    const val lg = 16
    const val xl = 24
    const val xxl = 32
}
