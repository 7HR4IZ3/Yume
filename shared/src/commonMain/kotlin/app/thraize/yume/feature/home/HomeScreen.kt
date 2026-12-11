package app.thraize.yume.feature.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.ui.LocalLandscape
import app.thraize.yume.core.ui.components.AnimeCard
import app.thraize.yume.core.ui.components.CoverImage
import app.thraize.yume.core.ui.components.EmptyState
import app.thraize.yume.core.ui.components.HeroSkeleton
import app.thraize.yume.core.ui.components.PagerDots
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.PosterCard
import app.thraize.yume.core.ui.components.PullToRefresh
import app.thraize.yume.core.ui.components.RailSkeleton
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.components.SectionHeader
import app.thraize.yume.core.ui.components.StatChip
import app.thraize.yume.core.ui.components.StatusDot
import app.thraize.yume.core.ui.components.SuggestionChip
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.core.util.timeOfDay
import app.thraize.yume.domain.ScheduleItem
import app.thraize.yume.core.util.ratingText
import app.thraize.yume.core.util.timeLeftText
import app.thraize.yume.data.HistoryStore
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.WatchProgress
import app.thraize.yume.domain.Anime
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    viewModel: HomeViewModel = koinViewModel(),
    onSearchClick: () -> Unit = {},
    onOpenOffline: () -> Unit = {},
    onOpenAnime: (Int) -> Unit = {},
    /** Pick up an unfinished episode. */
    onContinue: (WatchProgress) -> Unit = {},
    /** A row's arrow, or a genre chip: open that list. */
    onOpenBrowse: (BrowseSpec) -> Unit = {},
    progressStore: ProgressStore = koinInject(),
    history: HistoryStore = koinInject(),
    library: app.thraize.yume.data.LibraryStore = koinInject(),
) {
    val state by viewModel.state.collectAsState()
    val progress by progressStore.state.collectAsState()
    val viewed by history.state.collectAsState()
    val continueItems = remember(progress) { ProgressStore.continueWatching(progress.items) }
    val lib by library.state.collectAsState()
    val airingToday = remember(state.today, lib) { val mine = lib.entries.mapTo(HashSet()) { it.animeId }; state.today.filter { it.anime.id in mine } }
    val stuck by remember { derivedStateOf { listState.canScrollBackward } }

    PullToRefresh(
        refreshing = state.loading && (state.hero.isNotEmpty() || state.rails.isNotEmpty()),
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
        indicatorTop = 84.dp,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = 140.dp),
        ) {
            stickyHeader(key = "sticky") {
                StickyBar(
                    stuck = stuck,
                    canContinue = continueItems.isNotEmpty(),
                    onSearch = onSearchClick,
                    onContinue = { continueItems.firstOrNull()?.let(onContinue) },
                    onOffline = onOpenOffline,
                )
            }
            if (continueItems.isNotEmpty()) {
                item(key = "continue") { ContinueRow(continueItems, onContinue) }
            }
            if (airingToday.isNotEmpty()) item(key = "today") { AiringTodayRow(airingToday) { onOpenAnime(it) } }
            when {
                state.hero.isNotEmpty() || state.rails.isNotEmpty() -> {
                    if (state.hero.isNotEmpty()) item(key = "hero") { HeroCarousel(state.hero) { onOpenAnime(it.id) } }
                    items(state.rails, key = { it.id }) { rail ->
                        RailRow(rail, onOpen = { onOpenAnime(it.id) }, onMore = { onOpenBrowse(rail.spec) })
                    }
                    item(key = "moods") { MoodStrip(lib.entries, onOpenBrowse) }
                    item(key = "genres") { GenreStrip { onOpenBrowse(BrowseSpec.Genre(it)) } }
                    if (viewed.viewed.isNotEmpty()) {
                        item(key = "viewed") { ViewedRow(viewed.viewed, onOpenAnime) }
                    }
                }
                state.error -> item(key = "error") {
                    EmptyState(
                        icon = YumeIcons.CloudOff,
                        title = "Can't reach AniList",
                        hint = "Check your connection. Your library and files still work offline.",
                        tint = Yume.colors.pastels[5],
                        modifier = Modifier.padding(top = 80.dp),
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PillButton(onClick = viewModel::load, text = "Retry", icon = YumeIcons.Refresh)
                                PillButton(onClick = onOpenOffline, text = "Files", icon = YumeIcons.Download, filled = false)
                            }
                        },
                    )
                }
                else -> {
                    item(key = "hero-skeleton") { HeroSkeleton() }
                    item(key = "rail-skeleton") { RailSkeleton() }
                }
            }
        }
    }
}

@Composable
private fun Wordmark(modifier: Modifier = Modifier) {
    val c = Yume.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("yume", style = YumeType.wordmark, color = c.ink)
        Box(Modifier.padding(start = 3.dp, top = 14.dp).size(8.dp).clip(CircleShape).background(c.accent))
    }
}

/** Stays pinned while the page scrolls. It turns solid (and clears the status bar) once it reaches the top. */
@Composable
private fun StickyBar(
    stuck: Boolean,
    canContinue: Boolean,
    onSearch: () -> Unit,
    onContinue: () -> Unit,
    onOffline: () -> Unit,
) {
    val c = Yume.colors
    val alpha by animateFloatAsState(
        targetValue = if (stuck) 0.97f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "barAlpha",
    )
    Column(Modifier.fillMaxWidth().background(c.canvas.copy(alpha = alpha)).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SearchPill(stuck = stuck, onSearch = onSearch, modifier = Modifier.weight(1f))
            if (canContinue) {
                RoundIconButton(
                    icon = YumeIcons.Play,
                    contentDescription = "Continue watching",
                    onClick = onContinue,
                    container = c.accent,
                    tint = c.onAccent,
                )
            }
            RoundIconButton(YumeIcons.Download, "Files on this device", onOffline)
        }
        if (stuck) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline.copy(alpha = alpha)))
    }
}

/**
 * The wordmark and the search field share one line. Pinning drives a single 0..1 progress: the field grows leftward
 * over the wordmark (which fades and drifts under it) until it fills the line, then settles back when the page returns
 * to the top. Only layout/draw phases read the progress, so the animation never recomposes per frame.
 */
@Composable
private fun SearchPill(stuck: Boolean, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val c = Yume.colors
    val density = LocalDensity.current
    val pin = animateFloatAsState(
        targetValue = if (stuck) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "pin",
    )
    var wordmarkWidth by remember { mutableIntStateOf(0) }
    val gap = with(density) { 12.dp.roundToPx() }
    val drift = with(density) { 14.dp.toPx() }
    val roomy by remember { derivedStateOf { pin.value > 0.55f } }

    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Wordmark(
            Modifier
                .onSizeChanged { wordmarkWidth = it.width }
                .graphicsLayer {
                    val t = pin.value
                    alpha = (1f - t * 1.5f).coerceIn(0f, 1f)
                    translationX = -drift * t
                },
        )
        Row(
            Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val start = ((wordmarkWidth + gap) * (1f - pin.value)).roundToInt()
                    val width = (constraints.maxWidth - start).coerceAtLeast(0)
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(start, 0) }
                }
                .height(44.dp)
                .clip(CircleShape)
                .background(c.surface)
                .border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Search", onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(YumeIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
            Text(
                if (roomy) "Search anime" else "Search",
                style = YumeType.caption,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// region Hero

@Composable
private fun HeroCarousel(items: List<Anime>, onOpen: (Anime) -> Unit) {
    val pager = rememberPagerState(pageCount = { items.size })
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 30.dp),
            pageSpacing = 14.dp,
            key = { items[it].id },
            modifier = Modifier.fillMaxWidth().height(if (LocalLandscape.current) 330.dp else 440.dp),
        ) { page ->
            val anime = items[page]
            val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            HeroCard(anime, offset) { onOpen(anime) }
        }
        PagerDots(pager)
    }
}

@Composable
private fun HeroCard(anime: Anime, pageOffset: Float, onClick: () -> Unit) {
    val c = Yume.colors
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxSize()
            .padding(vertical = 14.dp)
            .graphicsLayer {
                val distance = abs(pageOffset).coerceIn(0f, 1f)
                val s = 1f - 0.07f * distance
                scaleX = s
                scaleY = s
                alpha = 1f - 0.35f * distance
            }
            .shadow(16.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.3f))
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        // Parallax: the cover drifts against the swipe, oversized so its edges never show.
        CoverImage(
            url = anime.coverUrl,
            seed = anime.id.toString(),
            tint = parseHexColor(anime.coverColor),
            contentDescription = anime.title,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationX = pageOffset * size.width * 0.12f
                scaleX = 1.25f
                scaleY = 1.25f
            },
        )
        // The title sits straight on the picture over a deep gradient, so the cover stays the star of the card.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.62f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.9f)))))
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 22.dp, end = 18.dp, bottom = 22.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    anime.scoreOutOf10?.let { HeroTag(ratingText(it), YumeIcons.Star, c.star) }
                    anime.episodes?.let { HeroTag("$it eps", YumeIcons.Play, Color.White.copy(alpha = 0.85f)) }
                }
                Text(anime.title, style = YumeType.heroTitle.copy(fontSize = 24.sp, lineHeight = 28.sp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                val byline = (anime.studios.take(1) + anime.genres.take(2)).filter { it.isNotBlank() }.joinToString(" · ")
                if (byline.isNotEmpty()) {
                    Text(byline, style = YumeType.small, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(YumeIcons.Play, "Open", tint = Color(0xFF111016), modifier = Modifier.size(26.dp))
            }
        }
    }
}

/** A small frosted tag on the hero: the score, the episode count. */
@Composable
private fun HeroTag(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(13.dp))
        Text(text, style = YumeType.chip, color = Color.White)
    }
}

// endregion

// region Rows

@Composable
private fun RailRow(rail: Rail, onOpen: (Anime) -> Unit, onMore: () -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader(rail.id, rail.icon, rail.label, onMore)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(rail.items, key = { it.id }) { anime ->
                AnimeCard(anime, onClick = { onOpen(anime) }, modifier = Modifier.width(128.dp))
            }
        }
    }
}

/** Unfinished episodes, newest first: tap one to pick up where it stopped. */
@Composable
private fun ContinueRow(items: List<WatchProgress>, onContinue: (WatchProgress) -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        SectionHeader("continue", YumeIcons.Play, "Continue watching")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { it.key }) { p ->
                PosterCard(
                    title = p.title,
                    coverUrl = p.coverUrl,
                    seed = p.animeId?.toString() ?: p.key,
                    coverColor = p.coverColor,
                    progress = p.fraction,
                    subtitle = listOfNotNull(p.subtitle, timeLeftText(p.durationMs - p.positionMs)).joinToString(" · "),
                    onClick = { onContinue(p) },
                    modifier = Modifier.width(128.dp),
                )
            }
        }
    }
}

@Composable
private fun ViewedRow(items: List<app.thraize.yume.data.ViewedAnime>, onOpen: (Int) -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader("viewed", YumeIcons.Clock, "Recently viewed")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { it.animeId }) { v ->
                PosterCard(
                    title = v.title,
                    coverUrl = v.coverUrl,
                    seed = v.animeId.toString(),
                    coverColor = v.coverColor,
                    onClick = { onOpen(v.animeId) },
                    modifier = Modifier.width(110.dp),
                )
            }
        }
    }
}

/** Genres as a strip of chips: better picked than scrolled through as rows. */
@Composable
private fun GenreStrip(onTap: (String) -> Unit) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader("genres", YumeIcons.Leaf, "Browse by genre")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(HomeGenres, key = { it }) { genre -> SuggestionChip(genre, onClick = { onTap(genre) }) }
        }
    }
}

// endregion

/** Shows in the library that air today, with the time: "Expected today". */
@Composable
private fun AiringTodayRow(items: List<ScheduleItem>, onOpen: (Int) -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        SectionHeader("today", YumeIcons.Clock, "Airing today")
        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items, key = { it.id }) { s ->
                PosterCard(
                    title = s.anime.title, coverUrl = s.anime.coverUrl, seed = s.anime.id.toString(), coverColor = s.anime.coverColor,
                    badge = "Ep ${s.episode}", subtitle = timeOfDay(s.airingAt),
                    onClick = { onOpen(s.anime.id) }, modifier = Modifier.width(128.dp),
                )
            }
        }
    }
}


/**
 * "What's the mood?": a row of tiles, each a ready-made filter, then, if the library has something loved, "Because you liked"
 * tiles that open what people who liked that show also watched.
 */
@Composable
private fun MoodStrip(library: List<app.thraize.yume.data.LibraryEntry>, onOpen: (BrowseSpec) -> Unit) {
    val c = Yume.colors
    val liked = library.filter { it.shelf == app.thraize.yume.data.Shelf.Completed || it.shelf == app.thraize.yume.data.Shelf.Watching }.take(2)
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader("moods", YumeIcons.Sparkle, "What's the mood?")
        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(app.thraize.yume.data.Moods.all, key = { _, m -> m.key }) { i, m ->
                MoodTile(m.label, m.hint, c.pastels[i % c.pastels.size]) { onOpen(BrowseSpec.Mood(m.key, m.label)) }
            }
            itemsIndexed(liked, key = { _, e -> "liked-${e.animeId}" }) { i, e ->
                MoodTile("Because you liked", e.title, c.pastels[(i + 3) % c.pastels.size]) { onOpen(BrowseSpec.Similar(e.animeId, e.title)) }
            }
        }
    }
}

@Composable
private fun MoodTile(title: String, hint: String, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val c = Yume.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.width(160.dp).height(104.dp).clip(shape).background(tint).clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = YumeType.cardTitle.copy(fontSize = 15.sp, lineHeight = 19.sp), color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(hint, style = YumeType.small, color = c.ink.copy(alpha = 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
