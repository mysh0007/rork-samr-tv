package com.mysh.turkish.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import com.mysh.turkish.R
import com.mysh.turkish.BuildConfig
import com.mysh.turkish.ui.theme.TextMuted
import com.mysh.turkish.ui.theme.TextSecondary
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.NightElevated
import com.mysh.turkish.ui.theme.Surface
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextPrimary
import androidx.compose.material3.Text

/** The SAMR TV mark (crescent + play) as a rounded app-icon tile. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.samr_mark),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(size * 0.24f)),
    )
}

/** Internal SAMR TV logo: image mark + spaced wordmark + teal TV. */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, markSize: Int = 34, textSize: Int = 26) {
    androidx.compose.foundation.layout.Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((textSize * 0.4f).dp),
    ) {
        if (markSize > 0) BrandMark(size = markSize.dp)
        // Latin wordmark always reads left-to-right, even in the RTL layout.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((textSize * 0.28f).dp),
            ) {
                Text(
                    text = "SAMR",
                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium.copy(
                        fontSize = textSize.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (textSize * 0.16f).sp,
                    ),
                    color = TextPrimary,
                )
                Text(
                    text = "TV",
                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium.copy(
                        fontSize = textSize.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (textSize * 0.16f).sp,
                    ),
                    color = Teal,
                )
            }
        }
    }
}

/** Mark with soft concentric rings, for splash and full-screen gates. */
@Composable
fun BrandHalo(markSize: Dp, glow: Color = Teal, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "halo")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "haloPulse",
    )
    Box(modifier.size(markSize * 2.4f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val base = markSize.toPx() * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.22f), Color.Transparent),
                    radius = size.minDimension / 2f,
                ),
                radius = size.minDimension / 2f,
            )
            for (i in 0 until 3) {
                val t = (pulse + i / 3f) % 1f
                drawCircle(
                    color = glow.copy(alpha = 0.28f * (1f - t)),
                    radius = base + (size.minDimension / 2f - base) * t,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
        BrandMark(size = markSize)
    }
}

/** Cinematic animated splash: logo scales in and glows while the device registers. */
@Composable
fun AnimatedSplashScreen(modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }

    val scale by animateFloatAsState(
        targetValue = if (started) 1f else 0.82f,
        animationSpec = tween(durationMillis = 850, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "splashScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 700),
        label = "splashAlpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1528), Color(0xFF050A14)))),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.scale(scale).alpha(alpha),
        ) {
            BrandHalo(markSize = 132.dp)
            BrandLogo(markSize = 0, textSize = 46)
            Text(
                text = "سَمَر · سهرتك التركية",
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(18.dp))
            Shimmer(width = 180.dp, height = 3.dp, shape = RoundedCornerShape(3.dp))
        }
        Text(
            text = "الإصدار ${BuildConfig.VERSION_NAME} · بنية ${BuildConfig.VERSION_CODE}",
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .alpha(alpha),
        )
    }
}

enum class ShimmerShape { RECTANGLE, CIRCLE }

/** Lightweight shimmer placeholder, no blur. */
@Composable
fun Shimmer(
    modifier: Modifier = Modifier,
    width: androidx.compose.ui.unit.Dp? = null,
    height: androidx.compose.ui.unit.Dp? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp),
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
        ),
        label = "shimmerProgress",
    )
    val baseModifier = modifier.then(
        if (width != null && height != null) Modifier.size(width, height) else Modifier
    )
    Box(
        modifier = baseModifier
            .clip(shape)
            .background(Surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.45f)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Teal.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        start = androidx.compose.ui.geometry.Offset(
                            x = progress * 1200f - 400f, y = 0f
                        ),
                        end = androidx.compose.ui.geometry.Offset(
                            x = progress * 1200f + 100f, y = 0f
                        ),
                    )
                )
        )
    }
}
