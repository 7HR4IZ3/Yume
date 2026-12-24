package app.thraize.yume.feature.detail

import app.thraize.yume.core.ui.tip
import app.thraize.yume.core.ui.rightClick
import app.thraize.yume.core.ui.components.rowCoverWidth
import app.thraize.yume.core.ui.PageScrollbar
import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.ui.components.ScrollRow
import app.thraize.yume.core.ui.components.Hairline
import app.thraize.yume.core.ui.LocalLandscape
import app.thraize.yume.core.ui.LocalWide
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableIntStateOf
import app.thraize.yume.core.ui.theme.pastelFor
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.components.AnimeCard
import app.thraize.yume.core.ui.components.CoverImage
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.MenuRow
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.ProgressRing
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.components.SectionHeader
import app.thraize.yume.core.ui.components.Segmented
import app.thraize.yume.core.ui.components.SheetHost
import app.thraize.yume.core.ui.components.StatChip
import app.thraize.yume.core.ui.components.StatusDot
import app.thraize.yume.core.ui.components.SuggestionChip
import app.thraize.yume.core.ui.components.TagChip
import app.thraize.yume.core.ui.components.breathing
import app.thraize.yume.core.ui.components.menuTitle
import app.thraize.yume.core.ui.components.menuTitlePadding
import app.thraize.yume.core.ui.components.statusColor
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.countdownText
import app.thraize.yume.core.util.minutesText
import app.thraize.yume.core.util.nowSeconds
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.core.util.prettyDate
import app.thraize.yume.core.util.ratingText
import app.thraize.yume.data.Shelf
import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.domain.AnimeDetail
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.LinkType
import app.thraize.yume.domain.PlayRequest
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    animeId: Int,
    onBack: () -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onOpenAnime: (Int) -> Unit,
    onOpenGenre: (String) -> Unit,
    viewModel: DetailViewModel = koinViewModel(key = "detail-$animeId") { parametersOf(animeId) },
) {
    val c = Yume.colors
    val ui by viewModel.base.collectAsState()
    val rows by viewModel.rows.collectAsState()
    val lib by viewModel.library.state.collectAsState()
    val uri = LocalUriHandler.current
    var shelfSheet by remember { mutableStateOf(false) }
    var sheetFor by remember { mutableStateOf<EpisodeRow?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var saveSheet by remember { mutableStateOf(false) }
    var pageIndex by remember { mutableIntStateOf(-1) }

    // A message is a one-line toast over the page, gone after a moment.
    LaunchedEffect(ui.message) {
        if (ui.message != null) { kotlinx.coroutines.delay(2_800); viewModel.consumeMessage() }
    }

    val desktop = LocalDesktop.current
    BoxWithConstraints(Modifier.fillMaxSize().background(c.canvas)) {
        val pageWidth = maxWidth
        val detail = ui.detail
        when {
            ui.loading && detail == null -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(260.dp).breathing().background(c.pastels[1]))
            }
            ui.error && detail == null -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (!desktop) Row(Modifier.padding(24.dp)) { RoundIconButton(YumeIcons.ChevronLeft, "Back", onBack) }
                EmptyState(
                    icon = YumeIcons.CloudOff, title = "Can't reach AniList", hint = "Check your connection and try again.", tint = c.pastels[5],
                    action = { PrimaryAction("Retry", YumeIcons.Refresh, onClick = viewModel::load, modifier = Modifier.padding(horizontal = 24.dp)) },
                )
            }
            detail != null -> {
                val anime = detail.anime
                val entry = lib.entries.firstOrNull { it.animeId == anime.id }
                val target = viewModel.continueEpisode(rows)
                val resuming = target != null && rows.firstOrNull { it.info.number == target }?.let { it.progress != null || it.watched.not() && rows.any { r -> r.watched } } == true

                val perRow = if (desktop) ((pageWidth - 48.dp) / 250.dp).toInt().coerceIn(2, 8) else if (LocalWide.current) 2 else if (LocalLandscape.current) 3 else 2
                // Long series are cut into pages of 30, opened on the one that holds the next episode to watch.
                val pageSize = 30
                val pages = if (rows.size > pageSize + 6) (rows.size + pageSize - 1) / pageSize else 1
                val autoPage = rows.indexOfFirst { it.info.number == target }.let { if (it < 0) 0 else it / pageSize }
                val page = if (pageIndex in 0 until pages) pageIndex else autoPage
                val shown = if (pages > 1) rows.drop(page * pageSize).take(pageSize) else rows
                val wideLayout = LocalWide.current
                val infoTop: LazyListScope.() -> Unit = {
                    item(key = "header") { Header(detail, onBack) }

                    item(key = "actions") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PrimaryAction(
                                text = when {
                                    target == null -> if (ui.episodesLoading) "Finding episodes…" else "No episodes yet"
                                    ui.busyEpisode != null -> "Loading…"
                                    resuming -> "Continue · Ep $target"
                                    else -> "Play · Ep $target"
                                },
                                icon = YumeIcons.Play,
                                enabled = target != null && ui.busyEpisode == null,
                                onClick = { target?.let { viewModel.play(it, onPlay) } },
                                modifier = Modifier.weight(1f),
                            )
                            SquareAction(
                                if (entry != null) YumeIcons.BookmarkFilled else YumeIcons.Bookmark,
                                if (entry != null) "In your library: ${entry.shelf.label}" else "Add to library",
                                { shelfSheet = true }, active = entry != null,
                            )
                            val queued = viewModel.queue.state.collectAsState().value.items.any { it.animeId == anime.id }
                            SquareAction(YumeIcons.Clock, if (queued) "Remove from Watch next" else "Add to Watch next", { if (queued) viewModel.queue.remove(anime.id) else viewModel.queue.add(anime) }, active = queued)
                            anime.trailer?.url?.let { trailer -> SquareAction(YumeIcons.Film, "Watch the trailer", { uri.openUri(trailer) }) }
                        }
                    }

                    anime.nextAiring?.let { next ->
                        item(key = "airing") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp)).background(c.surface).border(1.dp, c.hairline, RoundedCornerShape(18.dp))
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(YumeIcons.Clock, null, tint = c.accent, modifier = Modifier.size(20.dp))
                                Text("Episode ${next.episode} airs ${countdownText(next.airingAt, nowSeconds())}", style = YumeType.caption, color = c.ink)
                            }
                        }
                    }

                    if (anime.description.isNotBlank()) item(key = "synopsis") {
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 10.dp).clickable(role = Role.Button, onClickLabel = if (expanded) "Show less" else "Show more") { expanded = !expanded }) {
                            Text(anime.description, style = YumeType.body, color = c.ink.copy(alpha = 0.88f), maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
                            Text(if (expanded) "Less" else "More", style = YumeType.chip, color = c.accent, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    if (anime.genres.isNotEmpty() || detail.tags.isNotEmpty()) item(key = "genres") {
                        FlowRow(Modifier.padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            anime.genres.forEachIndexed { i, g -> TagChip(g, c.pastels[i % c.pastels.size], onClick = { onOpenGenre(g) }) }
                            detail.tags.filter { !it.spoiler }.take(5).forEach { SuggestionChip(it.name, onClick = { }) }
                        }
                    }

                    // Official places to watch, from AniList: the legitimate route for anything the source lacks.
                    val streaming = detail.links.filter { it.type == LinkType.Streaming }
                    if (streaming.isNotEmpty()) item(key = "watchon") {
                        Column(Modifier.padding(top = 12.dp)) {
                            SectionHeader("watchon", YumeIcons.External, "Watch officially")
                            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).border(1.dp, c.hairline, RoundedCornerShape(20.dp))) {
                                val sites = streaming.distinctBy { it.site }
                                sites.forEachIndexed { i, l ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${l.site}") { uri.openUri(l.url) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.pastelFor(l.site)), contentAlignment = Alignment.Center) {
                                            Text(l.site.take(1).uppercase(), style = YumeType.button, color = c.ink)
                                        }
                                        Text(l.site, style = YumeType.button, color = c.ink, modifier = Modifier.weight(1f))
                                        Icon(YumeIcons.ChevronRight, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
                                    }
                                    if (i < sites.lastIndex) Hairline(Modifier.padding(start = 68.dp))
                                }
                            }
                        }
                    }

                }
                val episodesBlock: LazyListScope.() -> Unit = {
                    item(key = "episodes-header") {
                        Column(Modifier.padding(top = 18.dp)) {
                            SectionHeader("episodes", YumeIcons.Film, if (rows.isEmpty()) "Episodes" else "Episodes · ${rows.size}")
                            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (ui.modes.size > 1) {
                                    val modes = ui.modes.sortedBy { it.ordinal }
                                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                        modes.forEach { m ->
                                            val on = m == ui.mode
                                            Column(Modifier.clickable(role = Role.Tab, onClickLabel = m.label) { viewModel.setMode(m) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(m.label, style = YumeType.button, color = if (on) c.ink else c.inkSoft, modifier = Modifier.padding(vertical = 6.dp))
                                                Box(Modifier.width(28.dp).height(2.dp).clip(CircleShape).background(if (on) c.accent else Color.Transparent))
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                if (ui.hasSource && rows.any { it.info.airsAt == null }) {
                                    Row(
                                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Save episodes") { saveSheet = true }.padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(YumeIcons.Download, null, tint = c.accent, modifier = Modifier.size(18.dp))
                                        Text("Save episodes", style = YumeType.button, color = c.accent)
                                    }
                                }
                            }
                            if (ui.offline) {
                                Text("You're offline. These are the episodes saved on this device.", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                            } else if (!ui.hasSource && !ui.episodesLoading) {
                                Text("Episodes can't be loaded from a source right now. Saved episodes still play.", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                            }
                        }
                    }

                    val featured = rows.firstOrNull { it.info.number == target && it.info.airsAt == null }
                    // A desktop has its Play button in the header, always in reach of the first episodes.
                    if (featured != null && !desktop) item(key = "upnext") {
                        UpNextCard(featured, resuming, onPlay = { viewModel.play(featured.info.number, onPlay) }, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                    }
                    if (pages > 1) item(key = "pages") {
                        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(top = 10.dp)) {
                            items(pages, key = { it }) { i ->
                                val on = i == page
                                val first = rows[i * pageSize].info.number
                                val last = rows[minOf(rows.size, (i + 1) * pageSize) - 1].info.number
                                Column(Modifier.clickable(role = Role.Tab) { pageIndex = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$first–$last", style = YumeType.button, color = if (on) c.ink else c.inkSoft, modifier = Modifier.padding(vertical = 6.dp))
                                    Box(Modifier.width(28.dp).height(2.dp).clip(CircleShape).background(if (on) c.accent else Color.Transparent))
                                }
                            }
                        }
                    }

                    if (ui.episodesLoading) {
                        items(4) { i -> Box(Modifier.padding(horizontal = 24.dp, vertical = 6.dp).fillMaxWidth().height(76.dp).breathing().clip(RoundedCornerShape(18.dp)).background(c.pastels[(i + 3) % c.pastels.size])) }
                    }
                    // Episodes as a grid of big pictures: two across on a phone, three in landscape and on a tablet.
                    items(shown.chunked(perRow), key = { "eps-${it.first().info.number}" }) { chunk ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                            chunk.forEach { row ->
                                EpisodeCard(
                                    row = row, hasSource = ui.hasSource,
                                    onPlay = { viewModel.play(row.info.number, onPlay) },
                                    onMenu = { sheetFor = row },
                                    onDownload = {
                                        val d = row.download
                                        when {
                                            d == null -> viewModel.download(row.info.number)
                                            d.state == DownloadState.Downloading || d.state == DownloadState.Queued -> viewModel.pauseDownload(d)
                                            d.state == DownloadState.Done -> sheetFor = row
                                            else -> viewModel.resumeDownload(d)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(perRow - chunk.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                }
                val relatedBlock: LazyListScope.() -> Unit = {
                    if (detail.relations.isNotEmpty()) item(key = "relations") {
                        AnimeRow("relations", YumeIcons.Library, "Related", detail.relations.map { it.anime to it.label }, onOpenAnime)
                    }
                    if (detail.recommendations.isNotEmpty()) item(key = "recs") {
                        AnimeRow("recs", YumeIcons.Heart, "People also watched", detail.recommendations.map { it to null }, onOpenAnime)
                    }
                }
                if (desktop) {
                    val queued = viewModel.queue.state.collectAsState().value.items.any { it.animeId == anime.id }
                    val list = rememberLazyListState()
                    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 140.dp)) {
                        item(key = "header") {
                            DesktopHeader(
                                detail, expanded, onExpand = { expanded = !expanded }, onOpenGenre = onOpenGenre,
                                onOpenSite = { uri.openUri(it) },
                                actions = {
                                    PrimaryAction(
                                        text = when {
                                            target == null -> if (ui.episodesLoading) "Finding episodes…" else "No episodes yet"
                                            ui.busyEpisode != null -> "Loading…"
                                            resuming -> "Continue · Ep $target"
                                            else -> "Play · Ep $target"
                                        },
                                        icon = YumeIcons.Play, enabled = target != null && ui.busyEpisode == null,
                                        onClick = { target?.let { viewModel.play(it, onPlay) } }, modifier = Modifier.widthIn(min = 190.dp),
                                    )
                                    SquareAction(
                                        if (entry != null) YumeIcons.BookmarkFilled else YumeIcons.Bookmark,
                                        if (entry != null) "In your library: ${entry.shelf.label}" else "Add to library",
                                        { shelfSheet = true }, active = entry != null,
                                    )
                                    SquareAction(YumeIcons.Clock, if (queued) "Remove from Watch next" else "Add to Watch next", { if (queued) viewModel.queue.remove(anime.id) else viewModel.queue.add(anime) }, active = queued)
                                    anime.trailer?.url?.let { trailer -> SquareAction(YumeIcons.Film, "Watch the trailer", { uri.openUri(trailer) }) }
                                },
                            )
                        }
                        episodesBlock()
                        relatedBlock()
                    }
                    PageScrollbar(list, Modifier.align(Alignment.CenterEnd))
                } else if (wideLayout) {
                    // A tablet: the show on the left, its episodes on the right, each scrolling on its own.
                    Row(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.weight(0.42f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 140.dp)) { infoTop(); relatedBlock() }
                        LazyColumn(Modifier.weight(0.58f).fillMaxHeight().statusBarsPadding(), contentPadding = PaddingValues(bottom = 140.dp)) { episodesBlock() }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 140.dp)) { infoTop(); episodesBlock(); relatedBlock() }
                }
            }
        }

        // top-left back button floats over the header
        if (detail != null && !desktop) { // a desktop's is in the toolbar
            Box(Modifier.statusBarsPadding().padding(start = 20.dp, top = 10.dp)) {
                RoundIconButton(YumeIcons.ChevronLeft, "Back", onBack, container = Color.Black.copy(alpha = 0.35f), tint = Color.White)
            }
        }

        ui.message?.let { m ->
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp, start = 24.dp, end = 24.dp)) {
                Text(m, style = YumeType.chip, color = c.onAccent, modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(c.ink).padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }

        val entry = ui.detail?.anime?.let { a -> lib.entries.firstOrNull { it.animeId == a.id } }
        SheetHost(visible = saveSheet, onDismiss = { saveSheet = false }, menu = true) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Save for offline", style = menuTitle, color = c.ink, modifier = Modifier.padding(menuTitlePadding))
                MenuRow(YumeIcons.Download, "Next 5 unwatched") { saveSheet = false; viewModel.downloadNext(5) }
                MenuRow(YumeIcons.Download, "Next 10 unwatched") { saveSheet = false; viewModel.downloadNext(10) }
                MenuRow(YumeIcons.Download, "All unwatched episodes") { saveSheet = false; viewModel.downloadNext(Int.MAX_VALUE) }
                MenuRow(YumeIcons.Download, "Every episode, watched or not") { saveSheet = false; viewModel.downloadNext(Int.MAX_VALUE, includeWatched = true) }
            }
        }
        SheetHost(visible = shelfSheet, onDismiss = { shelfSheet = false }, menu = true) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Library", style = menuTitle, color = c.ink, modifier = Modifier.padding(menuTitlePadding))
                Shelf.entries.forEach { s ->
                    MenuRow(if (entry?.shelf == s) YumeIcons.Check else YumeIcons.Bookmark, s.label, selected = entry?.shelf == s) { viewModel.setShelf(s); shelfSheet = false }
                }
                if (entry != null) MenuRow(YumeIcons.Trash, "Remove from library", destructive = true) { viewModel.setShelf(null); shelfSheet = false }
            }
        }
        SheetHost(visible = sheetFor != null, onDismiss = { sheetFor = null }, menu = true) {
            val row = sheetFor
            if (row != null) Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Episode ${row.info.number}${row.info.title?.let { " · $it" } ?: ""}", style = menuTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(menuTitlePadding))
                if (row.info.airsAt == null) {
                    MenuRow(YumeIcons.Play, "Play") { sheetFor = null; viewModel.play(row.info.number, onPlay) }
                    val d = row.download
                    if (d == null) MenuRow(YumeIcons.Download, "Save for offline", enabled = ui.hasSource) { sheetFor = null; viewModel.download(row.info.number) }
                    else {
                        if (d.state == DownloadState.Downloading || d.state == DownloadState.Queued) MenuRow(YumeIcons.Pause, "Pause saving") { sheetFor = null; viewModel.pauseDownload(d) }
                        if (d.state == DownloadState.Paused || d.state == DownloadState.Failed) MenuRow(YumeIcons.Refresh, if (d.state == DownloadState.Failed) "Try again" else "Resume saving") { sheetFor = null; viewModel.resumeDownload(d) }
                        MenuRow(YumeIcons.Trash, if (d.state == DownloadState.Done) "Delete saved copy" else "Cancel saving", destructive = true) { sheetFor = null; viewModel.deleteDownload(d) }
                    }
                    MenuRow(YumeIcons.Check, if (row.watched) "Mark as not watched" else "Mark as watched") { sheetFor = null; viewModel.markWatched(row.info.number, !row.watched) }
                    MenuRow(YumeIcons.ChevronsDown, "Mark watched up to here") { sheetFor = null; viewModel.markWatchedUpTo(row.info.number) }
                } else {
                    Text("This episode has not aired yet.", style = YumeType.caption, color = c.inkSoft)
                }
            }
        }
    }
}

@Composable
private fun AnimeRow(id: String, icon: ImageVector, title: String, items: List<Pair<app.thraize.yume.domain.Anime, String?>>, onOpen: (Int) -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader(id, icon, title)
        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items, key = { it.first.id }) { (a, sub) -> AnimeCard(a, onClick = { onOpen(a.id) }, subtitle = sub ?: app.thraize.yume.core.ui.components.defaultSubtitle(a), modifier = Modifier.width(if (LocalDesktop.current) rowCoverWidth else 120.dp)) }
        }
    }
}

@Composable
private fun Header(detail: AnimeDetail, onBack: () -> Unit) {
    val c = Yume.colors
    val a = detail.anime
    val tint = parseHexColor(a.coverColor)
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            CoverImage(url = a.bannerUrl ?: a.coverUrl, seed = a.id.toString(), tint = tint, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, c.canvas))))
        }
        Column(Modifier.fillMaxWidth().padding(top = 150.dp).padding(horizontal = 24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                CoverImage(
                    url = a.coverUrl, seed = a.id.toString(), tint = tint, contentDescription = a.title,
                    modifier = Modifier.width(112.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp)).border(1.dp, c.hairline, RoundedCornerShape(18.dp)),
                )
                Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                    Text(a.title, style = YumeType.screenTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(24f, androidx.compose.ui.unit.TextUnitType.Sp)), color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    a.titleNative?.takeIf { it.isNotBlank() && it != a.title }?.let { Text(it, style = YumeType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
                }
            }
            Spacer(Modifier.height(14.dp))
            FlowRowStats(detail)
        }
    }
}

/**
 * The top of a show on a desktop: its wide picture behind, the cover on the left, and beside it everything there is to know and
 * do, so the episodes start within the first screenful.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopHeader(
    detail: AnimeDetail, expanded: Boolean, onExpand: () -> Unit, onOpenGenre: (String) -> Unit, onOpenSite: (String) -> Unit,
    actions: @Composable () -> Unit,
) {
    val c = Yume.colors
    val a = detail.anime
    val tint = parseHexColor(a.coverColor)
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(300.dp)) {
            CoverImage(url = a.bannerUrl ?: a.coverUrl, seed = a.id.toString(), tint = tint, modifier = Modifier.fillMaxSize().then(if (a.bannerUrl == null) Modifier.blur(36.dp) else Modifier))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to c.canvas.copy(alpha = 0.25f), 1f to c.canvas)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 120.dp, start = 24.dp, end = 32.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            val shape = RoundedCornerShape(18.dp)
            CoverImage(
                url = a.coverUrl, seed = a.id.toString(), tint = tint, contentDescription = a.title,
                modifier = Modifier.width(216.dp).aspectRatio(2f / 3f).shadow(20.dp, shape).clip(shape).border(1.dp, c.hairline, shape),
            )
            Column(Modifier.weight(1f).widthIn(max = 860.dp).padding(top = 26.dp)) {
                Text(a.title, style = YumeType.screenTitle.copy(fontSize = 34.sp, lineHeight = 40.sp), color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                a.titleNative?.takeIf { it.isNotBlank() && it != a.title }?.let { Text(it, style = YumeType.caption, color = c.ink.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    a.scoreOutOf10?.let {
                        Icon(YumeIcons.Star, null, tint = c.star, modifier = Modifier.size(15.dp))
                        Text(ratingText(it), style = YumeType.button, color = c.ink, modifier = Modifier.padding(end = 8.dp))
                    }
                    StatusDot(a.status)
                    val meta = listOfNotNull(
                        a.status.label.takeIf { it.isNotEmpty() }, a.format.label.takeIf { it.isNotEmpty() }, a.episodes?.let { if (it == 1) "1 episode" else "$it episodes" },
                        a.durationMin?.let { "$it min" }, a.year?.let { y -> listOfNotNull(a.season?.label, "$y").joinToString(" ") }, a.studios.firstOrNull(),
                    ).joinToString("  ·  ")
                    Text(meta, style = YumeType.caption, color = c.ink.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
                a.nextAiring?.let { next ->
                    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(YumeIcons.Clock, null, tint = c.accent, modifier = Modifier.size(16.dp))
                        Text("Episode ${next.episode} airs ${countdownText(next.airingAt, nowSeconds())}", style = YumeType.caption, color = c.ink)
                    }
                }
                if (a.description.isNotBlank()) {
                    var cut by remember(a.id) { mutableStateOf(false) }
                    Text(
                        a.description, style = YumeType.body, color = c.ink.copy(alpha = 0.88f), maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) cut = it.hasVisualOverflow }, modifier = Modifier.padding(top = 16.dp),
                    )
                    if (cut || expanded) Text(
                        if (expanded) "Show less" else "Show more", style = YumeType.chip, color = c.accent,
                        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onExpand).padding(vertical = 4.dp),
                    )
                }
                FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    a.genres.forEachIndexed { i, g -> TagChip(g, c.pastels[i % c.pastels.size], onClick = { onOpenGenre(g) }) }
                    // The official places to watch, each opening in the browser.
                    detail.links.filter { it.type == LinkType.Streaming }.distinctBy { it.site }.forEach { l ->
                        Row(
                            Modifier.clip(CircleShape).border(1.dp, c.hairline, CircleShape).clickable(role = Role.Button, onClickLabel = "Open ${l.site}") { onOpenSite(l.url) }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(l.site, style = YumeType.chip, color = c.ink)
                            Icon(YumeIcons.External, null, tint = c.inkSoft, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Score, episodes and year as quiet columns in one card, with the status, format and studio underneath. */
@Composable
private fun FlowRowStats(detail: AnimeDetail) {
    val c = Yume.colors
    val a = detail.anime
    val cells = buildList<Triple<String, String, androidx.compose.ui.graphics.Color?>> {
        a.scoreOutOf10?.let { add(Triple(ratingText(it), "Score", c.star)) }
        a.episodes?.let { add(Triple("$it", "Episodes", null)) }
        a.year?.let { add(Triple("$it", a.season?.label ?: "Year", null)) }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).border(1.dp, c.hairline, RoundedCornerShape(20.dp)).padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            cells.forEachIndexed { i, (value, label, accent) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (label == "Score") Icon(YumeIcons.Star, null, tint = c.star, modifier = Modifier.size(15.dp))
                        Text(value, style = YumeType.sectionTitle, color = accent ?: c.ink, maxLines = 1)
                    }
                    Text(label, style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 2.dp))
                }
                if (i < cells.lastIndex) Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 4.dp).background(c.hairline))
            }
        }
    }
    // The status reads better as a line of its own than as a cell: a dot, then the status, then format, length and studio.
    val meta = listOfNotNull(a.format.label.takeIf { it.isNotEmpty() }, a.durationMin?.let { "$it min" }, a.studios.firstOrNull()).joinToString(" · ")
    Row(Modifier.padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusDot(a.status)
        Text(a.status.label, style = YumeType.chip, color = c.ink)
        if (meta.isNotEmpty()) Text("· $meta", style = YumeType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The one big action on the page: a wide rounded button, not a capsule. */
@Composable
private fun PrimaryAction(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Yume.colors
    Row(
        modifier.height(if (LocalDesktop.current) 48.dp else 56.dp).clip(RoundedCornerShape(18.dp)).background(if (enabled) c.accent else c.inkSoft.copy(alpha = 0.14f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, tint = if (enabled) c.onAccent else c.inkSoft, modifier = Modifier.size(22.dp))
        Text(text, style = YumeType.button.copy(fontSize = 15.sp), color = if (enabled) c.onAccent else c.inkSoft, maxLines = 1)
    }
}

/** A square icon button to sit beside the main action. */
@Composable
private fun SquareAction(icon: ImageVector, description: String, onClick: () -> Unit, active: Boolean = false) {
    val c = Yume.colors
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.size(if (LocalDesktop.current) 48.dp else 56.dp).tip(description).clip(shape).background(if (active) c.accentSoft else c.surface).border(1.dp, if (active) Color.Transparent else c.hairline, shape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (active) c.accent else c.ink, modifier = Modifier.size(24.dp)) }
}

/** One episode: a big 16:9 picture with its number, then the title and what is known about it, and the save button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeCard(row: EpisodeRow, hasSource: Boolean, onPlay: () -> Unit, onMenu: () -> Unit, onDownload: () -> Unit, modifier: Modifier = Modifier) {
    val c = Yume.colors
    val e = row.info
    val aired = e.airsAt == null
    val shape = RoundedCornerShape(14.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).border(1.dp, if (hovered) c.accent else c.hairline, shape).hoverable(source).rightClick(onMenu).combinedClickable(enabled = aired, role = Role.Button, onClick = onPlay, onLongClick = onMenu)) {
            CoverImage(url = e.thumbnail, seed = "ep${e.number}", modifier = Modifier.fillMaxSize())
            if (row.watched) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Icon(YumeIcons.Check, "Watched", tint = Color.White, modifier = Modifier.size(28.dp)) }
            if (!aired) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(YumeIcons.Clock, "Not aired yet", tint = Color.White, modifier = Modifier.size(24.dp)) }
            row.progress?.let { p -> Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.45f))) { Box(Modifier.fillMaxWidth(p).height(4.dp).background(c.accent)) } }
            if (hovered && aired && !row.busy && !row.watched) Box(Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(YumeIcons.Play, null, tint = Color(0xFF111016), modifier = Modifier.size(20.dp)) }
            if (row.busy) Box(Modifier.align(Alignment.Center).size(30.dp).breathing().clip(CircleShape).background(Color.White.copy(alpha = 0.75f)))
            Text(
                "${e.number}", style = YumeType.chip, color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            if (aired && hasSource || row.download != null) {
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    DownloadButton(row.download, onDownload, light = true)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(horizontal = 2.dp)) {
                Text(e.title ?: "Episode ${e.number}", style = YumeType.cardTitle, color = if (aired) c.ink else c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = if (!aired) "Airs ${countdownText(e.airsAt!!, nowSeconds())}" else listOfNotNull(minutesText(e.durationSec), prettyDate(e.airDate), if (e.filler) "Filler" else null).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = YumeType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                row.download?.takeIf { it.state == DownloadState.Failed }?.let { Text(it.error ?: "Failed", style = YumeType.small, color = c.statusCancelled, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** The episode to watch next, as one wide picture with a play button: the quickest way back into the show. */
@Composable
private fun UpNextCard(row: EpisodeRow, resuming: Boolean, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val c = Yume.colors
    val e = row.info
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).border(1.dp, c.hairline, shape).clickable(role = Role.Button, onClickLabel = "Play episode ${e.number}", onClick = onPlay)) {
        CoverImage(url = e.thumbnail, seed = "ep${e.number}", modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (resuming) "CONTINUE" else "UP NEXT", style = YumeType.small.copy(letterSpacing = 1.2.sp), color = Color.White.copy(alpha = 0.75f))
                Text("Episode ${e.number}", style = YumeType.sectionTitle, color = Color.White, modifier = Modifier.padding(top = 2.dp))
                e.title?.let { Text(it, style = YumeType.caption, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Box(Modifier.size(50.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(YumeIcons.Play, "Play", tint = Color(0xFF111016), modifier = Modifier.size(24.dp))
            }
        }
        row.progress?.let { p -> Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.45f))) { Box(Modifier.fillMaxWidth(p).height(4.dp).background(c.accent)) } }
    }
}

@Composable
private fun DownloadButton(item: DownloadItem?, onClick: () -> Unit, light: Boolean = false) {
    val c = Yume.colors
    val idle = if (light) Color.White else c.inkSoft
    Box(Modifier.size(if (light) 36.dp else 40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Download", onClick = onClick), contentAlignment = Alignment.Center) {
        when (item?.state) {
            null -> Icon(YumeIcons.Download, "Save for offline", tint = idle, modifier = Modifier.size(20.dp))
            DownloadState.Done -> Icon(YumeIcons.DownloadDone, "Saved", tint = c.statusOngoing, modifier = Modifier.size(24.dp))
            DownloadState.Downloading, DownloadState.Queued -> ProgressRing(progress = item.fraction, modifier = Modifier.size(32.dp)) { Icon(YumeIcons.Pause, "Pause", tint = c.accent, modifier = Modifier.size(14.dp)) }
            DownloadState.Paused -> ProgressRing(progress = item.fraction, modifier = Modifier.size(32.dp)) { Icon(YumeIcons.Download, "Resume", tint = idle, modifier = Modifier.size(14.dp)) }
            DownloadState.Failed -> Icon(YumeIcons.Refresh, "Try again", tint = c.statusCancelled, modifier = Modifier.size(22.dp))
        }
    }
}
