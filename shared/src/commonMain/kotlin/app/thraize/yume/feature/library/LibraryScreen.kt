package app.thraize.yume.feature.library

import app.thraize.yume.core.ui.components.gridCoverMin
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.PageScrollbar
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.components.ScrollRow
import app.thraize.yume.core.ui.components.ChoiceChip
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.MenuRow
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.menuTitle
import app.thraize.yume.core.ui.components.menuTitlePadding
import app.thraize.yume.core.ui.components.PosterCard
import app.thraize.yume.core.ui.components.SheetHost
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.data.LibraryEntry
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.Shelf
import org.koin.compose.koinInject

private enum class LibrarySort(val label: String) { Recent("Last watched"), Added("Recently added"), Title("A to Z"), ToWatch("Most to watch"), Score("Top rated") }

/** Everything the user keeps: shelves, their own lists, and how far through each show they are. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    library: LibraryStore = koinInject(),
    progressStore: ProgressStore = koinInject(),
    settingsStore: app.thraize.yume.data.SettingsStore = koinInject(),
    queueStore: app.thraize.yume.data.QueueStore = koinInject(),
    onOpenAnime: (Int) -> Unit = {},
    onExplore: () -> Unit = {},
) {
    val c = Yume.colors
    val doc by library.state.collectAsState()
    val progress by progressStore.state.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) } // null = all, else a Shelf name or a list name
    var sort by remember { mutableStateOf(LibrarySort.entries.firstOrNull { it.name == settingsStore.value.librarySort } ?: LibrarySort.Recent) }
    var onlyUnwatched by remember { mutableStateOf(false) }
    var onlyAiring by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(true) }
    val queue by queueStore.state.collectAsState()
    var menuFor by remember { mutableStateOf<LibraryEntry?>(null) }
    var newList by remember { mutableStateOf(false) }

    val watched = remember(progress) { progress.items.values.filter { it.watched && it.animeId != null }.groupBy { it.animeId!! }.mapValues { it.value.size } }
    val lastTouched = remember(progress) { progress.items.values.filter { it.animeId != null }.groupBy { it.animeId!! }.mapValues { e -> e.value.maxOf { it.updatedAt } } }

    val shown = doc.entries
        .filter { e -> filter == null || e.shelf.name == filter || filter in e.lists }
        .filter { e -> !onlyUnwatched || (e.episodes?.let { it - (watched[e.animeId] ?: 0) > 0 } ?: true) }
        .filter { e -> !onlyAiring || e.status == app.thraize.yume.domain.AnimeStatus.Airing }
        .let { list ->
            when (sort) {
                LibrarySort.Recent -> list.sortedByDescending { maxOf(lastTouched[it.animeId] ?: 0L, 0L).takeIf { t -> t > 0 } ?: it.addedAt }
                LibrarySort.Added -> list.sortedByDescending { it.addedAt }
                LibrarySort.Title -> list.sortedBy { it.title.lowercase() }
                LibrarySort.ToWatch -> list.sortedByDescending { e -> (e.episodes ?: 0) - (watched[e.animeId] ?: 0) }
                LibrarySort.Score -> list.sortedByDescending { it.score ?: 0.0 }
            }
        }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Text("Library", style = YumeType.screenTitle, color = c.ink, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 12.dp))
        if (doc.entries.isEmpty()) {
            EmptyState(
                icon = YumeIcons.Library, title = "Nothing saved yet", hint = if (LocalWindowControls.current != null) "Right-click a show, or use the bookmark on its page, to keep it here with your progress." else "Tap the bookmark on a show to keep it here, with your progress.",
                modifier = Modifier.padding(top = 60.dp), action = { PillButton(onClick = onExplore, text = "Explore", icon = YumeIcons.Search) },
            )
            return@Column
        }
        if (queue.items.isNotEmpty()) QueueBlock(queue.items, queueOpen, { queueOpen = !queueOpen }, queueStore, onOpenAnime)
        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ChoiceChip("All · ${doc.entries.size}", filter == null, { filter = null }) }
            items(Shelf.entries.filter { s -> doc.entries.any { it.shelf == s } }, key = { it.name }) { s ->
                val n = doc.entries.count { it.shelf == s }
                ChoiceChip("${s.label} · $n", filter == s.name, { filter = if (filter == s.name) null else s.name })
            }
            items(doc.lists, key = { "list-$it" }) { name -> ChoiceChip(name, filter == name, { filter = if (filter == name) null else name }, icon = YumeIcons.Bookmark) }
            item { ChoiceChip("New list", false, { newList = true }, icon = YumeIcons.Sort) }
        }
        ScrollRow(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LibrarySort.entries, key = { it.name }) { s ->
                Text(
                    s.label, style = YumeType.chip, color = if (sort == s) c.accent else c.inkSoft,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.RadioButton) { sort = s; settingsStore.update { it.copy(librarySort = s.name) } }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            item { Text("|", style = YumeType.chip, color = c.hairline, modifier = Modifier.padding(vertical = 6.dp)) }
            item { Text(if (onlyUnwatched) "✓ Unwatched" else "Unwatched", style = YumeType.chip, color = if (onlyUnwatched) c.accent else c.inkSoft, modifier = Modifier.clip(CircleShape).clickable(role = Role.Switch) { onlyUnwatched = !onlyUnwatched }.padding(horizontal = 10.dp, vertical = 6.dp)) }
            item { Text(if (onlyAiring) "✓ Airing" else "Airing", style = YumeType.chip, color = if (onlyAiring) c.accent else c.inkSoft, modifier = Modifier.clip(CircleShape).clickable(role = Role.Switch) { onlyAiring = !onlyAiring }.padding(horizontal = 10.dp, vertical = 6.dp)) }
        }
        val gridState = rememberLazyGridState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(gridCoverMin),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(shown, key = { it.animeId }) { e ->
                    val seen = watched[e.animeId] ?: 0
                    val total = e.episodes
                    PosterCard(
                        title = e.title, coverUrl = e.coverUrl, seed = e.animeId.toString(), coverColor = e.coverColor,
                        subtitle = if (total != null && total > 0) "$seen / $total watched" else e.shelf.label,
                        progress = if (total != null && total > 0 && seen > 0) seen.toFloat() / total else null,
                        onClick = { onOpenAnime(e.animeId) }, onLongClick = { menuFor = e },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            PageScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
        }
    }

    SheetHost(visible = menuFor != null, onDismiss = { menuFor = null }, menu = true) {
        val e = menuFor
        if (e != null) Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(e.title, style = menuTitle, color = c.ink, maxLines = 2, modifier = Modifier.padding(menuTitlePadding))
            Shelf.entries.forEach { s ->
                MenuRow(if (e.shelf == s) YumeIcons.Check else YumeIcons.Bookmark, s.label, selected = e.shelf == s) { library.setShelf(e.animeId, s); menuFor = null }
            }
            doc.lists.forEach { name -> MenuRow(if (name in e.lists) YumeIcons.Check else YumeIcons.Sort, name, selected = name in e.lists) { library.toggleList(e.animeId, name) } }
            MenuRow(YumeIcons.Trash, "Remove from library", destructive = true) { library.remove(e.animeId); menuFor = null }
        }
    }
    if (newList) NewListDialog(onCreate = { library.createList(it); newList = false }, onDismiss = { newList = false })
}

@Composable
private fun NewListDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    val c = Yume.colors
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        title = { Text("New list", style = YumeType.sectionTitle, color = c.ink) },
        text = { app.thraize.yume.core.ui.components.SearchField(name, { name = it }, hint = "List name", onSearch = { if (name.isNotBlank()) onCreate(name) }) },
        confirmButton = { PillButton(onClick = { if (name.isNotBlank()) onCreate(name) }, text = "Create", enabled = name.isNotBlank()) },
        dismissButton = { PillButton(onClick = onDismiss, text = "Cancel", filled = false) },
    )
}


/** The watch-later queue: the shows lined up to watch next, in order, each with arrows to move it and a button to drop it. */
@Composable
private fun QueueBlock(items: List<app.thraize.yume.data.QueuedShow>, open: Boolean, onToggle: () -> Unit, store: app.thraize.yume.data.QueueStore, onOpen: (Int) -> Unit) {
    val c = Yume.colors
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 14.dp).fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Hide the queue" else "Show the queue", onClick = onToggle).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(YumeIcons.Clock, null, tint = c.accent, modifier = Modifier.size(20.dp))
            Text("Watch next · ${items.size}", style = YumeType.button, color = c.ink, modifier = Modifier.weight(1f).padding(start = 12.dp))
            Icon(if (open) YumeIcons.ChevronUp else YumeIcons.ChevronDown, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
        }
        if (open) items.forEachIndexed { i, q ->
            Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(c.hairline))
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(q.animeId) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = YumeType.chip, color = c.inkSoft, modifier = Modifier.width(22.dp))
                app.thraize.yume.core.ui.components.CoverImage(url = q.coverUrl, seed = q.animeId.toString(), tint = app.thraize.yume.core.util.parseHexColor(q.coverColor), modifier = Modifier.width(36.dp).androidx_aspect().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)))
                Text(q.title, style = YumeType.caption, color = c.ink, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                QueueButton(YumeIcons.ChevronUp, "Move up", i > 0) { store.move(q.animeId, -1) }
                QueueButton(YumeIcons.ChevronDown, "Move down", i < items.lastIndex) { store.move(q.animeId, 1) }
                QueueButton(YumeIcons.Close, "Remove from the queue", true) { store.remove(q.animeId) }
            }
        }
    }
}

private fun Modifier.androidx_aspect(): Modifier = this.then(Modifier.aspectRatio(2f / 3f))

@Composable
private fun QueueButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Yume.colors
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (enabled) c.inkSoft else c.inkSoft.copy(alpha = 0.25f), modifier = Modifier.size(18.dp))
    }
}
