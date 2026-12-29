package io.github.novicek000.shizutethering.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.novicek000.shizutethering.R

private val Light = lightColorScheme(
    primary = Color(0xFF2B4BD8),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFC9D3FF),
    onSecondaryContainer = Color(0xFF12173A),
    background = Color(0xFFE3E8FF),
    onBackground = Color(0xFF12173A),
    surface = Color.White,
    onSurface = Color(0xFF12173A),
    onSurfaceVariant = Color(0xFF4A5078),
    outline = Color(0xFF4A5078),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFBAC6FF),
    onPrimary = Color(0xFF10246F),
    secondaryContainer = Color(0xFF39427A),
    onSecondaryContainer = Color(0xFFE8EAFF),
    background = Color(0xFF12142A),
    onBackground = Color(0xFFE8EAFF),
    surface = Color(0xFF242846),
    onSurface = Color(0xFFE8EAFF),
    onSurfaceVariant = Color(0xFFC3C8E8),
    outline = Color(0xFFC3C8E8),
)

@OptIn(ExperimentalTextApi::class)
private val GoogleSansFlex = FontFamily(
    listOf(400, 500, 600, 700, 750).map {
        Font(
            R.font.google_sans_flex,
            weight = FontWeight(it),
            variationSettings = FontVariation.Settings(FontVariation.weight(it)),
        )
    },
)

private fun style(size: Int, weight: Int, lineHeight: Float = 1.3f) = TextStyle(
    fontFamily = GoogleSansFlex,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = (size * lineHeight).sp,
)

private val AppTypography = Typography(
    displayMedium = style(44, 750, lineHeight = 1f),
    headlineMedium = style(30, 750),
    titleLarge = style(18, 700),
    titleMedium = style(16, 600),
    titleSmall = style(15, 600),
    bodyLarge = style(16, 500),
    bodyMedium = style(15, 400),
    bodySmall = style(14, 400),
    labelLarge = style(15, 600),
    labelSmall = style(13, 400),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (dark) Dark else Light,
        typography = AppTypography,
        content = content,
    )
}
