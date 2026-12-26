package com.mysh.turkish.ui.player

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.mysh.turkish.data.PENDING_HEADER
import com.mysh.turkish.data.StreamServer
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.Danger
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private const val ZONE_SEEK = 0
private const val ZONE_BUTTONS = 1
private const val BTN_REWIND = 0
private const val BTN_PLAY = 1
private const val BTN_FORWARD = 2
private const val BTN_SERVERS = 3

/**
 * Native Media3 player driven entirely by one focus target, so the remote
 * never loses focus: any key wakes the controls, ←/→ seek on the progress
 * bar or move between buttons, OK activates, Back hides the controls first.
 * Failing servers fall over to the next one; servers not yet resolved are
 * prepared on demand through [resolveServer].
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    title: String,
    servers: List<StreamServer>,
    startServerIndex: Int = 0,
    startPositionMs: Long = 0,
    hasNext: Boolean = false,
    hasPrevious: Boolean = false,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onEnded: () -> Unit,
    onNextEpisode: (() -> Unit)?,
    onPreviousEpisode: (() -> Unit)?,
    onServersExhausted: () -> Unit,
    onBack: () -> Unit,
    resolveServer: (suspend (StreamServer) -> StreamServer?)? = null,
    onPlaybackError: ((StreamServer, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootFocus = remember { FocusRequester() }

    val serverList = remember(servers) { servers.toMutableStateList() }
    var serverIndex by remember(servers) { mutableIntStateOf(startServerIndex.coerceIn(0, (servers.size - 1).coerceAtLeast(0))) }
    var loadToken by remember { mutableIntStateOf(0) }
    var resumeAt by remember { mutableLongStateOf(startPositionMs) }

    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var preparingServer by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var zone by remember { mutableIntStateOf(ZONE_BUTTONS) }
    var button by remember { mutableIntStateOf(BTN_PLAY) }
    var pickerOpen by remember { mutableStateOf(false) }
    var pickerIndex by remember { mutableIntStateOf(0) }
    var interaction by remember { mutableIntStateOf(0) }

    var positionMs by remember { mutableLongStateOf(startPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }

    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            // Start after 1.5s of buffer (3s after a rebuffer) instead of the 2.5s/5s defaults.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
                    .build()
            )
            .build()
    }

    fun play(server: StreamServer, at: Long) {
        val item = MediaItem.Builder()
            .setUri(server.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        val headers = server.headers.filterKeys { it != PENDING_HEADER }.toMutableMap()
        if (headers.keys.none { it.equals("Origin", true) }) {
            headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value?.let { ref ->
                runCatching { android.net.Uri.parse(ref) }.getOrNull()?.let { u ->
                    if (u.scheme != null && u.host != null) headers["Origin"] = "${u.scheme}://${u.host}"
                }
            }
        }
        val ua = headers["User-Agent"] ?: "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Safari/537.36"
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(25_000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
        val lower = server.url.lowercase()
        val source = if (lower.contains(".m3u8") || lower.contains("/hls") || lower.contains("master") || lower.contains("playlist")) {
            HlsMediaSource.Factory(http).setAllowChunklessPreparation(true).createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(http).createMediaSource(item)
        }
        player.setMediaSource(source, at)
        player.prepare()
        player.playWhenReady = true
        playing = true
    }

    fun switchTo(index: Int, keepPosition: Boolean) {
        if (index !in serverList.indices) return
        resumeAt = if (keepPosition) player.currentPosition.coerceAtLeast(0) else resumeAt
        serverIndex = index
        loadToken++
    }

    // Load (and resolve on demand) the current server.
    LaunchedEffect(serverIndex, loadToken) {
        val idx = serverIndex
        var server = serverList.getOrNull(idx) ?: run { onServersExhausted(); return@LaunchedEffect }
        if (server.headers.containsKey(PENDING_HEADER)) {
            preparingServer = true
            player.stop()
            val resolved = runCatching { resolveServer?.invoke(server) }.getOrNull()
            preparingServer = false
            if (resolved == null || resolved.headers.containsKey(PENDING_HEADER)) {
                if (idx + 1 < serverList.size) {
                    notice = "تعذّر ${server.name}، جاري التبديل…"
                    serverIndex = idx + 1
                } else {
                    onServersExhausted()
                }
                return@LaunchedEffect
            }
            serverList[idx] = resolved
            server = resolved
        }
        play(server, resumeAt)
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) buffering = false
            }

            override fun onPlayerError(error: PlaybackException) {
                serverList.getOrNull(serverIndex)?.let { failed ->
                    var cause: Throwable? = error.cause
                    var http: Int? = null
                    while (cause != null && http == null) {
                        if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) http = cause.responseCode
                        cause = cause.cause
                    }
                    runCatching { onPlaybackError?.invoke(failed, "${error.errorCodeName}${if (http != null) " http=$http" else ""}") }
                }
                resumeAt = player.currentPosition.coerceAtLeast(resumeAt)
                if (serverIndex + 1 < serverList.size) {
                    notice = "تعذّر ${serverList[serverIndex].name}، جاري التبديل…"
                    serverIndex += 1
                } else {
                    onServersExhausted()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // UI ticker + progress persistence.
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0)
            durationMs = player.duration.takeIf { it > 0 } ?: 0L
            bufferedMs = player.bufferedPosition.coerceAtLeast(0)
            if (++tick % 10 == 0 && durationMs > 0) onProgress(positionMs, durationMs)
            delay(500)
        }
    }

    // Auto-hide controls while playing.
    LaunchedEffect(interaction, controlsVisible, playing, pickerOpen) {
        if (controlsVisible && playing && !pickerOpen) {
            delay(5_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_500)
            notice = null
        }
    }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }

    fun togglePlay() {
        playing = !playing
        player.playWhenReady = playing
    }

    fun seekBy(delta: Long) {
        val dur = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (player.currentPosition + delta).coerceIn(0, dur)
        player.seekTo(target)
        positionMs = target
    }

    fun activate(btn: Int) {
        when (btn) {
            BTN_REWIND -> seekBy(-10_000)
            BTN_PLAY -> togglePlay()
            BTN_FORWARD -> seekBy(10_000)
            BTN_SERVERS -> {
                pickerIndex = serverIndex
                pickerOpen = true
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { event ->
                val key = event.key
                val isBack = key == Key.Back || key == Key.Escape
                if (event.type == KeyEventType.KeyUp) {
                    // Back on KeyUp only reaches the activity when we did not handle it.
                    return@onPreviewKeyEvent !isBack || pickerOpen || controlsVisible
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interaction++

                if (pickerOpen) {
                    when (key) {
                        Key.DirectionUp -> pickerIndex = (pickerIndex - 1).coerceAtLeast(0)
                        Key.DirectionDown -> pickerIndex = (pickerIndex + 1).coerceAtMost(serverList.size - 1)
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            pickerOpen = false
                            if (pickerIndex != serverIndex) switchTo(pickerIndex, keepPosition = true)
                        }
                        Key.Back, Key.Escape -> pickerOpen = false
                        else -> {}
                    }
                    return@onPreviewKeyEvent true
                }

                when (key) {
                    Key.MediaPlayPause -> { togglePlay(); controlsVisible = true; return@onPreviewKeyEvent true }
                    Key.MediaPlay -> { if (!playing) togglePlay(); return@onPreviewKeyEvent true }
                    Key.MediaPause -> { if (playing) togglePlay(); controlsVisible = true; return@onPreviewKeyEvent true }
                    Key.MediaFastForward -> { seekBy(30_000); controlsVisible = true; return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { seekBy(-30_000); controlsVisible = true; return@onPreviewKeyEvent true }
                    Key.MediaNext -> {
                        val next = onNextEpisode
                        if (next != null && hasNext) next() else { seekBy(30_000); controlsVisible = true }
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaPrevious -> {
                        val prev = onPreviousEpisode
                        if (prev != null && hasPrevious) prev() else { player.seekTo(0); controlsVisible = true }
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaStop -> { onBack(); return@onPreviewKeyEvent true }
                    else -> {}
                }

                if (!controlsVisible) {
                    when (key) {
                        Key.DirectionLeft -> { seekBy(-10_000); zone = ZONE_SEEK }
                        Key.DirectionRight -> { seekBy(10_000); zone = ZONE_SEEK }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); zone = ZONE_BUTTONS; button = BTN_PLAY }
                        Key.DirectionUp, Key.DirectionDown -> { zone = ZONE_BUTTONS; button = BTN_PLAY }
                        Key.Back, Key.Escape -> return@onPreviewKeyEvent false
                        else -> return@onPreviewKeyEvent false
                    }
                    controlsVisible = true
                    return@onPreviewKeyEvent true
                }

                when (key) {
                    Key.DirectionUp -> zone = ZONE_SEEK
                    Key.DirectionDown -> zone = ZONE_BUTTONS
                    Key.DirectionLeft -> if (zone == ZONE_SEEK) seekBy(-10_000) else button = (button - 1).coerceAtLeast(0)
                    Key.DirectionRight -> if (zone == ZONE_SEEK) seekBy(10_000) else button = (button + 1).coerceAtMost(BTN_SERVERS)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (zone == ZONE_SEEK) togglePlay() else activate(button)
                    Key.Back, Key.Escape -> controlsVisible = false
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    keepScreenOn = true
                    setPlayer(player)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering || preparingServer) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(color = Teal, strokeWidth = 4.dp, modifier = Modifier.size(56.dp))
                if (preparingServer) {
                    Text("جاري تجهيز ${serverList.getOrNull(serverIndex)?.name ?: "السيرفر"}…", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            ControlsLayer(
                title = title,
                serverName = serverList.getOrNull(serverIndex)?.name,
                serverCount = serverList.size,
                playing = playing,
                positionMs = positionMs,
                durationMs = durationMs,
                bufferedMs = bufferedMs,
                zone = zone,
                button = button,
            )
        }

        AnimatedVisibility(
            visible = pickerOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            ServerPicker(servers = serverList, current = serverIndex, selected = pickerIndex)
        }

        notice?.let { msg ->
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE60F1A2E))
                    .border(1.dp, Danger.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(msg, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun ControlsLayer(
    title: String,
    serverName: String?,
    serverCount: Int,
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    zone: Int,
    button: Int,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.75f),
                    0.22f to Color.Transparent,
                    0.6f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.88f),
                )
            )
            .padding(horizontal = 48.dp, vertical = 32.dp),
    ) {
        // top: title + server
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (serverName != null) {
                Text(
                    text = if (serverCount > 1) "$serverName · $serverCount سيرفرات" else serverName,
                    style = MaterialTheme.typography.labelLarge,
                    color = Teal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Teal.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Media controls read left-to-right regardless of the app's RTL layout.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SeekBar(positionMs, durationMs, bufferedMs, focused = zone == ZONE_SEEK)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ControlButton(Icons.Filled.Replay10, "‎-10 ث", zone == ZONE_BUTTONS && button == BTN_REWIND)
                    Spacer(Modifier.width(18.dp))
                    ControlButton(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (playing) "إيقاف" else "تشغيل",
                        zone == ZONE_BUTTONS && button == BTN_PLAY,
                        big = true,
                    )
                    Spacer(Modifier.width(18.dp))
                    ControlButton(Icons.Filled.Forward10, "+10 ث", zone == ZONE_BUTTONS && button == BTN_FORWARD)
                    Spacer(Modifier.width(40.dp))
                    ControlButton(Icons.Filled.Dns, "السيرفرات", zone == ZONE_BUTTONS && button == BTN_SERVERS)
                }
                Text(
                    text = "← → للتقديم والترجيع  •  ↑ لشريط الوقت  •  OK للإيقاف",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, bufferedMs: Long, focused: Boolean) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(formatTime(positionMs), color = TextPrimary, style = MaterialTheme.typography.titleSmall)
        Box(
            Modifier
                .weight(1f)
                .height(if (focused) 10.dp else 6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.18f)),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(buffered).background(Color.White.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Brush.horizontalGradient(listOf(Teal, Blue))))
        }
        Text(formatTime(durationMs), color = TextSecondary, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, focused: Boolean, big: Boolean = false) {
    val size = if (big) 76.dp else 60.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (focused) FocusGradient else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f))))
                .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(if (big) 40.dp else 30.dp))
        }
        Text(label, color = if (focused) TextPrimary else TextSecondary, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun ServerPicker(servers: List<StreamServer>, current: Int, selected: Int) {
    Column(
        Modifier
            .padding(32.dp)
            .width(340.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF20B1528))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("اختر السيرفر", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
        Spacer(Modifier.height(4.dp))
        servers.forEachIndexed { i, s ->
            val focused = i == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (focused) FocusGradient else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.03f))))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.Dns, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(s.name, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (i == current) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = if (focused) Color.White else Teal, modifier = Modifier.size(20.dp))
            }
        }
        Text("OK للاختيار • رجوع للإغلاق", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
