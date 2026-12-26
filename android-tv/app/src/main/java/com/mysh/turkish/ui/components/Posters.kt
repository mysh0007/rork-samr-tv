package com.mysh.turkish.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.mysh.turkish.data.PosterShape
import com.mysh.turkish.data.TvImageLoader
import com.mysh.turkish.ui.theme.Surface
import com.mysh.turkish.ui.theme.Teal

/**
 * Shared poster/backdrop image: fixed decode size per shape, no crossfade,
 * soft teal dot on failure — never a broken-image icon.
 */
@Composable
fun PosterImage(
    url: String?,
    modifier: Modifier = Modifier,
    shape: PosterShape = PosterShape.PORTRAIT,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = TvImageLoader.request(context, url, shape),
        imageLoader = TvImageLoader.loader,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(Surface),
        loading = { Shimmer(Modifier.fillMaxSize()) },
        error = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Surface, Surface.copy(alpha = 0.6f))
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(30.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(Teal.copy(alpha = 0.45f), Color(0xFF2563EB).copy(alpha = 0.45f))
                            ),
                            RoundedCornerShape(50),
                        )
                )
            }
        },
    )
}
