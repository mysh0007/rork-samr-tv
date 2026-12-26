package com.mysh.turkish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.android.awaitFrame
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mysh.turkish.data.CatalogItem
import com.mysh.turkish.ui.components.EmptyState
import com.mysh.turkish.ui.components.FocusableSurface
import com.mysh.turkish.ui.components.GlowProgressBar
import com.mysh.turkish.ui.components.SectionHeader
import com.mysh.turkish.ui.components.Shimmer
import com.mysh.turkish.ui.theme.Danger
import com.mysh.turkish.ui.theme.TextSecondary

/**
 * Five-column grid with automatic infinite pagination: when the reader gets
 * within a few rows of the end, `onLoadMore` fires for the next page.
 */
@Composable
fun ContentGridScreen(
    title: String,
    items: List<CatalogItem>,
    loading: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenDetails: (CatalogItem) -> Unit,
    onPlay: (CatalogItem) -> Unit,
    isEpisodeGrid: Boolean,
    onRemove: ((CatalogItem) -> Unit)? = null,
    onEmptied: (() -> Unit)? = null,
) {
    val gridState = rememberLazyGridState()
    val shown = remember(items, items.size) { items.distinctBy { it.id } }
    val requesters = remember { HashMap<String, FocusRequester>() }
    var pendingFocusId by remember { mutableStateOf<String?>(null) }
    var removedSomething by remember { mutableStateOf(false) }

    // After a removal, keep focus inside the grid on the nearest card instead of
    // letting it fall back to the rail (whose OK key-up would open «الرئيسية»).
    LaunchedEffect(pendingFocusId, shown.size) {
        val id = pendingFocusId ?: return@LaunchedEffect
        val index = shown.indexOfFirst { it.id == id }
        if (index < 0) { pendingFocusId = null; return@LaunchedEffect }
        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
        awaitFrame()
        runCatching { requesters[id]?.requestFocus() }
        pendingFocusId = null
    }
    LaunchedEffect(shown.isEmpty(), removedSomething) {
        if (shown.isEmpty() && removedSomething) {
            awaitFrame()
            onEmptied?.invoke()
        }
    }
    val removeAndRefocus: ((CatalogItem) -> Unit)? = onRemove?.let { remove ->
        { item ->
            val index = shown.indexOfFirst { it.id == item.id }
            val target = shown.getOrNull(index + 1) ?: shown.getOrNull(index - 1)
            pendingFocusId = target?.id
            removedSomething = true
            remove(item)
        }
    }
    val lastVisible by remember {
        derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    val shouldLoadMore = hasMore && !loading && lastVisible >= items.size - 10
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 44.dp, end = 44.dp, top = 30.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeader(
                title = title,
                trailing = if (shown.isNotEmpty()) "${shown.size}" else null,
                modifier = Modifier.weight(1f),
            )
            if (loading && shown.isNotEmpty()) {
                Text("جارٍ التحميل", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            if (onRemove != null && shown.isNotEmpty()) {
                Text(
                    "للحذف: اضغط مطولاً على زر الموافقة فوق أي عنصر",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary.copy(alpha = 0.7f),
                )
            }
        }

        when {
            shown.isEmpty() && loading -> GridSkeleton(isEpisodeGrid)
            shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val (icon, heading, hint) = emptyCopy(title)
                EmptyState(icon = icon, title = heading, message = hint)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(shown, key = { _, item -> item.id }) { _, item ->
                    val requester = requesters.getOrPut(item.id) { FocusRequester() }
                    Box(Modifier.focusRequester(requester)) {
                        if (isEpisodeGrid) {
                            EpisodeCard(
                                item = item,
                                onClick = { onPlay(item) },
                                fillCell = true,
                                onLongClick = removeAndRefocus?.let { remove -> { remove(item) } },
                            )
                        } else {
                            SeriesCard(
                                item = item,
                                onClick = { onOpenDetails(item) },
                                fillCell = true,
                                onLongClick = removeAndRefocus?.let { remove -> { remove(item) } },
                            )
                        }
                    }
                }
                if (hasMore && loading) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                            GlowProgressBar(progress = null, modifier = Modifier.fillMaxWidth(0.3f), height = 5.dp)
                        }
                    }
                }
            }
        }
    }
}

private fun emptyCopy(title: String): Triple<androidx.compose.ui.graphics.vector.ImageVector, String, String> =
    when {
        title.contains("المفضلة") -> Triple(
            Icons.Filled.Favorite,
            "لا توجد مفضلات بعد",
            "افتح أي مسلسل واضغط «أضف للمفضلة» ليظهر هنا.",
        )
        title.contains("متابعة") -> Triple(
            Icons.Filled.History,
            "لم تبدأ أي حلقة بعد",
            "الحلقات التي تشاهدها ستظهر هنا لتكمل من حيث توقفت.",
        )
        else -> Triple(
            Icons.Filled.Movie,
            "لا يوجد محتوى حالياً",
            "تحقق من اتصالك بالإنترنت ثم حاول مجدداً بعد قليل.",
        )
    }

@Composable
private fun GridSkeleton(isEpisodeGrid: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(6) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shimmer(
                            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                        )
                    }
                }
            }
        }
    }
}
