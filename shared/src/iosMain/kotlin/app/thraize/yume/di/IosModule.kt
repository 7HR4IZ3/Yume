package app.thraize.yume.di

import app.thraize.yume.core.player.AvPlayerController
import app.thraize.yume.core.player.PlayerController
import app.thraize.yume.core.platform.AlertScheduler
import app.thraize.yume.core.platform.IosAlertScheduler
import app.thraize.yume.core.platform.IosNetworkMonitor
import app.thraize.yume.core.platform.IosPlatformFiles
import app.thraize.yume.core.platform.NetworkMonitor
import app.thraize.yume.core.platform.PlatformFiles
import app.thraize.yume.core.storage.AppDirs
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
private fun directory(kind: NSSearchPathDirectory): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = kind,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(url?.path) { "Could not resolve directory $kind" }
}

fun iosModule() = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single { AppDirs(data = directory(NSApplicationSupportDirectory).toPath(), cache = directory(NSCachesDirectory).toPath()) }
    single<PlayerController> { AvPlayerController() }
    single<NetworkMonitor> { IosNetworkMonitor() }
    single<PlatformFiles> { IosPlatformFiles() }
    single<AlertScheduler> { IosAlertScheduler() }
    single<app.thraize.yume.data.downloads.SegmentFetcher> { app.thraize.yume.core.platform.IosBackgroundFetcher(get()) }
}
