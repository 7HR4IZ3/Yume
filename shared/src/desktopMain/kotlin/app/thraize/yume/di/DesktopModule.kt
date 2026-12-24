package app.thraize.yume.di

import app.thraize.yume.core.platform.AlertScheduler
import app.thraize.yume.core.platform.DesktopAlertScheduler
import app.thraize.yume.core.platform.DesktopNetworkMonitor
import app.thraize.yume.core.platform.DesktopPlatformFiles
import app.thraize.yume.core.platform.NetworkMonitor
import app.thraize.yume.core.platform.PlatformFiles
import app.thraize.yume.core.platform.desktopDirs
import app.thraize.yume.core.player.MpvPlayerController
import app.thraize.yume.core.player.PlayerController
import app.thraize.yume.core.storage.AppScope
import app.thraize.yume.core.storage.FileUrls
import app.thraize.yume.core.storage.MediaUrlProvider
import okio.FileSystem
import org.koin.dsl.module
import java.awt.Image

fun desktopModule(trayImage: () -> Image?) = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single { desktopDirs() }
    single { MpvPlayerController(get(MiruroHttp)) }
    single<PlayerController> { get<MpvPlayerController>() }
    // mpv opens saved episodes straight from disk, so they don't go through the loopback server.
    single<MediaUrlProvider> { FileUrls }
    single<NetworkMonitor> { DesktopNetworkMonitor }
    single<PlatformFiles> { DesktopPlatformFiles }
    single<AlertScheduler> { DesktopAlertScheduler(get<AppScope>().scope, trayImage) }
}
