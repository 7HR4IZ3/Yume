@file:Suppress("FunctionName")

package app.thraize.yume.core.player

import app.thraize.yume.core.platform.DesktopOs
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.io.File

/** The part of libmpv's C API the player uses (client.h and render.h). */
internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(handle: Pointer): Int
    fun mpv_set_option_string(handle: Pointer, name: String, value: String): Int
    fun mpv_command(handle: Pointer, args: Array<String>): Int
    fun mpv_get_property_string(handle: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_wait_event(handle: Pointer, timeout: Double): Pointer
    fun mpv_error_string(error: Int): String

    fun mpv_render_context_create(result: PointerByReference, handle: Pointer, params: Pointer): Int
    fun mpv_render_context_set_update_callback(context: Pointer, callback: UpdateCallback, data: Pointer?)
    fun mpv_render_context_update(context: Pointer): Long
    fun mpv_render_context_render(context: Pointer, params: Pointer): Int

    fun interface UpdateCallback : Callback {
        fun invoke(data: Pointer?)
    }

    companion object {
        const val EVENT_NONE = 0
        const val EVENT_START_FILE = 6
        const val EVENT_END_FILE = 7
        const val EVENT_FILE_LOADED = 8
        const val EVENT_VIDEO_RECONFIG = 17
        const val EVENT_AUDIO_RECONFIG = 18
        const val EVENT_PLAYBACK_RESTART = 21
        const val END_FILE_ERROR = 4

        const val PARAM_API_TYPE = 1
        const val PARAM_SW_SIZE = 17
        const val PARAM_SW_FORMAT = 18
        const val PARAM_SW_STRIDE = 19
        const val PARAM_SW_POINTER = 20
        const val UPDATE_FRAME = 1L

        /** Loads the library: the copy packed with the app if there is one, otherwise the system's. */
        fun load(): LibMpv {
            val packed = System.getProperty("compose.application.resources.dir")
            val names = when (DesktopOs.current) {
                DesktopOs.Windows -> listOf("libmpv-2.dll", "mpv-2.dll")
                DesktopOs.Linux -> listOf("libmpv.so.2", "libmpv.so.1", "libmpv.so")
                DesktopOs.MacOs -> listOf("libmpv.2.dylib", "libmpv.dylib")
            }
            val brew = if (DesktopOs.current == DesktopOs.MacOs) listOf("/opt/homebrew/lib", "/usr/local/lib") else emptyList()
            val candidates = listOfNotNull(System.getProperty("yume.libmpv")) +
                (listOfNotNull(packed) + brew).flatMap { dir -> names.map { File(dir, it) } }.filter { it.isFile }.map { it.absolutePath } +
                names
            val options = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")
            for (name in candidates) {
                try {
                    return Native.load(name, LibMpv::class.java, options)
                } catch (e: UnsatisfiedLinkError) {
                    // Try the next name. A file that is there but won't load is worth knowing about.
                    if (File(name).isFile) System.err.println("libmpv: $name did not load: ${e.message}")
                }
            }
            throw MpvMissing()
        }

        /** An `mpv_render_param[]`: pairs of an int and a pointer, ended by a zero entry. */
        fun renderParams(vararg params: Pair<Int, Pointer>): Memory {
            val entry = 2L * Native.POINTER_SIZE
            return Memory(entry * (params.size + 1)).apply {
                clear()
                params.forEachIndexed { i, (type, data) ->
                    setInt(i * entry, type)
                    setPointer(i * entry + Native.POINTER_SIZE, data)
                }
            }
        }
    }
}

internal class MpvMissing : Exception(
    when (DesktopOs.current) {
        DesktopOs.Linux -> "The video player needs libmpv. Install it with your package manager (Debian and Ubuntu: libmpv2, Fedora: mpv-libs, Arch: mpv), then try again."
        DesktopOs.MacOs -> "The video player needs libmpv. Install it with: brew install mpv"
        DesktopOs.Windows -> "The video player (libmpv-2.dll) is missing. Reinstalling Yume puts it back."
    },
)

/** mpv refuses to start unless numbers use a decimal point, and Java sets the C library to the user's own locale. */
internal fun useCNumbers() {
    runCatching {
        val windows = DesktopOs.current == DesktopOs.Windows
        val numeric = if (DesktopOs.current == DesktopOs.Linux) 1 else 4 // LC_NUMERIC
        // Windows builds of mpv use either C runtime, so both are set.
        for (runtime in if (windows) listOf("msvcrt", "ucrtbase") else listOf("c")) {
            Native.load(runtime, CLocale::class.java).setlocale(numeric, "C")
        }
    }
}

private interface CLocale : Library {
    fun setlocale(category: Int, locale: String): Pointer?
}
