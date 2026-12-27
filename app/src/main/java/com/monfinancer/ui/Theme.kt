/*
 * Colours and type scale adapted from Rally (Copyright The Android Open Source Project, Apache License 2.0),
 * moved to Material 3 and changed for MonFinancer. See licenses/README.md.
 */
package com.monfinancer.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.monfinancer.R
import com.monfinancer.core.Category

val Eczar = FontFamily(Font(R.font.eczar_regular), Font(R.font.eczar_semibold, FontWeight.SemiBold))
val RobotoCondensed = FontFamily(
    Font(R.font.robotocondensed_light, FontWeight.Light), Font(R.font.robotocondensed_regular), Font(R.font.robotocondensed_bold, FontWeight.Bold)
)

/** Rally gives each kind of figure its own family: greens for money held, warm for bills, blues for budgets and goals. */
object Rally {
    val Ground = Color(0xFF26282F)
    val Card = Color(0xFF33353D)
    val Raised = Color(0xFF3F424B)
    val Green = Color(0xFF1EB980)
    val DeepGreen = Color(0xFF005D57)
    val Mint = Color(0xFF37EFBA)
    val Yellow = Color(0xFFFFDC78)
    val Coral = Color(0xFFFF6951)
    val Blush = Color(0xFFFFD7D0)
    val Amber = Color(0xFFFFAC12)
    val Sky = Color(0xFF72DEFF)
    val Ice = Color(0xFFB2F2FF)
    val Blue = Color(0xFF3D9BFF)
    val Violet = Color(0xFFB98AFF)
    val Quiet = Color(0xFFB9BBC2)
    val Bills = listOf(Yellow, Coral, Blush, Amber)
}

val Category.color: Color get() = when (this) {
    Category.GROCERIES -> Rally.Sky
    Category.DINING -> Rally.Violet
    Category.TRANSPORT -> Rally.Blue
    Category.BILLS -> Rally.Yellow
    Category.HOUSING -> Rally.Coral
    Category.HEALTH -> Rally.Blush
    Category.EDUCATION -> Rally.Ice
    Category.SHOPPING -> Rally.Amber
    Category.FUN -> Color(0xFFFF9BD2)
    Category.OTHER, Category.TRANSFER -> Color(0xFF9A9DA8)
    Category.SAVINGS -> Rally.Green
    Category.INCOME -> Rally.Mint
}

// Rally is always dark.
private val Colours = darkColorScheme(
    primary = Rally.Green, onPrimary = Color(0xFF0B1F18), primaryContainer = Color(0xFF17483C), onPrimaryContainer = Color(0xFFB4F5DD),
    secondary = Rally.Green, onSecondary = Color(0xFF0B1F18), secondaryContainer = Rally.DeepGreen, onSecondaryContainer = Color.White,
    background = Rally.Ground, onBackground = Color.White, surface = Rally.Ground, onSurface = Color.White,
    surfaceVariant = Rally.Raised, onSurfaceVariant = Rally.Quiet,
    surfaceContainerLowest = Rally.Card, surfaceContainerLow = Rally.Card, surfaceContainer = Rally.Card,
    surfaceContainerHigh = Rally.Card, surfaceContainerHighest = Rally.Raised,
    inverseSurface = Color.White, inverseOnSurface = Rally.Ground, inversePrimary = Rally.DeepGreen,
    outline = Color(0xFF8A8D97), outlineVariant = Rally.Ground, error = Color(0xFFFF8A76), onError = Rally.Ground
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.03, family: FontFamily = RobotoCondensed) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em)

private val Type = Typography(
    headlineLarge = style(32, 40, FontWeight.SemiBold, 0.02, Eczar), headlineMedium = style(28, 36, FontWeight.SemiBold, 0.02, Eczar),
    headlineSmall = style(24, 30, FontWeight.Bold), titleLarge = style(20, 26, FontWeight.Bold), titleMedium = style(16, 22, FontWeight.Bold),
    titleSmall = style(14, 20, FontWeight.Bold, 0.06), bodyLarge = style(16, 22), bodyMedium = style(15, 21), bodySmall = style(13, 18),
    labelLarge = style(14, 18, FontWeight.Bold, 0.08), labelMedium = style(12, 16, FontWeight.Bold, 0.08), labelSmall = style(11, 14)
)

private val Corner = RoundedCornerShape(2.dp)

@Composable
fun MonFinancerTheme(content: @Composable () -> Unit) =
    MaterialTheme(Colours, Shapes(Corner, Corner, Corner, Corner, Corner), Type, content)
