package cn.openwtu.ichaoxingboard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val BrandIndigo = Color(0xFF4054D6)
val BrandIndigoSoft = Color(0xFFE9EDFF)
val BrandAmber = Color(0xFFE58A2B)
val BrandAmberSoft = Color(0xFFFFF1DF)
val BrandMint = Color(0xFF16866B)
val BrandMintSoft = Color(0xFFE1F5EF)
val BrandRose = Color(0xFFC44B67)
val BrandRoseSoft = Color(0xFFFDE8EE)
val Ink = Color(0xFF1D2433)
val InkMuted = Color(0xFF697386)
val Paper = Color(0xFFF6F4EE)
val PaperCard = Color(0xFFFFFDF9)
val Hairline = Color(0xFFE6E0D4)

private val Light = lightColorScheme(
    primary = BrandIndigo, onPrimary = Color.White,
    primaryContainer = BrandIndigoSoft, onPrimaryContainer = Color(0xFF1B2A7A),
    secondary = BrandAmber, onSecondary = Color.White,
    secondaryContainer = BrandAmberSoft, onSecondaryContainer = Color(0xFF6C3D07),
    tertiary = BrandMint, onTertiary = Color.White,
    tertiaryContainer = BrandMintSoft, onTertiaryContainer = Color(0xFF0A4D3D),
    background = Paper, onBackground = Ink,
    surface = PaperCard, onSurface = Ink,
    surfaceVariant = Color(0xFFF0ECE3), onSurfaceVariant = InkMuted,
    outline = Hairline, outlineVariant = Color(0xFFEEE9DF),
    error = Color(0xFFB42318), errorContainer = Color(0xFFFDE7E4), onErrorContainer = Color(0xFF7A1710),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9EB0FF), onPrimary = Color(0xFF111C55),
    primaryContainer = Color(0xFF28346B), onPrimaryContainer = Color(0xFFE3E8FF),
    secondary = Color(0xFFFFB86B), onSecondary = Color(0xFF43250A),
    secondaryContainer = Color(0xFF4B3420), onSecondaryContainer = Color(0xFFFFDFC1),
    tertiary = Color(0xFF72D6BA), onTertiary = Color(0xFF073B2D),
    tertiaryContainer = Color(0xFF16493D), onTertiaryContainer = Color(0xFFD5F8EE),
    background = Color(0xFF10131A), onBackground = Color(0xFFF0F1F5),
    surface = Color(0xFF171C26), onSurface = Color(0xFFF0F1F5),
    surfaceVariant = Color(0xFF242B38), onSurfaceVariant = Color(0xFFB6BECE),
    outline = Color(0xFF3B4558), outlineVariant = Color(0xFF2C3444),
    error = Color(0xFFFF8A80), errorContainer = Color(0xFF5A1F1A), onErrorContainer = Color(0xFFFFD8D3),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
)

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, shapes = AppShapes, content = content)
}
