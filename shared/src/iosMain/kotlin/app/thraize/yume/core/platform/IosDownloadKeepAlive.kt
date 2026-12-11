package app.thraize.yume.core.platform

import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid

/**
 * iOS lets an app that is saving something finish after it leaves the screen, for as long as the system allows (about half a
 * minute). This asks for that time while episodes are being saved and gives it back when they are done. Saving for longer
 * than that needs Apple's background download sessions, which the downloader does not use.
 */
class IosDownloadKeepAlive(downloads: DownloadManager, scope: CoroutineScope) {
    private var task: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

    init {
        scope.launch {
            downloads.state.map { doc -> doc.items.any { it.state == DownloadState.Queued || it.state == DownloadState.Downloading } }
                .distinctUntilChanged().collect { busy ->
                    val app = UIApplication.sharedApplication
                    if (busy && task == UIBackgroundTaskInvalid) {
                        task = app.beginBackgroundTaskWithName("yume-downloads") { end() }
                    } else if (!busy) end()
                }
        }
    }

    private fun end() {
        if (task != UIBackgroundTaskInvalid) {
            UIApplication.sharedApplication.endBackgroundTask(task)
            task = UIBackgroundTaskInvalid
        }
    }
}
