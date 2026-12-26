package com.mysh.turkish.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mysh.turkish.ui.theme.Danger
import com.mysh.turkish.ui.theme.Night
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextMuted
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

/** Fullscreen scrim shown while an episode's servers are being resolved. Blocks input. */
@Composable
fun ResolvingOverlay(title: String) {
    val pulse by rememberInfiniteTransition(label = "resolve").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    // تأخذ تركيز الريموت بالكامل حتى لا يتجول المستخدم في التطبيق خلفها
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60)
        runCatching { focus.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Night.copy(alpha = 0.88f))
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { it.nativeKeyEvent.keyCode != android.view.KeyEvent.KEYCODE_BACK },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            CircularProgressIndicator(
                color = Teal,
                trackColor = Color.White.copy(alpha = 0.08f),
                strokeWidth = 4.dp,
                modifier = Modifier.size(64.dp),
            )
            Text(
                text = "جاري تجهيز الحلقة…",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary.copy(alpha = pulse),
            )
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(620.dp),
                )
            }
            GlowProgressBar(progress = null, modifier = Modifier.width(260.dp), height = 4.dp)
            Text(
                text = "اضغط زر الرجوع للإلغاء",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
            )
        }
    }
}

/** Compact glass pill for playback errors. */
@Composable
fun ErrorToast(message: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .padding(bottom = 40.dp)
            .clip(shape)
            .background(Color(0xF00F1A2E))
            .border(1.dp, Danger.copy(alpha = 0.55f), shape)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Danger, modifier = Modifier.size(22.dp))
        Text(text = message, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 2)
    }
}
