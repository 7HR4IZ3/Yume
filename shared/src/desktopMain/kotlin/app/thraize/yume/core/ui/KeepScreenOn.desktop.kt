package app.thraize.yume.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import app.thraize.yume.core.platform.DesktopOs
import com.sun.jna.Library
import com.sun.jna.Native

@Composable
actual fun KeepScreenOn(enabled: Boolean) {
    DisposableEffect(enabled) {
        val awake = if (enabled) StayAwake.start() else null
        onDispose { awake?.close() }
    }
}

private object StayAwake {
    private interface Kernel32 : Library {
        fun SetThreadExecutionState(flags: Int): Int
    }

    private const val CONTINUOUS = 0x80000000.toInt()
    private const val DISPLAY_REQUIRED = 0x00000002

    /** Stops the screen from sleeping until the result is closed. Does nothing where the system offers no way to ask. */
    fun start(): AutoCloseable? = runCatching {
        when (DesktopOs.current) {
            DesktopOs.Windows -> {
                // The request belongs to the calling thread; effects always run on the UI thread, which lives as long as the app.
                val kernel = Native.load("kernel32", Kernel32::class.java)
                kernel.SetThreadExecutionState(CONTINUOUS or DISPLAY_REQUIRED)
                AutoCloseable { kernel.SetThreadExecutionState(CONTINUOUS) }
            }
            // These helpers hold the screen awake for as long as the command they run. `tail --pid` ends with Yume, so a crash
            // can't leave the screen on for good.
            DesktopOs.Linux -> {
                val wait = listOf("tail", "--pid=${ProcessHandle.current().pid()}", "-f", "/dev/null")
                val gnome = System.getenv("XDG_CURRENT_DESKTOP").orEmpty().contains("GNOME", ignoreCase = true)
                if (gnome) helper(listOf("gnome-session-inhibit", "--inhibit", "idle", "--reason", "Playing video") + wait)
                else helper(listOf("systemd-inhibit", "--what=idle", "--who=Yume", "--why=Playing video") + wait)
            }
            DesktopOs.MacOs -> helper(listOf("caffeinate", "-d", "-w", "${ProcessHandle.current().pid()}"))
        }
    }.getOrNull()

    private fun helper(command: List<String>): AutoCloseable {
        val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        return AutoCloseable {
            process.descendants().forEach { it.destroy() }
            process.destroy()
        }
    }
}
