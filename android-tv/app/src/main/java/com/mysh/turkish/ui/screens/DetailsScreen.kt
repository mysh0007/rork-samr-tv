package com.mysh.turkish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.NewReleases
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mysh.turkish.data.CatalogItem
import com.mysh.turkish.data.PosterShape
import com.mysh.turkish.data.SeriesDetails
import com.mysh.turkish.data.WatchProgress
import com.mysh.turkish.ui.components.Chip
import com.mysh.turkish.ui.components.FocusableSurface
import com.mysh.turkish.ui.components.PosterImage
import com.mysh.turkish.ui.components.SamrButton
import com.mysh.turkish.ui.components.SectionHeader
import com.mysh.turkish.ui.components.Shimmer
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.Night
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextMuted
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

/**
 * Series details: the series' own wide backdrop, sharp and full-bleed behind
 * the header, framed poster, and a six-column grid of episode tiles. Focus
 * lands on the play button as soon as the page opens.
 */
@Composable
fun DetailsScreen(
    details: SeriesDetails?,
    loading: Boolean,
    progressOf: (String) -> WatchProgress?,
    isFavorite: (String) -> Boolean,
    onToggleFavorite: (CatalogItem) -> Unit,
    onPlayEpisode: (CatalogItem) -> Unit,
) {
    if (loading || details == null) {
        Box(Modifier.fillMaxSize().background(Night)) {
            if (loading) DetailsSkeleton() else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("تعذّر تحميل تفاصيل المسلسل", style = MaterialTheme.typography.titleLarge, color = TextSecondary)
            }
        }
        return
    }
    val series = details.series
    val episodes = remember(details) {
        details.episodes.sortedWith(compareBy(nullsLast()) { it.episode_number })
    }
    var favorite by remember(series.id) { mutableStateOf(isFavorite(series.id)) }
    val resume = episodes.firstOrNull { ep ->
        progressOf(ep.id)?.let { it.durationMs > 0 && it.positionMs < it.durationMs * 0.95f } == true
    }
    val latest = episodes.lastOrNull()
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(details) {
        delay(120)
        runCatching { playFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        // ---- full-bleed series backdrop ----
        PosterImage(
            url = series.backdrop ?: series.poster,
            shape = PosterShape.HERO,
            modifier = Modifier.fillMaxWidth().height(470.dp),
        )
        Box(
            Modifier.fillMaxWidth().height(470.dp).background(
                Brush.horizontalGradient(
                    0f to Night.copy(alpha = 0.96f),
                    0.45f to Night.copy(alpha = 0.72f),
                    1f to Night.copy(alpha = 0.20f),
                )
            )
        )
        Box(
            Modifier.fillMaxWidth().height(470.dp).background(
                Brush.verticalGradient(
                    0f to Night.copy(alpha = 0.45f),
                    0.35f to Color.Transparent,
                    0.75f to Night.copy(alpha = 0.85f),
                    1f to Night,
                )
            )
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            state = rememberLazyGridState(),
            contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 40.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                    ) {
                        PosterImage(
                            url = series.poster,
                            shape = PosterShape.PORTRAIT,
                            modifier = Modifier.width(200.dp).height(300.dp),
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = cleanSeriesName(series.title),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (episodes.isNotEmpty()) Chip(text = "${episodes.size} حلقة", accent = true)
                            latest?.episode_number?.let { Chip(text = "آخر حلقة: $it", background = Night.copy(alpha = 0.6f)) }
                            if (series.year != null) Chip(text = "${series.year}")
                            series.genres.take(3).forEach { Chip(text = it) }
                        }
                        if (!series.overview.isNullOrBlank()) {
                            Text(
                                text = series.overview,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 640.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            SamrButton(
                                label = when {
                                    resume != null -> "تابع الحلقة ${resume.episode_number ?: ""}".trim()
                                    else -> "شاهد من البداية"
                                },
                                icon = Icons.Filled.PlayArrow,
                                primary = true,
                                enabled = episodes.isNotEmpty(),
                                focusRequester = playFocus,
                                onClick = { (resume ?: episodes.firstOrNull())?.let(onPlayEpisode) },
                            )
                            if (latest != null && latest != episodes.firstOrNull()) {
                                SamrButton(
                                    label = "أحدث حلقة ${latest.episode_number ?: ""}".trim(),
                                    icon = Icons.Filled.NewReleases,
                                    primary = false,
                                    onClick = { onPlayEpisode(latest) },
                                )
                            }
                            SamrButton(
                                label = if (favorite) "في المفضلة" else "أضف للمفضلة",
                                icon = if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                primary = false,
                                onClick = {
                                    onToggleFavorite(series)
                                    favorite = !favorite
                                },
                            )
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "episodesHeader") {
                SectionHeader(
                    title = "الحلقات",
                    trailing = if (episodes.isEmpty()) null else "${episodes.size}",
                    modifier = Modifier.padding(top = 26.dp, bottom = 4.dp),
                )
            }
            if (episodes.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Text(
                        text = "لا توجد حلقات متاحة حالياً",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                    )
                }
            }
            itemsIndexed(episodes, key = { i, e -> "$i:${e.id}" }) { index, episode ->
                val progress = progressOf(episode.id)
                val fraction = progress?.let {
                    if (it.durationMs > 0) (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) else 0f
                } ?: 0f
                EpisodeTile(
                    number = episode.episode_number ?: (index + 1),
                    season = episode.season,
                    fraction = fraction,
                    watched = fraction >= 0.95f,
                    onClick = { onPlayEpisode(episode) },
                )
            }
        }
    }
}

@Composable
private fun EpisodeTile(
    number: Int,
    season: Int?,
    fraction: Float,
    watched: Boolean,
    onClick: () -> Unit,
) {
    FocusableSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(88.dp),
        shape = RoundedCornerShape(16.dp),
    ) { focused ->
        if (focused) {
            Box(Modifier.matchParentSize().background(FocusGradient))
        }
        Column(
            modifier = Modifier.matchParentSize().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (season != null) "الموسم $season" else "حلقة",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (focused) Color.White.copy(alpha = 0.85f) else TextMuted,
                )
                when {
                    watched -> Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (focused) Color.White else Teal,
                        modifier = Modifier.size(18.dp),
                    )
                    focused -> Box(
                        Modifier.size(24.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text(
                text = number.toString().padStart(2, '0'),
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = if (focused) Color.White else if (watched) TextSecondary else TextPrimary,
                maxLines = 1,
            )
        }
        if (fraction > 0.01f && !watched) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .background(if (focused) Brush.linearGradient(listOf(Color.White, Color.White)) else FocusGradient)
                )
            }
        }
    }
}

@Composable
private fun DetailsSkeleton() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Shimmer(Modifier.width(190.dp).height(285.dp), shape = RoundedCornerShape(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
                Shimmer(Modifier.width(380.dp).height(42.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { Shimmer(Modifier.width(70.dp).height(24.dp), shape = RoundedCornerShape(50)) }
                }
                Shimmer(Modifier.width(520.dp).height(16.dp))
                Shimmer(Modifier.width(460.dp).height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Shimmer(Modifier.width(150.dp).height(46.dp))
                    Shimmer(Modifier.width(150.dp).height(46.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6) { Shimmer(Modifier.weight(1f).height(88.dp), shape = RoundedCornerShape(16.dp)) }
        }
    }
}

