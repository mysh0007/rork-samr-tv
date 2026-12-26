package com.mysh.turkish.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mysh.turkish.data.CatalogItem
import com.mysh.turkish.data.HomeData
import com.mysh.turkish.data.PosterShape
import com.mysh.turkish.data.WatchProgress
import com.mysh.turkish.ui.components.Chip
import com.mysh.turkish.ui.components.FocusableSurface
import com.mysh.turkish.ui.components.PosterImage
import com.mysh.turkish.ui.components.SamrButton
import com.mysh.turkish.ui.components.SectionHeader
import com.mysh.turkish.ui.components.Shimmer
import com.mysh.turkish.ui.components.ThinProgress
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.Night
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private const val HERO_INTERVAL_MS = 7000L

@Composable
fun HomeScreen(
    data: HomeData,
    loading: Boolean,
    progressList: List<WatchProgress>,
    onOpenDetails: (CatalogItem) -> Unit,
    onPlay: (CatalogItem) -> Unit,
    resolveBackdrop: (suspend (CatalogItem) -> String?)? = null,
) {
    if (loading && data.latestEpisodes.isEmpty() && data.latestSeries.isEmpty()) {
        HomeSkeleton()
        return
    }
    val heroItems = remember(data) {
        data.latestSeries.take(6).ifEmpty { listOfNotNull(data.hero) }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Night),
        verticalArrangement = Arrangement.spacedBy(26.dp),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        if (heroItems.isNotEmpty()) {
            item(key = "hero") {
                HeroCarousel(
                    items = heroItems,
                    latestEpisodes = data.latestEpisodes,
                    onPlay = onPlay,
                    onDetails = onOpenDetails,
                    resolveBackdrop = resolveBackdrop,
                )
            }
        }
        if (progressList.isNotEmpty()) {
            item(key = "continue") {
                WideSection(title = "متابعة المشاهدة", items = progressList, key = { it.episodeId }) { progress ->
                    ContinueCard(progress = progress, onClick = { onPlay(progress.asItem()) })
                }
            }
        }
        if (data.latestEpisodes.isNotEmpty()) {
            item(key = "episodes") {
                WideSection(title = "أحدث الحلقات", items = data.latestEpisodes, key = { it.id }) { item ->
                    EpisodeCard(item = item, onClick = { onPlay(item) })
                }
            }
        }
        if (data.latestSeries.isNotEmpty()) {
            item(key = "series") {
                WideSection(title = "أحدث المسلسلات", items = data.latestSeries, key = { it.id }) { item ->
                    SeriesCard(item = item, onClick = { onOpenDetails(item) })
                }
            }
        }
    }
}

/** "مسلسل X مدبلج الحلقة 12" -> "X مدبلج" */
fun cleanSeriesName(title: String): String {
    var t = title.trim()
    t = t.replace(Regex("""\s*[-–|]?\s*الحلقة\s*\d+.*$"""), "")
    t = t.replace(Regex("""^(مسلسل|المسلسل)\s+"""), "")
    return t.trim().ifBlank { title.trim() }
}

/**
 * Rotating cinematic hero. Only imagery and copy crossfade; the buttons are
 * static so D-pad focus never gets lost while the banner advances.
 */
@Composable
fun HeroCarousel(
    items: List<CatalogItem>,
    latestEpisodes: List<CatalogItem>,
    onPlay: (CatalogItem) -> Unit,
    onDetails: (CatalogItem) -> Unit,
    resolveBackdrop: (suspend (CatalogItem) -> String?)?,
) {
    var index by remember(items) { mutableIntStateOf(0) }
    val backdrops = remember { mutableStateMapOf<String, String>() }
    // التدوير التلقائي يتوقف أثناء تنقّل المستخدم داخل الهيرو حتى لا يشتّته
    var held by remember { mutableStateOf(false) }

    LaunchedEffect(items, held) {
        if (items.size < 2) return@LaunchedEffect
        while (true) {
            delay(HERO_INTERVAL_MS)
            if (!held) index = (index + 1) % items.size
        }
    }
    LaunchedEffect(items, index, resolveBackdrop) {
        val resolver = resolveBackdrop ?: return@LaunchedEffect
        for (i in listOf(index, (index + 1) % items.size)) {
            val it = items.getOrNull(i) ?: continue
            if (backdrops.containsKey(it.id)) continue
            val b = runCatching { resolver(it) }.getOrNull()
            backdrops[it.id] = b ?: (it.backdrop ?: it.poster).orEmpty()
        }
    }

    val current = items[index.coerceIn(0, items.lastIndex)]
    val latestFor = { item: CatalogItem ->
        val name = cleanSeriesName(item.title)
        latestEpisodes.firstOrNull { cleanSeriesName(it.title) == name }
    }

    Box(modifier = Modifier.fillMaxWidth().height(400.dp)) {
        Crossfade(targetState = current, animationSpec = tween(900), label = "heroBg") { item ->
            val url = backdrops[item.id]?.takeIf { it.isNotBlank() } ?: item.backdrop ?: item.poster
            PosterImage(url = url, shape = PosterShape.HERO, modifier = Modifier.fillMaxSize())
        }
        // reading-side scrim (start = right in RTL)
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Night.copy(alpha = 0.97f),
                    0.42f to Night.copy(alpha = 0.78f),
                    0.75f to Night.copy(alpha = 0.25f),
                    1f to Night.copy(alpha = 0.35f),
                )
            )
        )
        Box(
            Modifier.fillMaxWidth().height(90.dp)
                .background(Brush.verticalGradient(listOf(Night.copy(alpha = 0.7f), Color.Transparent)))
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Night.copy(alpha = 0.9f), Night)))
        )

        Row(
            modifier = Modifier.fillMaxSize().padding(start = 44.dp, end = 52.dp, top = 34.dp, bottom = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Crossfade(targetState = current, animationSpec = tween(600), label = "heroText") { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(text = "جديد على SAMR TV", accent = true)
                            latestFor(item)?.episode_number?.let { Chip(text = "الحلقة $it", background = Night.copy(alpha = 0.6f)) }
                        }
                        Text(
                            text = cleanSeriesName(item.title),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.overview?.takeIf { it.isNotBlank() }
                                ?: "تابع أحدث الحلقات المدبلجة والمترجمة بجودة عالية، مباشرة على شاشتك.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.onFocusEvent { held = it.hasFocus },
                ) {
                    SamrButton(
                        label = "شاهد الآن",
                        icon = Icons.Filled.PlayArrow,
                        primary = true,
                        onClick = {
                            val ep = latestFor(current)
                            if (ep != null) onPlay(ep) else onDetails(current)
                        },
                    )
                    SamrButton(
                        label = "التفاصيل",
                        icon = Icons.AutoMirrored.Filled.List,
                        primary = false,
                        onClick = { onDetails(current) },
                    )
                }
            }
            Spacer(Modifier.width(36.dp))
            // crisp poster on the far side
            Crossfade(targetState = current, animationSpec = tween(700), label = "heroPoster") { item ->
                Box(
                    Modifier
                        .width(196.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                ) {
                    PosterImage(url = item.poster, shape = PosterShape.PORTRAIT, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun <T> WideSection(
    title: String,
    items: List<T>,
    key: (T) -> String,
    content: @Composable (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = title,
            trailing = null,
            modifier = Modifier.padding(horizontal = 44.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 12.dp),
        ) {
            itemsIndexed(items, key = { index, item -> "$index:${key(item)}" }) { _, item -> content(item) }
        }
    }
}

@Composable
fun ContinueCard(progress: WatchProgress, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val fraction = if (progress.durationMs > 0) {
        (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f)
    } else 0f
    FocusableSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.width(168.dp).aspectRatio(2f / 3f),
    ) { focused ->
        PosterImage(url = progress.poster, shape = PosterShape.PORTRAIT, modifier = Modifier.fillMaxSize())
        PosterOverlays(
            episode = progress.episodeNumber,
            title = cleanSeriesName(progress.title),
            focused = focused,
            bottomPadding = 10.dp,
        )
        ThinProgress(fraction = fraction, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** Portrait episode poster: number on top, series name at the bottom, both inside the art. */
@Composable
fun EpisodeCard(item: CatalogItem, onClick: () -> Unit, fillCell: Boolean = false, onLongClick: (() -> Unit)? = null) {
    FocusableSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = if (fillCell) Modifier.fillMaxWidth().aspectRatio(2f / 3f)
        else Modifier.width(168.dp).aspectRatio(2f / 3f),
    ) { focused ->
        PosterImage(url = item.poster ?: item.backdrop, shape = PosterShape.PORTRAIT, modifier = Modifier.fillMaxSize())
        PosterOverlays(
            episode = item.episode_number
                ?: Regex("""الحلقة\s*(\d+)""").find(item.title)?.groupValues?.getOrNull(1)?.toIntOrNull(),
            title = cleanSeriesName(item.title),
            focused = focused,
        )
    }
}

/** Portrait series poster with its name inside the art. */
@Composable
fun SeriesCard(item: CatalogItem, onClick: () -> Unit, fillCell: Boolean = false, onLongClick: (() -> Unit)? = null) {
    FocusableSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = if (fillCell) Modifier.fillMaxWidth().aspectRatio(2f / 3f)
        else Modifier.width(168.dp).aspectRatio(2f / 3f),
    ) { focused ->
        PosterImage(url = item.poster ?: item.backdrop, shape = PosterShape.PORTRAIT, modifier = Modifier.fillMaxSize())
        PosterOverlays(
            episode = item.episode_number,
            title = cleanSeriesName(item.title),
            focused = focused,
            showPlay = false,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.PosterOverlays(
    episode: Int?,
    title: String,
    focused: Boolean,
    showPlay: Boolean = true,
    bottomPadding: androidx.compose.ui.unit.Dp = 12.dp,
) {
    if (episode != null) {
        // soft black fade so the number reads on any poster
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.34f)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.82f),
                        0.45f to Color.Black.copy(alpha = 0.42f),
                        1f to Color.Transparent,
                    )
                )
        )
        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(FocusGradient)
                    .padding(horizontal = 8.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = episode.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                text = "الحلقة",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .fillMaxHeight(0.46f)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.94f))))
    )
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 20.sp),
        color = if (focused) Color.White else TextPrimary.copy(alpha = 0.95f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 12.dp, end = 12.dp, bottom = bottomPadding),
    )
    if (showPlay) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer { alpha = if (focused) 1f else 0f }
                .size(50.dp)
                .clip(CircleShape)
                .background(FocusGradient),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
    if (focused) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(FocusGradient)
        )
    }
}

@Composable
private fun HomeSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.background(Night)) {
        Box(Modifier.fillMaxWidth().height(400.dp)) {
            Shimmer(Modifier.fillMaxSize(), shape = RoundedCornerShape(0.dp))
            Column(
                Modifier.align(Alignment.CenterStart).padding(start = 44.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Shimmer(Modifier.width(140.dp).height(24.dp), shape = RoundedCornerShape(50))
                Shimmer(Modifier.width(380.dp).height(44.dp))
                Shimmer(Modifier.width(320.dp).height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Shimmer(Modifier.width(150.dp).height(46.dp))
                    Shimmer(Modifier.width(130.dp).height(46.dp))
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 44.dp),
        ) {
            Shimmer(Modifier.width(160.dp).height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(6) { Shimmer(Modifier.width(168.dp).height(252.dp)) }
            }
        }
    }
}

private fun WatchProgress.asItem(): CatalogItem = CatalogItem(
    id = episodeId,
    title = title,
    poster = poster,
    series_id = seriesId,
    season = season,
    episode_number = episodeNumber,
)
