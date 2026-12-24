package app.thraize.yume.di

import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.core.network.createAniListClient
import app.thraize.yume.core.network.createDownloadClient
import app.thraize.yume.core.network.createImageClient
import app.thraize.yume.core.network.createMiruroClient
import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.storage.AppScope
import app.thraize.yume.core.storage.JsonStore
import app.thraize.yume.core.storage.MediaUrlProvider
import app.thraize.yume.core.util.nowMillis
import app.thraize.yume.core.util.todayYearMonth
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.data.DateProvider
import app.thraize.yume.data.DocStore
import app.thraize.yume.data.HistoryDoc
import app.thraize.yume.data.HistoryStore
import app.thraize.yume.data.LibraryDoc
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.data.LocalMediaDoc
import app.thraize.yume.data.LocalMediaStore
import app.thraize.yume.data.ProgressDoc
import app.thraize.yume.data.QueueDoc
import app.thraize.yume.data.QueueStore
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.Settings
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.TitlePrefsDoc
import app.thraize.yume.data.TitlePrefsStore
import app.thraize.yume.data.ContinueWatching
import app.thraize.yume.feature.player.PlayerSession
import app.thraize.yume.feature.player.PlayerViewModel
import app.thraize.yume.data.BackupManager
import app.thraize.yume.data.SubtitleWrapper
import app.thraize.yume.data.AiringAlerts
import app.thraize.yume.core.platform.NetworkMonitor
import app.thraize.yume.data.SubtitleLoader
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.StorageGuard
import app.thraize.yume.data.downloads.LocalMediaServer
import app.thraize.yume.data.downloads.DownloadsDoc
import app.thraize.yume.data.remote.AniListApi
import app.thraize.yume.data.remote.miruro.MiruroClient
import app.thraize.yume.data.source.MiruroSource
import app.thraize.yume.data.source.PlaybackResolver
import app.thraize.yume.data.source.WatchSource
import io.ktor.client.HttpClient
import org.koin.core.qualifier.named
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.KSerializer
import okio.FileSystem
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

val ImageClientQualifier = named("images")
val MiruroHttp = named("miruro")
val DownloadHttp = named("downloads")

/** One JSON document in the app's data folder, as an observable store. */
private fun <T : Any> Scope.doc(file: String, serializer: KSerializer<T>, default: T): DocStore<T> =
    DocStore(JsonStore(get<FileSystem>(), get<AppDirs>().data / file, serializer, default), get<AppScope>().scope)

/** Platform modules must provide [okio.FileSystem], [AppDirs], [app.thraize.yume.core.platform.PlatformFiles], [NetworkMonitor] and [app.thraize.yume.core.platform.AlertScheduler]. */
val appModule = module {
    single { AppScope(CoroutineScope(SupervisorJob() + Dispatchers.Default)) }

    single { SettingsStore(doc("settings.json", Settings.serializer(), Settings())) }
    single { LibraryStore(doc("library.json", LibraryDoc.serializer(), LibraryDoc()), ::nowMillis) }
    single { ProgressStore(doc("progress.json", ProgressDoc.serializer(), ProgressDoc())) }
    single { LocalMediaStore(doc("files.json", LocalMediaDoc.serializer(), LocalMediaDoc())) }
    single { HistoryStore(doc("history.json", HistoryDoc.serializer(), HistoryDoc())) }
    single { TitlePrefsStore(doc("title-prefs.json", TitlePrefsDoc.serializer(), TitlePrefsDoc())) }
    single { QueueStore(doc("queue.json", QueueDoc.serializer(), QueueDoc())) }

    single { AniListApi(createAniListClient(), RateLimiter(YumeConfig.ANILIST_INTERVAL_MS)) }
    single {
        val settings = get<SettingsStore>()
        AnimeRepository(get(), DateProvider { todayYearMonth() }, allowAdult = { settings.value.showAdult })
    }

    single<HttpClient>(ImageClientQualifier) { createImageClient() }
    single<HttpClient>(MiruroHttp) { createMiruroClient() }
    single<HttpClient>(DownloadHttp) { createDownloadClient() }

    // Where episodes come from. Adding a source means implementing WatchSource and listing it here.
    single { MiruroClient(get(MiruroHttp), RateLimiter(YumeConfig.MIRURO_INTERVAL_MS)) }
    single { MiruroSource(get()) }
    single<List<WatchSource>> { listOf(get<MiruroSource>()) }

    // Saved episodes are opened by the player through a loopback HTTP server (AVPlayer will not open a file:// playlist).
    single { LocalMediaServer(get(), get<AppDirs>().media) }
    single {
        DownloadManager(
            doc = doc("downloads.json", DownloadsDoc.serializer(), DownloadsDoc()),
            http = get(DownloadHttp), fs = get(), dirs = get(), scope = get<AppScope>().scope, now = ::nowMillis,
            // A platform whose player opens files directly (desktop) provides its own.
            mediaUrl = getOrNull<MediaUrlProvider>() ?: get<LocalMediaServer>(),
            wifiOnly = { get<SettingsStore>().value.wifiOnlyDownloads },
            isMetered = { get<NetworkMonitor>().isMetered() },
            fetcher = getOrNull(),
        )
    }
    single { SubtitleLoader(get(MiruroHttp), get()) }
    single { PlaybackResolver(get(), get(), get(MiruroHttp)) }
    single { ContinueWatching(get(), get(), get()) }
    single { StorageGuard(get(), get(), get()) }
    single { app.thraize.yume.data.SubtitleTranslator(get(MiruroHttp)) }
    single { SubtitleWrapper(get(MiruroHttp), get(), get(), get<AppDirs>().media) }
    single { BackupManager(get(), get(), get(), get(), get(), get(), ::nowMillis) }
    single { AiringAlerts(get(), get(), get(), get()) }

    single {
        PlayerSession(get(), get<AppScope>().scope, get(), get(), get(), { get<NetworkMonitor>().isMetered() }, { get<StorageGuard>().enforce() }) { req ->
            PlayerViewModel(req, get(), get(), get(), get(), get(), get(), get(), get(MiruroHttp), get())
        }
    }

    registerViewModels()
}

/** Safe to call more than once (Android Application + iOS entry point). */
fun initYumeKoin(platform: Module) {
    if (KoinPlatform.getKoinOrNull() == null) {
        startKoin { modules(appModule, platform) }
    }
}
