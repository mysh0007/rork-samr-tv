package com.mysh.turkish.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mysh.turkish.ui.components.BrandLogo
import com.mysh.turkish.ui.components.BrandHalo
import androidx.compose.foundation.layout.fillMaxHeight
import com.mysh.turkish.ui.components.Chip
import com.mysh.turkish.ui.components.GlowProgressBar
import com.mysh.turkish.ui.components.IconMedallion
import com.mysh.turkish.ui.components.SamrButton
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.Danger
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.GlassBorder
import com.mysh.turkish.ui.theme.GlassBrush
import com.mysh.turkish.ui.theme.Night
import com.mysh.turkish.ui.theme.NightDeep
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextMuted
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

/** Opaque cinematic backdrop shared by every gate overlay. */
val GateBackdrop = Brush.linearGradient(
    listOf(NightDeep, Night, Color(0xFF03070F))
)

private val DangerGradient = Brush.linearGradient(listOf(Color(0xFFF87171), Danger, Color(0xFFB91C1C)))

@Composable
fun GateButton(label: String, onClick: () -> Unit) {
    SamrButton(label = label, onClick = onClick, primary = true)
}

/**
 * Centered cinematic card over a dimmed gradient backdrop: big gradient icon
 * medallion, title, body, then the overlay's own actions. Fades and rises in.
 */
@Composable
private fun GateShell(
    icon: ImageVector,
    title: String,
    body: String,
    tint: Brush = FocusGradient,
    glow: Color = Teal,
    badge: String? = null,
    showLogo: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "gateEnter",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(GateBackdrop),
    ) {
        // Top bar: brand on the start side.
        if (showLogo) {
            BrandLogo(
                markSize = 30,
                textSize = 20,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 56.dp, vertical = 36.dp)
                    .graphicsLayer { alpha = enter },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 72.dp, vertical = 48.dp)
                .graphicsLayer {
                    alpha = enter
                    translationY = (1f - enter) * 32f
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(56.dp),
        ) {
            // Content column (start side in RTL).
            Column(
                modifier = Modifier.weight(1.25f),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    IconMedallion(icon = icon, size = 52.dp, tint = tint, glow = glow)
                    if (badge != null) Chip(text = badge, accent = true)
                }
                Box(
                    Modifier
                        .width(64.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tint)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    maxLines = 6,
                    modifier = Modifier.widthIn(max = 640.dp),
                )
                Spacer(Modifier.height(10.dp))
                content()
            }
            // Brand visual (end side).
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                BrandHalo(markSize = 150.dp, glow = glow)
            }
        }
    }
}

/** Full-screen ban notice. Shows the reason and, when present, the end date. */
@Composable
fun BannedScreen(reason: String?, until: String?) {
    GateShell(
        icon = Icons.Filled.Block,
        tint = DangerGradient,
        glow = Danger,
        title = "تم حظر هذا الجهاز",
        body = reason?.takeIf { it.isNotBlank() } ?: "يرجى التواصل مع الدعم لمعرفة التفاصيل.",
    ) {
        if (!until.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Danger.copy(alpha = 0.12f))
                    .border(1.dp, Danger.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.Icon(
                    Icons.Filled.Schedule, null, tint = Color(0xFFFCA5A5),
                    modifier = Modifier.width(18.dp).height(18.dp),
                )
                Text(
                    text = "ينتهي الحظر: $until",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFFFCA5A5),
                )
            }
        }
    }
}

/** Full-screen maintenance notice with a retry action. */
@Composable
fun MaintenanceScreen(message: String?, onRetry: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    GateShell(
        icon = Icons.Filled.Build,
        title = "الصيانة جارية",
        body = message?.takeIf { it.isNotBlank() } ?: "نقوم ببعض التحسينات، وسنعود قريباً.",
    ) {
        GlowProgressBar(progress = null, modifier = Modifier.width(420.dp), height = 5.dp)
        Spacer(Modifier.height(6.dp))
        SamrButton(label = "إعادة المحاولة", icon = Icons.Filled.Refresh, onClick = onRetry, focusRequester = focus)
    }
}

enum class UpdatePhase { DOWNLOADING, READY, INSTALLING }

/** Full-screen OTA update with a live glowing progress bar and install step. */
@Composable
fun UpdateOverlayScreen(
    mandatory: Boolean,
    versionCode: Int,
    notes: String?,
    progress: Float?,
    phase: UpdatePhase,
    onDownload: () -> Unit,
    onLater: (() -> Unit)? = null,
    onInstall: (() -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    val installFocus = remember { FocusRequester() }
    val idle = phase == UpdatePhase.DOWNLOADING && progress == null
    LaunchedEffect(idle) { if (idle) runCatching { focus.requestFocus() } }
    LaunchedEffect(phase) {
        if (phase == UpdatePhase.READY) {
            repeat(4) { kotlinx.coroutines.delay(if (it == 0) 40L else 160L); runCatching { installFocus.requestFocus() } }
        }
    }
    GateShell(
        icon = Icons.Filled.SystemUpdate,
        title = when {
            phase == UpdatePhase.READY -> "التحديث جاهز للتثبيت"
            phase == UpdatePhase.INSTALLING -> "جارٍ تثبيت التحديث"
            progress != null -> "جارٍ تنزيل التحديث"
            else -> "تحديث جديد متوفر"
        },
        badge = if (mandatory) "تحديث إلزامي · $versionCode" else "الإصدار $versionCode",
        body = notes?.takeIf { it.isNotBlank() }
            ?: "نسخة أحدث من SAMR TV جاهزة الآن بتحسينات في الأداء والمشاهدة.",
    ) {
        when {
            phase == UpdatePhase.READY -> {
                GlowProgressBar(progress = 1f, modifier = Modifier.width(520.dp), height = 10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SamrButton(
                        label = "تثبيت الآن",
                        icon = Icons.Filled.SystemUpdate,
                        onClick = { onInstall?.invoke() },
                        focusRequester = installFocus,
                    )
                    if (!mandatory && onLater != null) {
                        SamrButton(label = "لاحقاً", primary = false, onClick = { onLater() })
                    }
                }
                Text(
                    text = "اكتمل التنزيل · اضغط تثبيت لفتح نافذة التثبيت",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
            }
            phase == UpdatePhase.INSTALLING -> {
                GlowProgressBar(progress = null, modifier = Modifier.width(520.dp), height = 10.dp)
                Text(
                    text = "سيفتح النظام نافذة التثبيت خلال لحظات",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
            }
            progress != null -> {
                GlowProgressBar(
                    progress = if (progress < 0f) null else progress,
                    modifier = Modifier.width(520.dp), height = 10.dp,
                )
                Row(
                    Modifier.width(520.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("جارٍ التنزيل…", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Text(
                        if (progress < 0f) "…" else "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = Teal,
                    )
                }
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SamrButton(
                        label = if (mandatory) "تنزيل التحديث" else "تنزيل الآن",
                        icon = Icons.Filled.Download,
                        onClick = onDownload,
                        focusRequester = focus,
                    )
                    if (!mandatory && onLater != null) {
                        SamrButton(label = "لاحقاً", primary = false, onClick = { onLater() })
                    }
                }
                if (!mandatory) {
                    Text(
                        text = "يمكنك المتابعة الآن وتحديث التطبيق لاحقاً",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

/** Auto-shown notification window (body > title > message). */
@Composable
fun NotificationWindow(
    message: String,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var closed by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closed) {
            closed = true
            onDismiss()
        }
    }
    // نافذة مستقلة تأخذ تركيز الريموت بالكامل، فلا تسرقه الشاشة التي خلفها.
    androidx.compose.ui.window.Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        LaunchedEffect(Unit) {
            repeat(6) {
                kotlinx.coroutines.delay(if (it == 0) 60L else 180L)
                runCatching { focus.requestFocus() }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { ev ->
                    val k = ev.nativeKeyEvent.keyCode
                    val isOk = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        k == android.view.KeyEvent.KEYCODE_ENTER ||
                        k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ||
                        k == android.view.KeyEvent.KEYCODE_BUTTON_A
                    if (isOk && ev.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) {
                        close(); true
                    } else isOk
                },
        ) {
            GateShell(
                icon = Icons.Filled.Notifications,
                title = "إشعار جديد",
                body = message,
                tint = Brush.linearGradient(listOf(Teal, Blue)),
                showLogo = false,
            ) {
                SamrButton(label = "إغلاق", icon = Icons.Filled.Close, onClick = close, focusRequester = focus)
            }
        }
    }
}

