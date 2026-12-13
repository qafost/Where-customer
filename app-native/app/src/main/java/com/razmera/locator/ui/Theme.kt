package com.razmera.locator.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Spacing on an 8dp grid. Everything in the app uses these, never raw numbers. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
}

object Size {
    val row = 72.dp
    val touch = 48.dp
    val avatar = 44.dp
}

private val Light = lightColorScheme(
    primary = Color(0xFF14161A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDEFF3),
    onPrimaryContainer = Color(0xFF14161A),
    secondary = Color(0xFF2563EB),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8EFFD),
    onSecondaryContainer = Color(0xFF17408B),
    background = Color(0xFFFBFBFC),
    onBackground = Color(0xFF14161A),
    surface = Color.White,
    onSurface = Color(0xFF14161A),
    surfaceVariant = Color(0xFFF1F2F5),
    onSurfaceVariant = Color(0xFF6B7280),
    outline = Color(0xFFC9CDD4),
    outlineVariant = Color(0xFFEAECEF),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF4F5F7),
    onPrimary = Color(0xFF101215),
    primaryContainer = Color(0xFF23262C),
    onPrimaryContainer = Color(0xFFF4F5F7),
    secondary = Color(0xFF8AB4FF),
    onSecondary = Color(0xFF0B1B33),
    secondaryContainer = Color(0xFF1B2740),
    onSecondaryContainer = Color(0xFFC7D8FF),
    background = Color(0xFF0E1013),
    onBackground = Color(0xFFF4F5F7),
    surface = Color(0xFF14171B),
    onSurface = Color(0xFFF4F5F7),
    surfaceVariant = Color(0xFF1E2228),
    onSurfaceVariant = Color(0xFF9AA2AD),
    outline = Color(0xFF3A3F47),
    outlineVariant = Color(0xFF262A31),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** The app is Arabic only, so the whole tree is laid out right to left whatever the phone locale is. */
@Composable
fun LocatorTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = AppTypography,
        shapes = AppShapes
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}
