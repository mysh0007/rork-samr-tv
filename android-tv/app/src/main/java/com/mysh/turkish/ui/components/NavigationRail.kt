package com.mysh.turkish.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mysh.turkish.ui.theme.Blue
import com.mysh.turkish.ui.theme.Hairline
import com.mysh.turkish.ui.theme.Teal
import com.mysh.turkish.ui.theme.TextSecondary

data class RailItem(
    val label: String,
    val icon: ImageVector,
)

private val RAIL_WIDTH = 76.dp

/**
 * Icons-only side rail with a fixed 76dp width: it never expands, so the
 * content beside it is never re-laid out. The active section carries a
 * teal→blue fill and a white pill; the focused one gets a white focus ring and
 * a soft 1.04 lift. Labels live only in the accessibility description.
 */
@Composable
fun SamrNavigationRail(
    items: List<RailItem>,
    selectedIndex: Int,
    focusedIndex: Int?,
    onItemFocused: (Int) -> Unit,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedFocusRequester: FocusRequester? = null,
) {
    Box(
        modifier = modifier
            .width(RAIL_WIDTH)
            .fillMaxHeight()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF070E1C), Color(0xFF0A1426), Color(0xFF060C18)))
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandMark(size = 34.dp)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .width(40.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Teal, Color.Transparent)))
            )
            Spacer(Modifier.height(22.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items.forEachIndexed { index, item ->
                    RailIcon(
                        label = item.label,
                        icon = item.icon,
                        selected = index == selectedIndex,
                        focusRequester = if (index == selectedIndex) selectedFocusRequester else null,
                        onFocusChange = { has -> if (has) onItemFocused(index) },
                        onClick = { onItemSelected(index) },
                    )
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(1.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Hairline, Teal.copy(alpha = 0.18f), Hairline, Color.Transparent))
                )
        )
    }
}

@Composable
private fun RailIcon(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onFocusChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    var hasFocus by remember { mutableStateOf(false) }
    val armed = remember { booleanArrayOf(false) }
    val lift by animateFloatAsState(if (hasFocus) 1f else 0f, tween(140), label = "railFocus")
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(50.dp)
            .graphicsLayer {
                val s = 1f + 0.04f * lift
                scaleX = s; scaleY = s
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                hasFocus = it.isFocused
                if (!it.isFocused) armed[0] = false
                onFocusChange(it.isFocused)
            }
            .onPreviewKeyEvent { e -> confirmKeyGuard(e, armed) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() }
            .semantics { contentDescription = label }
            .clip(shape)
            .background(
                when {
                    selected -> Brush.linearGradient(listOf(Teal, Blue))
                    else -> Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.12f * lift), Color.White.copy(alpha = 0.05f * lift))
                    )
                }
            )
            .then(
                if (hasFocus) Modifier.border(2.dp, Color.White, shape) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                selected -> Color.White
                hasFocus -> Teal
                else -> TextSecondary
            },
            modifier = Modifier.size(24.dp),
        )
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 3.dp)
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
            )
        }
    }
}
