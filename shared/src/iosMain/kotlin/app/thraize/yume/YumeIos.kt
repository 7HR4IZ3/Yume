package app.thraize.yume

import app.thraize.yume.core.platform.IosDownloadKeepAlive
import app.thraize.yume.core.platform.WidgetSync
import app.thraize.yume.core.storage.AppScope
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.di.initYumeKoin
import app.thraize.yume.di.iosModule
import org.koin.mp.KoinPlatform

/**
 * Starts the shared app. Called as the app launches, before any screen exists, because iOS also launches it in the background
 * (to finish saving episodes) and the downloads must pick up where they were then too.
 */
object YumeIos {
    private var started = false

    fun start() {
        if (started) return
        started = true
        initYumeKoin(iosModule())
        val koin = KoinPlatform.getKoin()
        val scope = koin.get<AppScope>().scope
        val downloads = koin.get<DownloadManager>()
        IosDownloadKeepAlive(downloads, scope)
        WidgetSync.start(koin, scope)
    }
}
