package app.thraize.yume.di

import android.content.Context
import app.thraize.yume.core.player.ExoPlayerController
import app.thraize.yume.core.player.PlayerController
import app.thraize.yume.core.platform.AlertScheduler
import app.thraize.yume.core.platform.AndroidAlertScheduler
import app.thraize.yume.core.platform.AndroidNetworkMonitor
import app.thraize.yume.core.platform.AndroidPlatformFiles
import app.thraize.yume.core.platform.NetworkMonitor
import app.thraize.yume.core.platform.PlatformFiles
import app.thraize.yume.core.storage.AppDirs
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.dsl.module

fun androidModule(context: Context) = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single {
        AppDirs(
            data = context.filesDir.absolutePath.toPath(),
            cache = context.cacheDir.absolutePath.toPath(),
        )
    }
    single<PlayerController> {
        ExoPlayerController(context).also { c -> app.thraize.yume.core.platform.ActivityBridge.isPlaying = { c.state.value.playWhenReady } }
    }
    single<NetworkMonitor> { AndroidNetworkMonitor(context) }
    single<PlatformFiles> { AndroidPlatformFiles(context) }
    single<AlertScheduler> { AndroidAlertScheduler(context) }
}
