package app.thraize.yume.feature.schedule

import app.thraize.yume.core.ui.PageScrollbar
import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.thraize.yume.core.ui.components.ScrollRow
import app.thraize.yume.core.ui.components.mouseDragScroll
import app.thraize.yume.core.ui.components.IconSegmented
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import app.thraize.yume.core.ui.components.Hairline
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.components.CoverImage
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.PullToRefresh
import app.thraize.yume.core.ui.components.breathing
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.countdownText
import app.thraize.yume.core.util.nowSeconds
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.core.util.timeOfDay
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.domain.ScheduleItem
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** What airs this week, day by day. Shows only your library's shows when that filter is on. */
@Composable
fun ScheduleScreen(
    modifier: Modifier = Modifier,
    viewModel: ScheduleViewModel = koinViewModel(),
    library: LibraryStore = koinInject(),
    onOpenAnime: (Int) -> Unit = {},
) {
    val c = Yume.colors
    val ui by viewModel.state.collectAsState()
    val lib by library.state.collectAsState()
    var mineOnly by remember { mutableStateOf(false) }
    // A desktop has the room to open on the whole week.
    val desktop = LocalDesktop.current
    var week by remember { mutableStateOf(desktop) }
    val now = nowSeconds()

    PullToRefresh(
        refreshing = ui.loading && ui.byDay.isNotEmpty(),
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        indicatorTop = 84.dp,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Schedule", style = YumeType.screenTitle, color = c.ink, modifier = Modifier.weight(1f))
                IconSegmented(
                    options = listOf(YumeIcons.ReaderVertical to "Day list", YumeIcons.PageTwo to "Week grid"),
                    selected = if (week) 1 else 0, onSelect = { week = it == 1 }, compact = true,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(if (mineOnly) c.accentSoft else c.surface)
                        .border(1.dp, if (mineOnly) c.accent else c.hairline, CircleShape)
                        .clickable(role = Role.Switch, onClickLabel = "Only my library") { mineOnly = !mineOnly }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(YumeIcons.Bookmark, null, tint = if (mineOnly) c.accent else c.inkSoft, modifier = Modifier.size(16.dp))
                    Text("Mine", style = YumeType.chip, color = if (mineOnly) c.accent else c.ink)
                }
            }

            if (ui.days.isNotEmpty() && !week) {
                ScrollRow(
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ui.days.size) { i ->
                        DayTab(ui.days[i], ui.byDay.getOrNull(i)?.size ?: 0, selected = i == ui.selected) { viewModel.select(i) }
                    }
                }
            }

            when {
                ui.loading && ui.byDay.isEmpty() -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(5) { i ->
                        Box(Modifier.fillMaxWidth().height(96.dp).breathing().clip(RoundedCornerShape(20.dp)).background(c.pastels[i % c.pastels.size]))
                    }
                }
                ui.error -> EmptyState(
                    icon = YumeIcons.CloudOff,
                    title = "Can't reach AniList",
                    hint = "Check your connection and try again.",
                    tint = c.pastels[5],
                    modifier = Modifier.padding(top = 60.dp),
                    action = { PillButton(onClick = viewModel::load, text = "Retry", icon = YumeIcons.Refresh) },
                )
                week -> {
                    val mine = lib.entries.mapTo(HashSet()) { it.animeId }
                    WeekGrid(ui, mine, mineOnly, now, onOpenAnime)
                }
                else -> {
                    val all = ui.byDay.getOrNull(ui.selected).orEmpty()
                    val mine = lib.entries.mapTo(HashSet()) { it.animeId }
                    val shown = if (mineOnly) all.filter { it.anime.id in mine } else all
                    if (shown.isEmpty()) {
                        EmptyState(
                            icon = YumeIcons.Clock,
                            title = if (mineOnly) "None of your shows air this day" else "Nothing airs this day",
                            hint = if (mineOnly) "Add shows to your library to follow them here." else "Try another day.",
                            modifier = Modifier.padding(top = 60.dp),
                        )
                    } else {
                        val list = rememberLazyListState()
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = list, modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 140.dp),
                            ) {
                                items(shown, key = { it.id }) { item ->
                                    ScheduleRow(item, now, inLibrary = item.anime.id in mine) { onOpenAnime(item.anime.id) }
                                }
                            }
                            PageScrollbar(list, Modifier.align(Alignment.CenterEnd))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTab(day: ScheduleDay, count: Int, selected: Boolean, onClick: () -> Unit) {
    val c = Yume.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) c.accent else c.surface)
            .border(1.dp, if (selected) c.accent else c.hairline, RoundedCornerShape(18.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(day.label, style = YumeType.chip, color = if (selected) c.onAccent else c.inkSoft, maxLines = 1)
        Text("${day.dayOfMonth}", style = YumeType.sectionTitle, color = if (selected) c.onAccent else c.ink)
        Text("$count", style = YumeType.small, color = if (selected) c.onAccent.copy(alpha = 0.8f) else c.inkSoft)
    }
}

/** One airing, led by its time: the hour on the left like a timetable, then the show. Flat rows with a hairline between. */
@Composable
private fun ScheduleRow(item: ScheduleItem, now: Long, inLibrary: Boolean, onClick: () -> Unit) {
    val c = Yume.colors
    val aired = item.airingAt <= now
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.width(64.dp)) {
                Text(timeOfDay(item.airingAt), style = YumeType.sectionTitle, color = if (aired) c.inkSoft else c.ink, maxLines = 1)
                Text(
                    if (aired) "Aired" else countdownText(item.airingAt, now),
                    style = YumeType.small, color = if (aired) c.inkSoft else c.accent, maxLines = 1,
                )
            }
            CoverImage(
                url = item.anime.coverUrl,
                seed = item.anime.id.toString(),
                tint = parseHexColor(item.anime.coverColor),
                contentDescription = item.anime.title,
                modifier = Modifier.width(52.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)),
            )
            Column(Modifier.weight(1f)) {
                Text(item.anime.title, style = YumeType.cardTitle, color = if (aired) c.inkSoft else c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Episode ${item.episode}", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 3.dp))
            }
            if (inLibrary) Icon(YumeIcons.BookmarkFilled, "In your library", tint = c.accent, modifier = Modifier.size(20.dp))
        }
        Hairline(Modifier.padding(start = 78.dp))
    }
}


/**
 * The whole week at a glance: a column for each day, a small card for each airing in it, the shows you follow ringed in the
 * accent. Scrolls sideways for the days and down for the busy ones.
 */
@Composable
private fun WeekGrid(ui: ScheduleUiState, mine: Set<Int>, mineOnly: Boolean, now: Long, onOpen: (Int) -> Unit) {
    val c = Yume.colors
    val pageScroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // With room for all seven days they share the width; otherwise they keep a readable one and scroll sideways.
        val dayWidth = ((maxWidth - 48.dp - 72.dp) / 7).coerceAtLeast(150.dp)
        Column(Modifier.fillMaxSize().verticalScroll(pageScroll)) {
            val weekScroll = rememberScrollState()
            Row(Modifier.mouseDragScroll(weekScroll).horizontalScroll(weekScroll).padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                ui.days.forEachIndexed { i, day ->
                    val items = ui.byDay.getOrNull(i).orEmpty().let { list -> if (mineOnly) list.filter { it.anime.id in mine } else list }
                    Column(Modifier.width(dayWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                            Text("${day.dayOfMonth}", style = YumeType.sectionTitle, color = if (i == 0) c.accent else c.ink)
                            Text(day.label, style = YumeType.chip, color = if (i == 0) c.accent else c.inkSoft)
                        }
                        if (items.isEmpty()) Text("Nothing", style = YumeType.small, color = c.inkSoft.copy(alpha = 0.6f), modifier = Modifier.padding(start = 4.dp))
                        items.forEach { item ->
                            val followed = item.anime.id in mine
                            val aired = item.airingAt <= now
                            val shape = RoundedCornerShape(16.dp)
                            Row(
                                Modifier.fillMaxWidth().clip(shape).background(c.surface).border(if (followed) 1.5.dp else 1.dp, if (followed) c.accent else c.hairline, shape)
                                    .clickable(role = Role.Button) { onOpen(item.anime.id) }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CoverImage(url = item.anime.coverUrl, seed = item.anime.id.toString(), tint = parseHexColor(item.anime.coverColor), contentDescription = item.anime.title, modifier = Modifier.width(40.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)))
                                Column(Modifier.weight(1f)) {
                                    Text(timeOfDay(item.airingAt), style = YumeType.chip, color = if (aired) c.inkSoft else c.accent)
                                    Text(item.anime.title, style = YumeType.small, color = if (aired) c.inkSoft else c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Ep ${item.episode}", style = YumeType.small, color = c.inkSoft)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(140.dp))
        }
        PageScrollbar(pageScroll, Modifier.align(Alignment.CenterEnd))
    }
}
