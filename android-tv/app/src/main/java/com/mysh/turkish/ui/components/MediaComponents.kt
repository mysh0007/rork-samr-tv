package com.mysh.turkish.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.ButtonShape
import com.mysh.turkish.ui.theme.CardShape
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.GlassBorder
import com.mysh.turkish.ui.theme.GlassBrush
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

private const val FOCUS_MS = 140

/** Swallows an OK/Enter key-up whose key-down did not happen on this element. */
fun confirmKeyGuard(e: androidx.compose.ui.input.key.KeyEvent, armed: BooleanArray): Boolean {
    val k = e.key
    if (k != Key.DirectionCenter && k != Key.Enter && k != Key.NumPadEnter) return false
    return when (e.type) {
        KeyEventType.KeyDown -> { armed[0] = true; false }
        KeyEventType.KeyUp -> { val was = armed[0]; armed[0] = false; !was }
        else -> false
    }
}

/**
 * The one focus treatment used everywhere: on D-pad focus the surface grows to
 * 1.04× over 140 ms, swaps its hairline for a teal→blue gradient frame, lifts a
 * soft teal glow and catches a faint diagonal shine. Tween only, no springs.
 */
@Composable
fun FocusableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    focusScale: Float = 1.04f,
    glass: Boolean = true,
    focusBorder: Brush = FocusGradient,
    restingBorder: Color = GlassBorder,
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // OK pressed on this surface: only then may its release count as a click.
    // Stops a long press that removed the previous card (or any key held while
    // focus jumped here) from opening the card that received focus.
    val armed = remember { booleanArrayOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(FOCUS_MS, easing = FastOutSlowInEasing),
        label = "focus",
    )
    val scale = 1f + (focusScale - 1f) * progress
    Box(
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    if (!it.isFocused) armed[0] = false
                    onFocusChange(it.isFocused)
                }
            }
            .onPreviewKeyEvent { e -> confirmKeyGuard(e, armed) }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .then(
                if (focused) Modifier.border(2.dp, focusBorder, shape)
                else Modifier.border(1.dp, restingBorder, shape)
            )
            .clip(shape)
            .then(if (glass) Modifier.background(GlassBrush) else Modifier),
        contentAlignment = contentAlignment,
    ) {
        content(focused)
        if (progress > 0.01f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = progress }
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.12f),
                                Color.Transparent,
                                Color.Transparent,
                            ),
                            start = Offset.Zero,
                            end = Offset.Infinite,
                        )
                    )
            )
        }
    }
}

/** Static glass panel: #0F1A2E glass with a 1dp teal hairline. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    padding: Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .background(GlassBrush)
            .border(1.dp, GlassBorder, shape)
            .padding(padding),
        content = content,
    )
}

/**
 * Pill button. Primary = teal→blue gradient; secondary = glass. Both scale,
 * glow and frame on focus.
 */
@Composable
fun SamrButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = modifier,
        shape = ButtonShape,
        enabled = enabled,
        focusScale = 1.06f,
        glass = false,
        focusBorder = if (primary) SolidColor(Color.White.copy(alpha = 0.85f)) else FocusGradient,
        restingBorder = if (primary) Color.Transparent else Color.White.copy(alpha = 0.16f),
        focusRequester = focusRequester,
    ) { focused ->
        Row(
            modifier = Modifier
                .background(
                    when {
                        primary -> FocusGradient
                        focused -> Brush.linearGradient(listOf(Teal.copy(alpha = 0.28f), Blue.copy(alpha = 0.22f)))
                        else -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.05f)))
                    }
                )
                .padding(horizontal = 24.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Small glass label chip, used for badges like season, year or genre. */
@Composable
fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = Color.White.copy(alpha = 0.07f),
    contentColor: Color = TextPrimary,
    accent: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (accent) FocusGradient
                else Brush.linearGradient(listOf(background, background))
            )
            .border(1.dp, if (accent) Color.Transparent else GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (accent) Color.White else contentColor,
        )
    }
}

/** Section title with a glowing gradient accent bar. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(50))
                .background(Brush.verticalGradient(listOf(Teal, Blue)))
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
        }
    }
}

/**
 * Modern glowing progress bar. `progress == null` runs an indeterminate
 * sweep; otherwise the gradient fill tracks the value with a bright tip.
 */
@Composable
fun GlowProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    val sweep = if (progress == null) {
        val t = rememberInfiniteTransition(label = "sweep")
        t.animateFloat(
            initialValue = -0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
            label = "sweepX",
        ).value
    } else 0f
    val animated by animateFloatAsState(
        targetValue = (progress ?: 0f).coerceIn(0f, 1f),
        animationSpec = tween(220),
        label = "progress",
    )
    Box(
        modifier = modifier
            .height(height)
            .drawBehind {
                val r = CornerRadius(size.height / 2, size.height / 2)
                drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = r)
                val start: Float
                val width: Float
                if (progress == null) {
                    start = size.width * sweep
                    width = size.width * 0.35f
                } else {
                    start = 0f
                    width = size.width * animated
                }
                if (width > 0f) {
                    val left = start.coerceAtLeast(0f)
                    val right = (start + width).coerceAtMost(size.width)
                    if (right > left) {
                        // soft glow underlay
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                listOf(Teal.copy(alpha = 0.35f), Blue.copy(alpha = 0.35f)),
                                startX = left, endX = right,
                            ),
                            topLeft = Offset(left, -size.height * 0.6f),
                            size = Size(right - left, size.height * 2.2f),
                            cornerRadius = CornerRadius(size.height * 1.1f, size.height * 1.1f),
                            alpha = 0.35f,
                        )
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(Teal, Blue), startX = left, endX = right),
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height),
                            cornerRadius = r,
                        )
                    }
                }
            }
    )
}

/** Designed empty state: glowing icon medallion, title and a short hint. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconMedallion(icon = icon, size = 88.dp)
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
    }
}

/** Big gradient icon inside a glowing glass circle. */
@Composable
fun IconMedallion(
    icon: ImageVector,
    size: Dp = 96.dp,
    tint: Brush = FocusGradient,
    glow: Color = Teal,
) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size * 1.6f)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(glow.copy(alpha = 0.22f), Color.Transparent)))
        )
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(GlassBrush)
                .border(1.5.dp, tint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(size * 0.62f)
                    .clip(CircleShape)
                    .background(tint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.34f))
            }
        }
    }
}

/**
 * Custom toast: a glass pill that slides up from the bottom, shows a check
 * icon and the message, then hides itself after a short moment.
 */
@Composable
fun BoxScope.SamrToast(
    message: String?,
    onHidden: () -> Unit,
    icon: ImageVector = Icons.Filled.CheckCircle,
) {
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(message) {
        if (message != null) {
            shown = message
            visible = true
            kotlinx.coroutines.delay(2400)
            visible = false
            kotlinx.coroutines.delay(260)
            onHidden()
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(220)) { it / 2 },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 36.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(GlassBrush)
                .border(1.dp, FocusGradient, RoundedCornerShape(50))
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(FocusGradient),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text(
                text = shown,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
        }
    }
}

/** Thin progress line used on continue-watching tiles. */
@Composable
fun ThinProgress(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(Color.White.copy(alpha = 0.18f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(FocusGradient)
        )
    }
}
