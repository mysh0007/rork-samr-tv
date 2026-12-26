package com.mysh.turkish.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mysh.turkish.data.CatalogItem
import com.mysh.turkish.ui.components.EmptyState
import com.mysh.turkish.ui.components.GlowProgressBar
import com.mysh.turkish.ui.components.SectionHeader
import com.mysh.turkish.ui.components.Shimmer
import com.mysh.turkish.ui.theme.FocusGradient
import com.mysh.turkish.ui.theme.GlassBorder
import com.mysh.turkish.ui.theme.GlassBrush
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextPrimary
import com.mysh.turkish.ui.theme.TextSecondary

/** TV search: glass field tuned for the system keyboard, results in a 5-column grid. */
@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<CatalogItem>,
    searching: Boolean,
    onOpenDetails: (CatalogItem) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        GlassSearchField(
            query = query,
            onQueryChange = onQueryChange,
            focusRequester = focusRequester,
            modifier = Modifier.padding(start = 44.dp, end = 44.dp, top = 30.dp, bottom = 8.dp),
        )
        Box(Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 44.dp)) {
            if (searching) GlowProgressBar(progress = null, modifier = Modifier.fillMaxWidth(), height = 3.dp)
        }

        when {
            query.isBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = "ابحث في مكتبة SAMR TV",
                    message = "اكتب اسم المسلسل بالعربية أو بالإنجليزية وستظهر النتائج فوراً.",
                )
            }
            searching && results.isEmpty() -> SearchSkeleton()
            results.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Filled.SearchOff,
                    title = "لا توجد نتائج لـ «${query.trim()}»",
                    message = "جرّب كلمة أقصر أو تهجئة مختلفة للاسم.",
                )
            }
            else -> Column(Modifier.fillMaxSize()) {
                SectionHeader(
                    title = "النتائج",
                    trailing = "${results.size}",
                    modifier = Modifier.padding(start = 44.dp, end = 44.dp, top = 18.dp, bottom = 4.dp),
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(6),
                    contentPadding = PaddingValues(horizontal = 44.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(results, key = { index, item -> "$index:${item.id}" }) { _, item ->
                        SeriesCard(item = item, onClick = { onOpenDetails(item) }, fillCell = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "searchGlow")
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .shadow((18 * glow).dp, shape, ambientColor = Teal, spotColor = Teal)
            .clip(shape)
            .background(GlassBrush)
            .then(
                if (focused) Modifier.border(2.dp, FocusGradient, shape)
                else Modifier.border(1.dp, GlassBorder, shape)
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = if (focused) Teal else TextSecondary,
            modifier = Modifier.size(24.dp),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    "ابحث عن مسلسل أو حلقة…",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(Teal),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

@Composable
private fun SearchSkeleton() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(5) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shimmer(Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                        Shimmer(Modifier.fillMaxWidth(0.7f).height(14.dp))
                    }
                }
            }
        }
    }
}
