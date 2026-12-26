package com.mysh.turkish.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysh.turkish.R

// ---- SAMR TV cinematic palette ----
val Night = Color(0xFF050A14)          // deepest canvas
val NightDeep = Color(0xFF0B1528)      // lower canvas tone
val NightElevated = Color(0xFF0A1322)
val Surface = Color(0xFF0F172A)
val SurfaceSoft = Color(0xFF16223A)
val Glass = Color(0xFF0F1A2E)          // glass card base
val GlassFill = Color(0xC70F1A2E)      // ~78% glass
val GlassBorder = Color(0x2E06B6D4)    // rgba(6,182,212,0.18)
val Hairline = Color(0x14FFFFFF)       // 8% white separators
val Teal = Color(0xFF06B6D4)
val Blue = Color(0xFF2563EB)
val Success = Color(0xFF22C55E)
val Danger = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

val TealGradientBrush = Brush.linearGradient(colors = listOf(Teal, Blue))
val FocusGradient = Brush.linearGradient(colors = listOf(Teal, Blue))
val GlassBrush = Brush.verticalGradient(listOf(Color(0xD9122038), Color(0xC70C1629)))

// Cairo font family
val CairoFamily = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold)
)

private val SamrTypography = Typography(
    displayLarge = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Bold, fontSize = 46.sp, lineHeight = 58.sp),
    displayMedium = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 46.sp),
    headlineLarge = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = CairoFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
)

data class SamrSizes(
    val cardPosterWidth: Dp = 140.dp,
    val cardPosterHeight: Dp = 210.dp,
    val cardWideWidth: Dp = 260.dp,
    val cardWideHeight: Dp = 146.dp,
)

val LocalSamrSizes = staticCompositionLocalOf { SamrSizes() }

/**
 * Deep cinematic canvas: #050A14 → #0B1528 with a faint teal glow at the top
 * and a soft blue bloom in the lower corner. Drawn once, no blur.
 */
fun Modifier.cinematicBackground(): Modifier = this
    .background(Brush.verticalGradient(listOf(Night, NightDeep)))
    .drawBehind {
        drawRect(
            Brush.radialGradient(
                colors = listOf(Teal.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(size.width * 0.55f, -size.height * 0.08f),
                radius = size.width * 0.55f,
            )
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(Blue.copy(alpha = 0.07f), Color.Transparent),
                center = Offset(size.width * 0.05f, size.height * 1.05f),
                radius = size.width * 0.45f,
            )
        )
    }

@Composable
fun SamrTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalSamrSizes provides SamrSizes(),
        LocalLayoutDirection provides LayoutDirection.Rtl,
    ) {
        MaterialTheme(
            colorScheme = androidx.compose.material3.darkColorScheme(
                primary = Teal,
                secondary = Blue,
                background = Night,
                surface = Surface,
                onPrimary = Color.White,
                onBackground = TextPrimary,
                onSurface = TextPrimary,
                surfaceVariant = SurfaceSoft,
                onSurfaceVariant = TextSecondary,
            ),
            typography = SamrTypography,
            shapes = MaterialTheme.shapes,
        ) {
            CompositionLocalProvider(LocalContentColor provides TextPrimary) {
                Box(Modifier.fillMaxSize().cinematicBackground()) {
                    content()
                }
            }
        }
    }
}

val PillShape = RoundedCornerShape(14.dp)
val CardShape = RoundedCornerShape(16.dp)
val ButtonShape = RoundedCornerShape(14.dp)
