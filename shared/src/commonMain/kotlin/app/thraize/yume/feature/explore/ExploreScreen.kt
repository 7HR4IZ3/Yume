package app.thraize.yume.feature.explore

import app.thraize.yume.core.ui.components.ToolbarButton
import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.components.ScrollRow
import app.thraize.yume.core.ui.components.ChoiceChip
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.OptionLabel
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.PullToRefresh
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.components.SearchField
import app.thraize.yume.core.ui.components.SheetHost
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.todayYearMonth
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.Season
import app.thraize.yume.feature.browse.AnimeGrid
import app.thraize.yume.feature.browse.GridSkeleton
import app.thraize.yume.feature.home.HomeGenres
import org.koin.compose.viewmodel.koinViewModel

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ExploreScreen(
    modifier: Modifier = Modifier,
    viewModel: ExploreViewModel = koinViewModel(),
    /** True when the shell wants the keyboard up straight away (the Home search pill was tapped). */
    focusSearch: Boolean = false,
    onOpenAnime: (Int) -> Unit = {},
) {
    val ui by viewModel.state.collectAsState()
    val c = Yume.colors
    val gridState = rememberLazyGridState()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var showFilters by remember { mutableStateOf(false) }

    val desktop = LocalDesktop.current

    LaunchedEffect(focusSearch) { if (focusSearch && !desktop) runCatching { focus.requestFocus() } }
    // A new search (text, sort or filter) starts at the top; the grid keeps its scroll state through the skeleton.
    LaunchedEffect(ui.loading) { if (ui.loading) gridState.scrollToItem(0) }

    Box(modifier.fillMaxSize()) {
        PullToRefresh(
            refreshing = ui.loading && ui.items.isNotEmpty(),
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
            enabled = !showFilters,
            indicatorTop = 84.dp,
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (!desktop) Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchField(
                        value = ui.query,
                        onValueChange = viewModel::setQuery,
                        focus = focus,
                        onSearch = { focusManager.clearFocus() },
                        modifier = Modifier.weight(1f),
                    )
                    RoundIconButton(
                        icon = YumeIcons.Dice, contentDescription = "Surprise me",
                        onClick = { focusManager.clearFocus(); if (!ui.surprising) viewModel.surprise(onOpenAnime) },
                    )
                    val active = !ui.filters.isEmpty
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (active) c.accentSoft else c.surface)
                            .border(1.dp, if (active) c.accent else c.hairline, CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Filters") {
                                focusManager.clearFocus()
                                showFilters = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(YumeIcons.Tune, "Filters", tint = if (active) c.accent else c.ink, modifier = Modifier.size(22.dp))
                    }
                }
                // Recent searches: one tap runs it again. Only while the field is empty.
                if (ui.query.isEmpty() && ui.history.isNotEmpty()) {
                    ScrollRow(
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item(key = "recent-icon") { Icon(YumeIcons.Clock, "Recent searches", tint = c.inkSoft, modifier = Modifier.size(16.dp)) }
                        items(ui.history, key = { "h-$it" }) { q ->
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .background(c.surface)
                                    .border(1.dp, c.hairline, CircleShape)
                                    .clickable(role = Role.Button, onClickLabel = "Search $q") { viewModel.setQuery(q) }
                                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(q, style = YumeType.chip, color = c.ink, maxLines = 1)
                                Box(
                                    Modifier.size(22.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Forget $q") { viewModel.removeFromHistory(q) },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(YumeIcons.Close, "Forget $q", tint = c.inkSoft, modifier = Modifier.size(12.dp)) }
                            }
                        }
                        item(key = "recent-clear") {
                            Text(
                                "Clear",
                                style = YumeType.chip,
                                color = c.accent,
                                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { viewModel.clearHistory() }.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Top) {
                    ScrollRow(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ExploreSorts, key = { it.name }) { sort ->
                            ChoiceChip(sort.label, selected = sort == ui.sort, onClick = {
                                focusManager.clearFocus()
                                viewModel.setSort(sort)
                            })
                        }
                    }
                    // The desktop's search field is in the toolbar, so its two neighbours sit at the end of this row.
                    if (desktop) Row(Modifier.padding(end = 24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ToolbarButton(YumeIcons.Dice, "Surprise me") { if (!ui.surprising) viewModel.surprise(onOpenAnime) }
                        ToolbarButton(YumeIcons.Tune, if (ui.filters.isEmpty) "Filters" else "Filters · ${ui.filters.count}", active = !ui.filters.isEmpty) { showFilters = true }
                    }
                }

                val padding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 140.dp)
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
                    ui.items.isEmpty() -> EmptyState(
                        icon = YumeIcons.Search,
                        title = "No results",
                        hint = "Try a different title, sort or filter.",
                        modifier = Modifier.padding(top = 60.dp),
                    )
                    else -> AnimeGrid(
                        items = ui.items,
                        loadingMore = ui.loadingMore,
                        onLoadMore = viewModel::loadMore,
                        onOpen = { focusManager.clearFocus(); onOpenAnime(it.id) },
                        contentPadding = padding,
                        state = gridState,
                        // Starting to drag the results means the search is done: drop focus so the keyboard goes away.
                        onScrolled = { focusManager.clearFocus() },
                    )
                }
            }
        }

        var draft by remember(showFilters) { mutableStateOf(ui.filters) }
        SheetHost(
            visible = showFilters,
            onDismiss = { showFilters = false },
            footer = {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(onClick = { draft = ExploreFilters() }, text = "Reset", filled = false, modifier = Modifier.weight(1f))
                    PillButton(
                        onClick = { viewModel.setFilters(draft); showFilters = false },
                        text = "Apply",
                        icon = YumeIcons.Check,
                        modifier = Modifier.weight(1f),
                    )
                }
            },
        ) {
            FilterContent(draft) { draft = it }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilterContent(filters: ExploreFilters, onChange: (ExploreFilters) -> Unit) {
    val thisYear = remember { todayYearMonth().first + 1 }
    Column(Modifier.padding(top = 4.dp)) {
        OptionLabel("Genre")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeGenres.forEach { g -> ChoiceChip(g, filters.genre == g, { onChange(filters.copy(genre = if (filters.genre == g) null else g)) }) }
        }
        Box(Modifier.padding(top = 18.dp))
        OptionLabel("Format")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(AnimeFormat.Tv, AnimeFormat.Movie, AnimeFormat.Ova, AnimeFormat.Ona, AnimeFormat.Special, AnimeFormat.TvShort).forEach { f ->
                ChoiceChip(f.label, filters.format == f, { onChange(filters.copy(format = if (filters.format == f) null else f)) })
            }
        }
        Box(Modifier.padding(top = 18.dp))
        OptionLabel("Status")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(AnimeStatus.Airing, AnimeStatus.Finished, AnimeStatus.Upcoming).forEach { s ->
                ChoiceChip(s.label, filters.status == s, { onChange(filters.copy(status = if (filters.status == s) null else s)) })
            }
        }
        Box(Modifier.padding(top = 18.dp))
        OptionLabel("Season")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Season.entries.forEach { s -> ChoiceChip(s.label, filters.season == s, { onChange(filters.copy(season = if (filters.season == s) null else s)) }) }
        }
        Box(Modifier.padding(top = 18.dp))
        OptionLabel("Year")
        ScrollRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items((thisYear downTo thisYear - 25).toList(), key = { it }) { y ->
                ChoiceChip("$y", filters.year == y, { onChange(filters.copy(year = if (filters.year == y) null else y)) })
            }
        }
        Box(Modifier.padding(top = 8.dp))
    }
}
