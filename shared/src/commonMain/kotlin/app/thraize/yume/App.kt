package app.thraize.yume

import org.koin.compose.viewmodel.koinViewModel
import app.thraize.yume.feature.you.YouDesktop
import app.thraize.yume.feature.explore.ExploreViewModel
import app.thraize.yume.core.ui.components.YumeSidebar
import app.thraize.yume.core.ui.components.DesktopToolbar
import app.thraize.yume.core.ui.TipLayer
import app.thraize.yume.core.ui.TipController
import app.thraize.yume.core.ui.ShellCommands
import app.thraize.yume.core.ui.ShellCommand
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.LocalTips
import app.thraize.yume.core.ui.LocalDesktop
import app.thraize.yume.core.ui.DESKTOP_MIN_WIDTH
import app.thraize.yume.core.nav.PageStack
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.nav.Navigator
import app.thraize.yume.core.nav.Route
import app.thraize.yume.core.nav.StackHost
import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.ui.DockController
import app.thraize.yume.core.ui.LocalDockController
import app.thraize.yume.core.ui.LocalLandscape
import app.thraize.yume.core.ui.LocalWide
import app.thraize.yume.core.ui.PlatformBackHandler
import app.thraize.yume.core.ui.SystemBarsEffect
import app.thraize.yume.core.ui.components.YumeDock
import app.thraize.yume.core.ui.components.YumeRail
import app.thraize.yume.core.ui.components.Tab
import app.thraize.yume.core.ui.horizontalSafeArea
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeTheme
import app.thraize.yume.core.platform.QuickActions
import app.thraize.yume.data.AiringAlerts
import app.thraize.yume.data.ContinueWatching
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.ThemeMode
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.di.ImageClientQualifier
import app.thraize.yume.feature.browse.BrowseScreen
import app.thraize.yume.feature.detail.DetailScreen
import app.thraize.yume.feature.explore.ExploreScreen
import app.thraize.yume.feature.home.HomeScreen
import app.thraize.yume.feature.library.LibraryScreen
import app.thraize.yume.feature.offline.OfflineScreen
import app.thraize.yume.feature.player.PlayerHost
import app.thraize.yume.feature.player.PlayerSession
import app.thraize.yume.feature.schedule.ScheduleScreen
import app.thraize.yume.feature.stats.StatsScreen
import app.thraize.yume.feature.you.SettingsScreen
import app.thraize.yume.feature.you.YouScreen
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import io.ktor.client.HttpClient
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Room for cover art and thumbnails on disk; the least recently used go first. */
private const val IMAGE_CACHE_BYTES = 256L * 1024 * 1024

@Composable
fun App() {
    // Cover art goes through our own bare Ktor client: honest User-Agent, never any auth headers.
    val imageClient: HttpClient = koinInject(ImageClientQualifier)
    val dirs: AppDirs = koinInject()
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .diskCache { DiskCache.Builder().directory(dirs.images).maxSizeBytes(IMAGE_CACHE_BYTES).build() }
            .components { add(KtorNetworkFetcherFactory(imageClient)) }
            .crossfade(true)
            .build()
    }

    val settings: SettingsStore = koinInject()
    val data by settings.state.collectAsState()
    val dark = when (data.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    YumeTheme(darkTheme = dark) {
        SystemBarsEffect(dark, followSystem = data.theme == ThemeMode.System)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalLandscape provides (maxWidth > maxHeight),
                LocalDesktop provides (LocalWindowControls.current != null && maxWidth >= DESKTOP_MIN_WIDTH),
                // A desktop window too narrow for its own layout is a phone, never a tablet.
                LocalWide provides (LocalWindowControls.current == null && minOf(maxWidth, maxHeight) >= 600.dp),
            ) {
                YumeRoot()
            }
        }
    }
}

@Composable
private fun YumeRoot() {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var focusSearch by remember { mutableStateOf(false) }
    val tab = Tab.entries[tabIndex]
    val nav = remember { Navigator() }
    val homeListState = rememberLazyListState()
    val wide = LocalWide.current
    val desktop = LocalDesktop.current
    val dockController = remember { DockController() }
    val scope = rememberCoroutineScope()
    val continueWatching: ContinueWatching = koinInject()
    val downloads: DownloadManager = koinInject()
    val playerSession: PlayerSession = koinInject()
    val saved by downloads.state.collectAsState()
    // Something is saving right now: a dot on the Offline tab.
    val saving = saved.items.any { it.state == DownloadState.Downloading || it.state == DownloadState.Queued }
    val badges = if (saving) setOf(Tab.Offline) else emptySet()

    PlatformBackHandler(enabled = nav.stack.isNotEmpty()) { nav.pop() }

    // Keep next week's airing notifications in step with the library each time the app opens.
    val airingAlerts: AiringAlerts = koinInject()
    val progressStore: ProgressStore = koinInject()
    val storageGuard: app.thraize.yume.data.downloads.StorageGuard = koinInject()
    LaunchedEffect(Unit) { airingAlerts.refresh(); storageGuard.enforce() }

    // A home-screen quick action or a tapped notification asks for somewhere to go.
    val pendingAction by QuickActions.pending.collectAsState()
    LaunchedEffect(pendingAction) {
        val action = pendingAction
        when {
            action == QuickActions.CONTINUE -> ProgressStore.continueWatching(progressStore.value.items, 1).firstOrNull()?.let { p -> continueWatching.request(p)?.let { playerSession.open(it) } }
            action == QuickActions.TODAY -> { nav.stack.clear(); tabIndex = Tab.Schedule.ordinal }
            action == QuickActions.SURPRISE -> { nav.stack.clear(); focusSearch = false; tabIndex = Tab.Explore.ordinal }
            // A tapped widget row resumes that exact episode.
            action?.startsWith("resume:") == true -> progressStore.value.items[action.removePrefix("resume:")]?.let { p -> continueWatching.request(p)?.let { playerSession.open(it) } }
            // A tapped airing notification opens that show.
            action?.startsWith("anime:") == true -> action.removePrefix("anime:").toIntOrNull()?.let { nav.stack.clear(); nav.push(Route.Detail(it)) }
            else -> return@LaunchedEffect
        }
        QuickActions.consume()
    }

    val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
        CompositionLocalProvider(LocalDockController provides dockController) {
            Crossfade(targetState = tab, modifier = contentModifier, animationSpec = tween(240), label = "tab") { current ->
                when (current) {
                    Tab.Home -> HomeScreen(
                        listState = homeListState,
                        onSearchClick = { focusSearch = true; tabIndex = Tab.Explore.ordinal },
                        onOpenOffline = { tabIndex = Tab.Offline.ordinal },
                        onOpenAnime = { nav.push(Route.Detail(it)) },
                        onContinue = { p -> scope.launch { continueWatching.request(p)?.let { playerSession.open(it) } } },
                        onOpenBrowse = { nav.push(Route.Browse(it)) },
                    )
                    Tab.Schedule -> ScheduleScreen(onOpenAnime = { nav.push(Route.Detail(it)) })
                    Tab.Explore -> ExploreScreen(focusSearch = focusSearch, onOpenAnime = { nav.push(Route.Detail(it)) })
                    Tab.Library -> LibraryScreen(onOpenAnime = { nav.push(Route.Detail(it)) }, onExplore = { tabIndex = Tab.Explore.ordinal })
                    Tab.Offline -> OfflineScreen(onPlay = { playerSession.open(it) }, onOpenAnime = { nav.push(Route.Detail(it)) })
                    Tab.You -> if (desktop) YouDesktop(onOpenStats = { nav.push(Route.Stats) }) else YouScreen(onOpenSettings = { nav.push(Route.Settings(it)) }, onOpenStats = { nav.push(Route.Stats) })
                }
            }
        }
    }

    val routeContent: @Composable (Route) -> Unit = { route ->
        when (route) {
            is Route.Detail -> DetailScreen(
                animeId = route.animeId,
                onBack = { nav.pop() },
                onPlay = { playerSession.open(it) },
                onOpenAnime = { nav.push(Route.Detail(it)) },
                onOpenGenre = { nav.push(Route.Browse(BrowseSpec.Genre(it))) },
            )
            is Route.Browse -> PushedScreen { BrowseScreen(spec = route.spec, onBack = { nav.pop() }, onOpenAnime = { nav.push(Route.Detail(it)) }) }
            is Route.Stats -> PushedScreen { StatsScreen(onBack = { nav.pop() }) }
            is Route.Settings -> PushedScreen { SettingsScreen(page = route.page, onBack = { nav.pop() }) }
        }
    }

    // Keys that go somewhere, in a window of any width. The page that is showing listens for Refresh itself.
    LaunchedEffect(desktop) {
        fun open(to: Tab, search: Boolean) { playerSession.minimize(); nav.stack.clear(); focusSearch = search; tabIndex = to.ordinal }
        ShellCommands.flow.collect { command ->
            when (command) {
                is ShellCommand.OpenTab -> Tab.entries.getOrNull(command.index)?.let { open(it, search = false) }
                ShellCommand.Search -> if (!desktop) open(Tab.Explore, search = true) // the desktop layout has a field of its own
                ShellCommand.Refresh -> Unit
            }
        }
    }

    if (desktop) {
        DesktopShell(tab, { nav.stack.clear(); focusSearch = false; tabIndex = it.ordinal }, badges, nav, tabContent, routeContent)
        return
    }

    // Screens stack over the tabs, iOS style: they slide in from the right, and a swipe from the left edge takes you back.
    // Not in a narrow desktop window: a mouse has Esc and its own back button, and dragging from the edge is never meant as "back".
    val touch = LocalWindowControls.current == null
    CompositionLocalProvider(LocalDockController provides dockController) {
        Box(Modifier.fillMaxSize()) {
            StackHost(
                nav = nav,
                edgeSwipe = { touch },
                base = {
                    Box(Modifier.fillMaxSize().background(Yume.colors.canvas).horizontalSafeArea()) {
                        if (wide) {
                            Row(Modifier.fillMaxSize()) {
                                YumeRail(
                                    selected = tab,
                                    onSelect = { focusSearch = false; tabIndex = it.ordinal },
                                    badges = badges,
                                    modifier = Modifier.align(Alignment.CenterVertically).padding(start = 18.dp),
                                )
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                                    Box(Modifier.widthIn(max = 1080.dp).fillMaxHeight()) { tabContent(Modifier.fillMaxSize()) }
                                }
                            }
                        } else {
                            tabContent(Modifier.fillMaxSize())
                        }

                        // Soft fade so status-bar icons stay legible when content scrolls underneath.
                        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        Box(
                            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(statusBar + 14.dp)
                                .background(Brush.verticalGradient(listOf(Yume.colors.canvas, Yume.colors.canvas.copy(alpha = 0f)))),
                        )
                        if (!wide) BottomDock(tab, { focusSearch = false; tabIndex = it.ordinal }, badges, dockController.hidden)
                    }
                },
                screen = routeContent,
            )

            // The mini player rides above the dock whenever the player is shrunk, on every screen but the player itself.
            // A show's page keeps the dock, so you can jump to any tab from it. Tapping a tab leaves the show.
            if (!wide && nav.top is Route.Detail) {
                Box(Modifier.fillMaxSize()) {
                    BottomDock(tab, { focusSearch = false; nav.stack.clear(); tabIndex = it.ordinal }, badges, dockController.hidden)
                }
            }

            // The one player: a bar above the dock when minimized, the whole screen when open, morphing in between.
            PlayerHost(miniBottom = if (wide) 16.dp else 92.dp, hideMini = dockController.hidden)
        }
    }
}

/**
 * The desktop's frame: the sidebar down the left, a toolbar with the search over the page, and pages that open beside the
 * sidebar instead of covering it. The player still covers everything, and folds into a card at the bottom right.
 */
@Composable
private fun DesktopShell(
    tab: Tab, onTab: (Tab) -> Unit, badges: Set<Tab>, nav: Navigator,
    tabContent: @Composable (Modifier) -> Unit, routeContent: @Composable (Route) -> Unit,
) {
    val session: PlayerSession = koinInject()
    val tips = remember { TipController() }
    val searchFocus = remember { FocusRequester() }
    var draft by remember { mutableStateOf("") }
    // Explore's search belongs to Explore, which only loads once it is first opened: until then the toolbar keeps the text.
    var exploring by remember { mutableStateOf(false) }
    if (tab == Tab.Explore) exploring = true
    val explore: ExploreViewModel? = if (exploring) koinViewModel() else null
    val query = remember(explore) {
        if (draft.isNotEmpty()) explore?.setQuery(draft)
        explore?.state
    }?.collectAsState()?.value?.query ?: draft

    LaunchedEffect(Unit) {
        ShellCommands.flow.collect { if (it == ShellCommand.Search) { session.minimize(); searchFocus.requestFocus() } }
    }

    CompositionLocalProvider(LocalTips provides tips) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Yume.colors.canvas)) {
            val compact = maxWidth < 1080.dp
            Row(Modifier.fillMaxSize()) {
                YumeSidebar(tab, onTab, compact, badges = badges)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    DesktopToolbar(
                        canGoBack = nav.stack.isNotEmpty(), onBack = { nav.pop() },
                        query = if (tab == Tab.Explore) query else "", // elsewhere it would look like it filters that page
                        onQuery = { text -> draft = text; explore?.setQuery(text); if (text.isNotEmpty()) onTab(Tab.Explore) },
                        onSearch = { onTab(Tab.Explore) }, focus = searchFocus,
                    )
                    PageStack(nav, Modifier.weight(1f).fillMaxWidth(), base = { tabContent(Modifier.fillMaxSize()) }, screen = routeContent)
                }
            }
            PlayerHost(miniBottom = 18.dp, hideMini = false)
            TipLayer(tips)
        }
    }
}

/**
 * The floating tab dock with the soft fade behind it, pinned to the bottom of its [BoxScope]. Content fades out behind the
 * dock instead of showing through it. Both slip away while a sheet or dialog needs the whole screen (see HideDockWhile).
 */
@Composable
private fun BoxScope.BottomDock(selected: Tab, onSelect: (Tab) -> Unit, badges: Set<Tab>, hidden: Boolean) {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AnimatedVisibility(visible = !hidden, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxWidth().height(navBar + 120.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Yume.colors.canvas.copy(alpha = 0.97f)))))
    }
    AnimatedVisibility(visible = !hidden, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
        YumeDock(selected = selected, onSelect = onSelect, badges = badges, modifier = Modifier.navigationBarsPadding().padding(bottom = 14.dp))
    }
}

/** A screen pushed over the tabs: without its own canvas the tab underneath would show through. */
@Composable
private fun PushedScreen(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Yume.colors.canvas).horizontalSafeArea()) { content() }
}
