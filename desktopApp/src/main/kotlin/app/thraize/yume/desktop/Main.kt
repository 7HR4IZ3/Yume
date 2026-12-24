package app.thraize.yume.desktop

import javax.swing.SwingUtilities
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.thraize.yume.App
import app.thraize.yume.core.player.DesktopAudio
import app.thraize.yume.core.player.MpvPlayerController
import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.storage.JsonStore
import app.thraize.yume.core.ui.DesktopBack
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.util.AppLifecycle
import app.thraize.yume.di.desktopModule
import app.thraize.yume.di.initYumeKoin
import app.thraize.yume.feature.player.PlayerSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.FileSystem
import org.koin.mp.KoinPlatform
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption
import javax.imageio.ImageIO
import javax.swing.JOptionPane

/** What the window remembers between runs. */
@Serializable
data class WindowPrefs(val width: Int = 1280, val height: Int = 820, val maximized: Boolean = false, val volume: Float = 1f)

private object Resources
private val iconImage by lazy { ImageIO.read(Resources::class.java.getResource("/yume.png")) }

fun main(args: Array<String>) {
    val selfTest = "--self-test" in args
    if (selfTest) SelfTest.prepare()
    initYumeKoin(desktopModule { iconImage })
    val koin = KoinPlatform.getKoin()
    val dirs = koin.get<AppDirs>()

    // Two copies would overwrite each other's library and progress.
    if (lockData(dirs) == null) {
        JOptionPane.showMessageDialog(null, "Yume is already open.", "Yume", JOptionPane.INFORMATION_MESSAGE)
        return
    }

    val prefsStore = JsonStore(koin.get<FileSystem>(), dirs.data / "window.json", WindowPrefs.serializer(), WindowPrefs())
    val prefs = prefsStore.readOrDefault()
    DesktopAudio.volume = prefs.volume.coerceIn(0f, 1f)
    val session = koin.get<PlayerSession>()
    var exitCode = 0
    var quitting = false
    var onSystemQuit: (() -> Unit)? = null
    val finished = CountDownLatch(1)
    // Logging out, shutting down or `kill` end the app without closing its window: save the same things then.
    Runtime.getRuntime().addShutdownHook(Thread {
        SwingUtilities.invokeLater { onSystemQuit?.invoke() }
        finished.await(3, TimeUnit.SECONDS)
    })
    val icon = BitmapPainter(iconImage.toComposeImageBitmap())

    application(exitProcessOnExit = false) {
        val scope = rememberCoroutineScope()
        val state = rememberWindowState(
            placement = if (prefs.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
            width = prefs.width.coerceAtLeast(MIN_WIDTH).dp, height = prefs.height.coerceAtLeast(MIN_HEIGHT).dp,
        )
        val controls = remember { DesktopWindow(state) }
        fun quit() {
            if (quitting) return
            quitting = true
            // Saves where the episode was, then gives the stores a moment to reach the disk.
            session.close()
            val size = controls.normalSize()
            val now = WindowPrefs(size.width.value.toInt(), size.height.value.toInt(), state.placement == WindowPlacement.Maximized, DesktopAudio.volume)
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { prefsStore.write(now) }; delay(400) }
                exitApplication()
            }
        }

        controls.quit = ::quit
        LaunchedEffect(Unit) { onSystemQuit = ::quit }
        val playing by session.current.collectAsState()

        Window(
            onCloseRequest = ::quit, state = state, icon = icon, alwaysOnTop = controls.popup,
            // What plays shows in the taskbar too.
            title = if (playing == null) "Yume" else "${session.playingTitle} – Yume",
            onPreviewKeyEvent = { Shortcuts.onKey(it, session, controls) },
            // Esc: whatever is on top closes, unless something focused (a text field, a menu) wanted the key first.
            onKeyEvent = { Shortcuts.onUnusedKey(it, session, controls) },
        ) {
            LaunchedEffect(Unit) { controls.attach(window) }
            LaunchedEffect(state.isMinimized) { AppLifecycle.inForeground.value = !state.isMinimized }
            LaunchedEffect(Unit) { koin.get<MpvPlayerController>().onPictureInPicture = { session.expand(); controls.enterPopup() } }
            if (selfTest) LaunchedEffect(Unit) { exitCode = SelfTest.run(session, koin.get()); exitApplication() }
            // Closing the episode from anywhere also puts the small window back.
            LaunchedEffect(playing) { if (playing == null) controls.leavePopup() }

            CompositionLocalProvider(LocalWindowControls provides controls) {
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type != PointerEventType.Press) continue
                                controls.keyboardInUse = false
                                event.changes.firstOrNull()?.let { controls.lastPress = it.position }
                                if (event.buttons.isBackPressed) DesktopBack.back()
                            }
                        }
                    },
                ) {
                    App()
                    if (controls.popup) PopupControlsOverlay(session, onRestore = { controls.leavePopup() })
                }
            }
        }
    }
    finished.countDown()
    // mpv's own threads would otherwise keep the process around.
    Runtime.getRuntime().halt(exitCode)
}

/** Held (never released) for as long as the app runs; the system drops it when the process ends, even after a crash. */
private var lock: FileLock? = null

private fun lockData(dirs: AppDirs): FileLock? {
    val file = dirs.data.toFile().apply { mkdirs() }.toPath().resolve("lock")
    lock = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE).tryLock()
    return lock
}
