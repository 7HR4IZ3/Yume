package app.thraize.yume.core.platform

import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.util.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.SystemTray
import java.awt.TrayIcon
import java.io.File

enum class DesktopOs {
    Windows, Linux, MacOs;

    companion object {
        val current: DesktopOs = System.getProperty("os.name").lowercase().let {
            when {
                it.startsWith("windows") -> Windows
                it.startsWith("mac") -> MacOs
                else -> Linux
            }
        }
    }
}

/** Where the app keeps its files: the usual place on each system, or the folder in the `yume.home` system property. */
fun desktopDirs(): AppDirs {
    val home = System.getProperty("user.home")
    fun env(name: String, fallback: String) = System.getenv(name)?.takeIf { it.isNotBlank() } ?: fallback
    System.getProperty("yume.home")?.let { return AppDirs(data = "$it/data".toPath(), cache = "$it/cache".toPath()) }
    return when (DesktopOs.current) {
        // Not in the roaming profile: saved episodes are large. Not in "Yume" either, which is where the installer puts the program.
        DesktopOs.Windows -> env("LOCALAPPDATA", "$home\\AppData\\Local").let {
            AppDirs(data = "$it\\YumeData\\data".toPath(), cache = "$it\\YumeData\\cache".toPath())
        }
        DesktopOs.Linux -> AppDirs(
            data = "${env("XDG_DATA_HOME", "$home/.local/share")}/yume".toPath(),
            cache = "${env("XDG_CACHE_HOME", "$home/.cache")}/yume".toPath(),
        )
        DesktopOs.MacOs -> AppDirs(data = "$home/Library/Application Support/Yume".toPath(), cache = "$home/Library/Caches/Yume".toPath())
    }
}

/** Desktops are almost always on an unmetered line, and none of these systems says otherwise in a way Java can read. */
object DesktopNetworkMonitor : NetworkMonitor {
    override fun isMetered(): Boolean = false
}

/** The system's own Save and Open dialogs. */
object DesktopPlatformFiles : PlatformFiles {
    override suspend fun share(fileName: String, text: String): Boolean {
        val file = ask("Save $fileName", FileDialog.SAVE, fileName) ?: return false
        return withContext(Dispatchers.IO) { runCatching { file.writeText(text) }.isSuccess }
    }

    override suspend fun pickText(): String? {
        val file = ask("Open a file", FileDialog.LOAD, null) ?: return null
        return withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }
    }

    private suspend fun ask(title: String, mode: Int, name: String?): File? = withContext(Dispatchers.Main) {
        val owner = Frame.getFrames().firstOrNull { it.isActive } ?: Frame.getFrames().firstOrNull { it.isVisible }
        val dialog = FileDialog(owner, title, mode)
        name?.let { dialog.file = it }
        dialog.isVisible = true // returns once the dialog is closed
        dialog.files.firstOrNull()
    }
}

/**
 * Airing notifications while the app is open. A desktop system won't wake a closed app for them, so what is due later is
 * scheduled again the next time the app opens.
 */
class DesktopAlertScheduler(private val scope: CoroutineScope, private val trayImage: () -> Image?) : AlertScheduler {
    private var job: Job? = null

    override suspend fun requestPermission(): Boolean = true

    override fun replaceAll(alerts: List<AiringAlert>) {
        cancelAll()
        job = scope.launch {
            for (alert in alerts.sortedBy { it.atSeconds }) {
                // In short steps, so a computer that slept through part of the wait still notifies on time.
                while (nowMillis() < alert.atSeconds * 1000) delay((alert.atSeconds * 1000 - nowMillis()).coerceIn(1, 30_000))
                // Slept straight past it: an hour-old "airing now" is no longer true.
                if (nowMillis() - alert.atSeconds * 1000 < 3_600_000) runCatching { show(alert) }
            }
        }
    }

    override fun cancelAll() { job?.cancel(); job = null }

    private fun show(alert: AiringAlert) {
        if (DesktopOs.current == DesktopOs.Linux) {
            ProcessBuilder("notify-send", "--app-name=Yume", "--", alert.title, alert.body).start()
            return
        }
        if (!SystemTray.isSupported()) return
        val icon = TrayIcon(trayImage() ?: return, "Yume").apply { isImageAutoSize = true }
        icon.addActionListener { QuickActions.post("anime:${alert.animeId}") }
        SystemTray.getSystemTray().add(icon)
        icon.displayMessage(alert.title, alert.body, TrayIcon.MessageType.NONE)
        // The icon only exists to carry the message.
        scope.launch { delay(20_000); SystemTray.getSystemTray().remove(icon) }
    }
}
