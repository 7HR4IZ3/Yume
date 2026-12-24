package app.thraize.yume.feature.browse

import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.PullToRefresh
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A row opened as a page: back button, its name, and an endless grid. */
@Composable
fun BrowseScreen(
    spec: BrowseSpec,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
    viewModel: BrowseViewModel = koinViewModel(key = spec.toString()) { parametersOf(spec) },
) {
    val c = Yume.colors
    val ui by viewModel.state.collectAsState()
    val padding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 60.dp)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!LocalDesktop.current) RoundIconButton(YumeIcons.ChevronLeft, "Back", onBack)
            Text(spec.title, style = YumeType.screenTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PullToRefresh(refreshing = ui.loading && ui.items.isNotEmpty(), onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
            when {
                ui.loading -> GridSkeleton(padding)
                ui.error -> EmptyState(
                    icon = YumeIcons.CloudOff,
                    title = "Can't reach AniList",
                    hint = "Check your connection and try again.",
                    tint = c.pastels[5],
                    modifier = Modifier.padding(top = 60.dp),
                    action = { PillButton(onClick = viewModel::reload, text = "Retry", icon = YumeIcons.Refresh) },
                )
                ui.items.isEmpty() -> EmptyState(icon = YumeIcons.Search, title = "Nothing here", hint = "Try another list.", modifier = Modifier.padding(top = 60.dp))
                else -> AnimeGrid(
                    items = ui.items,
                    loadingMore = ui.loadingMore,
                    onLoadMore = viewModel::loadMore,
                    onOpen = { onOpenAnime(it.id) },
                    contentPadding = padding,
                )
            }
        }
    }
}
