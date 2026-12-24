package app.thraize.yume.feature.offline

import app.thraize.yume.core.ui.readableWidth
import app.thraize.yume.core.ui.PageScrollbar
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.HideDockWhile
import app.thraize.yume.core.ui.components.CoverImage
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.SectionHeader
import app.thraize.yume.core.ui.components.YumeDialog
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.ui.theme.pastelFor
import app.thraize.yume.core.util.formatBytes
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.data.downloads.StorageGuard
import app.thraize.yume.domain.PlayRequest
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Episodes saved on this device: how much room they take, what is still coming in, and what is ready to watch. */
@Composable
fun OfflineScreen(
    modifier: Modifier = Modifier,
    downloads: DownloadManager = koinInject(),
    progress: ProgressStore = koinInject(),
    guard: StorageGuard = koinInject(),
    settings: SettingsStore = koinInject(),
    onPlay: (PlayRequest) -> Unit = {},
    onOpenAnime: (Int) -> Unit = {},
) {
    val c = Yume.colors
    val doc by downloads.state.collectAsState()
    val live by downloads.progress.collectAsState()
    val waitingForWifi by downloads.waitingForWifi.collectAsState()
    val prog by progress.state.collectAsState()
    val s by settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmAll by remember { mutableStateOf(false) }
    var confirmWatched by remember { mutableStateOf(false) }
    HideDockWhile(confirmAll || confirmWatched)

    val active = doc.items.filter { it.state != DownloadState.Done }.sortedBy { it.createdAt }
    val ready = doc.items.filter { it.state == DownloadState.Done }
    val shows = ready.groupBy { it.animeId }.values.sortedBy { it.first().title }
    val watched = ready.filter { prog.items["a${it.animeId}:e${it.episode}"]?.watched == true }

    val list = rememberLazyListState()
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().readableWidth().statusBarsPadding()) {
            Text("Offline", style = YumeType.screenTitle, color = c.ink, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp))
            if (doc.items.isEmpty()) {
                EmptyState(
                    icon = YumeIcons.Download, title = "Nothing saved", tint = c.pastels[3],
                    hint = "Save episodes from a show's page, or from the player, to watch them with no connection.", modifier = Modifier.padding(top = 70.dp),
                )
            } else {
                LazyColumn(state = list, contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item(key = "storage") {
                        StorageCard(
                            shows = shows, totalBytes = doc.items.sumOf { it.bytes }, capGb = s.storageCapGb,
                            watchedBytes = watched.sumOf { it.bytes }, watchedCount = watched.size,
                            onDeleteWatched = { confirmWatched = true }, onClearAll = { confirmAll = true },
                        )
                    }
                    if (active.isNotEmpty()) {
                        item(key = "active-h") { SectionHeader("active", YumeIcons.Download, "Saving", null) }
                        items(active, key = { it.id }) { item -> ActiveRow(item, live[item.id], waitingForWifi, downloads, onClick = { onOpenAnime(item.animeId) }) }
                    }
                    if (shows.isNotEmpty()) {
                        item(key = "ready-h") { SectionHeader("ready", YumeIcons.DownloadDone, "Ready to watch", null) }
                        items(shows, key = { "show-${it.first().animeId}" }) { eps ->
                            ShowCard(
                                eps = eps.sortedBy { it.episode }, isWatched = { prog.items["a${it.animeId}:e${it.episode}"]?.watched == true },
                                downloads = downloads, onOpen = { onOpenAnime(eps.first().animeId) },
                                onPlay = { item -> scope.launch { downloads.playRequest(item)?.let(onPlay) } },
                            )
                        }
                    }
                }
            }
        }
        PageScrollbar(list, Modifier.align(Alignment.CenterEnd))
    }

    if (confirmAll) {
        YumeDialog(
            title = "Delete everything saved?", body = "Every saved episode and its subtitles will be removed from this device.",
            confirm = "Delete all", destructive = true, onConfirm = { downloads.deleteAll(); confirmAll = false }, onDismiss = { confirmAll = false },
        )
    }
    if (confirmWatched) {
        YumeDialog(
            title = "Delete watched episodes?", body = "${watched.size} episodes you have already watched (${formatBytes(watched.sumOf { it.bytes })}) will be removed.",
            confirm = "Delete", destructive = true, onConfirm = { guard.deleteWatched(); confirmWatched = false }, onDismiss = { confirmWatched = false },
        )
    }
}

/**
 * The room the saved episodes take, as one bar divided by show, with the two clean-up actions beneath. With a size limit set,
 * the bar also says how much of it is used.
 */
@Composable
private fun StorageCard(
    shows: List<List<DownloadItem>>, totalBytes: Long, capGb: Int, watchedBytes: Long, watchedCount: Int,
    onDeleteWatched: () -> Unit, onClearAll: () -> Unit,
) {
    val c = Yume.colors
    val shape = RoundedCornerShape(24.dp)
    val cap = capGb * 1_000_000_000L
    val ranked = shows.sortedByDescending { list -> list.sumOf { it.bytes } }
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(formatBytes(totalBytes), style = YumeType.wordmark.copy(fontSize = androidx.compose.ui.unit.TextUnit(34f, androidx.compose.ui.unit.TextUnitType.Sp)), color = c.ink)
                Text(if (cap > 0) "of ${capGb} GB limit" else "on this device", style = YumeType.small, color = c.inkSoft)
            }
            Text("${shows.size} ${if (shows.size == 1) "show" else "shows"}", style = YumeType.caption, color = c.inkSoft)
        }
        // One bar, a stretch for each show, in its own cover colour; the limit, when there is one, is the full width.
        val barTotal = maxOf(totalBytes, cap, 1L).toFloat()
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(c.inkSoft.copy(alpha = 0.14f))) {
            ranked.forEach { list ->
                val w = list.sumOf { it.bytes } / barTotal
                if (w > 0.002f) Box(Modifier.weight(w).height(12.dp).background(parseHexColor(list.first().coverColor) ?: c.pastelFor(list.first().title)))
            }
            val rest = (barTotal - totalBytes) / barTotal
            if (rest > 0.001f) Spacer(Modifier.weight(rest))
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ranked.take(3).forEach { list ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(parseHexColor(list.first().coverColor) ?: c.pastelFor(list.first().title)))
                    Text(list.first().title, style = YumeType.small, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(formatBytes(list.sumOf { it.bytes }), style = YumeType.small, color = c.inkSoft)
                }
            }
            if (ranked.size > 3) Text("and ${ranked.size - 3} more", style = YumeType.small, color = c.inkSoft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextAction(
                if (watchedCount > 0) "Delete watched · ${formatBytes(watchedBytes)}" else "Nothing watched yet",
                color = if (watchedCount > 0) c.accent else c.inkSoft, enabled = watchedCount > 0, onClick = onDeleteWatched,
            )
            Spacer(Modifier.weight(1f))
            TextAction("Clear all", color = c.statusCancelled, onClick = onClearAll)
        }
    }
}

@Composable
private fun TextAction(text: String, color: androidx.compose.ui.graphics.Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text, style = YumeType.button, color = color,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

/** An episode still coming in: its picture, what it is, a thin line for how far, and the buttons that apply. */
@Composable
private fun ActiveRow(item: DownloadItem, live: Float?, waitingForWifi: Boolean, downloads: DownloadManager, onClick: () -> Unit) {
    val c = Yume.colors
    val shape = RoundedCornerShape(20.dp)
    val fraction by androidx.compose.animation.core.animateFloatAsState((live ?: item.fraction).coerceIn(0f, 1f), label = "download")
    // Until the stream's list of parts is read there is nothing to count yet: say so, and keep the bar moving.
    val preparing = item.state == DownloadState.Downloading && item.totalUnits == 0 && item.totalBytes == 0L && (live ?: 0f) == 0f
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape).clickable(role = Role.Button, onClick = onClick).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverImage(url = item.coverUrl, seed = item.animeId.toString(), tint = parseHexColor(item.coverColor), contentDescription = item.title, modifier = Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = YumeType.cardTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Episode ${item.episode}${item.episodeTitle?.let { " · $it" } ?: ""}", style = YumeType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                val line = when (item.state) {
                    DownloadState.Downloading -> if (preparing) "Preparing…" else buildString {
                        append("${(fraction * 100).toInt()}%")
                        if (item.totalUnits > 0) append(" · ${item.doneUnits} of ${item.totalUnits} parts")
                        if (item.bytes > 0) append(" · ${formatBytes(item.bytes)}")
                    }
                    DownloadState.Queued -> if (waitingForWifi) "Waiting for Wi-Fi" else "Waiting"
                    DownloadState.Paused -> "Paused · ${(fraction * 100).toInt()}%"
                    DownloadState.Failed -> item.error ?: "Failed"
                    DownloadState.Done -> formatBytes(item.bytes)
                }
                Text(line, style = YumeType.small, color = if (item.state == DownloadState.Failed) c.statusCancelled else c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            when (item.state) {
                DownloadState.Downloading, DownloadState.Queued -> RoundAction(YumeIcons.Pause, "Pause", c.accent) { downloads.pause(item.id) }
                else -> RoundAction(if (item.state == DownloadState.Failed) YumeIcons.Refresh else YumeIcons.Play, "Resume", c.accent) { downloads.resume(item.id) }
            }
            RoundAction(YumeIcons.Close, "Cancel", c.inkSoft) { downloads.delete(item.id) }
        }
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.accentSoft)) {
            if (preparing) {
                val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "preparing")
                val x by t.animateFloat(-0.3f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100)), label = "sweep")
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(4.dp)) {
                    Box(Modifier.offset(x = maxWidth * x).width(maxWidth * 0.3f).height(4.dp).clip(CircleShape).background(c.accent))
                }
            } else {
                Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(if (item.state == DownloadState.Failed) c.statusCancelled else c.accent))
            }
        }
    }
}

@Composable
private fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/**
 * A show's saved episodes: its cover and what is next to watch up top with a play button, then the first few episodes, the
 * rest folded away behind "Show more".
 */
@Composable
private fun ShowCard(
    eps: List<DownloadItem>, isWatched: (DownloadItem) -> Boolean, downloads: DownloadManager,
    onOpen: () -> Unit, onPlay: (DownloadItem) -> Unit,
) {
    val c = Yume.colors
    val shape = RoundedCornerShape(24.dp)
    val first = eps.first()
    val next = eps.firstOrNull { !isWatched(it) } ?: eps.first()
    var all by remember { mutableStateOf(false) }
    val shown = if (all) eps else eps.take(3)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape).animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${first.title}", onClick = onOpen).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CoverImage(url = first.coverUrl, seed = first.animeId.toString(), tint = parseHexColor(first.coverColor), contentDescription = first.title, modifier = Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(first.title, style = YumeType.sectionTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${eps.size} ${if (eps.size == 1) "episode" else "episodes"} · ${formatBytes(eps.sumOf { it.bytes })}", style = YumeType.small, color = c.inkSoft)
                Text("${if (isWatched(next)) "Replay" else "Next"} · Episode ${next.episode}", style = YumeType.small, color = c.accent)
            }
            Box(Modifier.size(50.dp).clip(CircleShape).background(c.accent).clickable(role = Role.Button, onClickLabel = "Play episode ${next.episode}") { onPlay(next) }, contentAlignment = Alignment.Center) {
                Icon(YumeIcons.Play, "Play", tint = c.onAccent, modifier = Modifier.size(24.dp))
            }
        }
        shown.forEach { item ->
            Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(c.hairline))
            val seen = isWatched(item)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Play episode ${item.episode}") { onPlay(item) }.padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (seen) c.statusOngoing.copy(alpha = 0.18f) else c.accentSoft), contentAlignment = Alignment.Center) {
                    if (seen) Icon(YumeIcons.Check, "Watched", tint = c.statusOngoing, modifier = Modifier.size(15.dp))
                    else Text("${item.episode}", style = YumeType.small, color = c.accent)
                }
                Column(Modifier.weight(1f).padding(vertical = 11.dp)) {
                    Text(item.episodeTitle ?: "Episode ${item.episode}", style = YumeType.caption, color = if (seen) c.inkSoft else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${item.mode.label} · ${formatBytes(item.bytes)}", style = YumeType.small, color = c.inkSoft)
                }
                RoundAction(YumeIcons.Trash, "Delete", c.inkSoft) { downloads.delete(item.id) }
            }
        }
        if (eps.size > 3) {
            Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(c.hairline))
            Text(
                if (all) "Show less" else "Show ${eps.size - 3} more", style = YumeType.button, color = c.accent,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { all = !all }.padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}
