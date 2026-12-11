package app.thraize.yume.feature.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.components.AnimeCard
import app.thraize.yume.core.ui.components.breathing
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.domain.Anime

/** Nine grey-pastel cards, shown while the first page loads. */
@Composable
fun GridSkeleton(contentPadding: PaddingValues) {
    val c = Yume.colors
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        userScrollEnabled = false,
    ) {
        items(9) { i ->
            Box(
                Modifier.fillMaxWidth().height(170.dp).breathing()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.pastels[i % c.pastels.size]),
            )
        }
    }
}

/** A grid of covers that asks for more as the last few come into view. */
@Composable
fun AnimeGrid(
    items: List<Anime>,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpen: (Anime) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    onScrolled: () -> Unit = {},
) {
    val c = Yume.colors
    // Endless scroll: ask for more when the last few cards come into view.
    LaunchedEffect(state, items.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= items.size - 6) onLoadMore() }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling -> if (scrolling) onScrolled() }
    }
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(104.dp),
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(items, key = { it.id }) { anime ->
            AnimeCard(anime, modifier = Modifier.animateItem(), onClick = { onOpen(anime) })
        }
        if (loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(28.dp).breathing().clip(CircleShape).background(c.pastels[1]))
                }
            }
        }
    }
}
