package app.thraize.yume

import android.app.Application
import app.thraize.yume.di.androidModule
import app.thraize.yume.di.initYumeKoin
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

class YumeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initYumeKoin(androidModule(this))
        // Saving carries on after the app is closed, with a notification for it.
        val koin = org.koin.mp.KoinPlatform.getKoin()
        // The home-screen widget follows watching progress.
        val progress = koin.get<app.thraize.yume.data.ProgressStore>()
        koin.get<app.thraize.yume.core.storage.AppScope>().scope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            progress.state.debounce(4_000).collect { ContinueWidget.refresh(this@YumeApplication) }
        }
        app.thraize.yume.core.platform.DownloadKeepAlive(this, koin.get(), koin.get<app.thraize.yume.core.storage.AppScope>().scope)
    }
}
