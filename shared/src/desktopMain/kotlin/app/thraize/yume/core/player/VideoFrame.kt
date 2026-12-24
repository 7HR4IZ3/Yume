package app.thraize.yume.core.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.sun.jna.Memory
import com.sun.jna.Pointer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/** The newest picture of the video: written by mpv's render thread, drawn by Compose. */
internal class VideoFrame {
    private val lock = Any()
    private var image: Image? = null

    val hasImage: Boolean get() = synchronized(lock) { image != null }

    /** Changes with every picture, so whatever draws one is drawn again. */
    private var tick by mutableIntStateOf(0)

    // The pixels mpv writes into, kept between frames of the same size.
    private var memory: Memory? = null
    private var pixels: Pointer? = null
    private var pixmap: Pixmap? = null
    private var width = 0
    private var height = 0

    /** Has [render] fill a buffer of [w] x [h] BGRX pixels, then shows it. Render thread only. */
    fun update(w: Int, h: Int, render: (pixels: Pointer, stride: Long) -> Boolean) {
        val stride = (w * 4 + 63) / 64 * 64 // mpv is fastest with 64-byte aligned rows
        if (w != width || h != height || memory == null) {
            pixmap?.close()
            val size = stride.toLong() * h
            val block = Memory(size + 64)
            val aligned = block.align(64)
            memory = block; pixels = aligned; width = w; height = h
            // Skia only borrows the block; [memory] keeps it alive until the pixmap has been replaced and closed.
            val data = Data.makeWithoutCopy(Pointer.nativeValue(aligned), size.toInt(), Data.makeEmpty())
            pixmap = Pixmap.make(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), data, stride)
        }
        if (!render(pixels ?: return, stride.toLong())) return
        val next = Image.makeFromPixmap(pixmap ?: return)
        // These are megabytes of native memory each, invisible to the garbage collector, so the old one is freed right here.
        // Skia keeps its own reference while a frame that uses it is still being drawn.
        synchronized(lock) { image?.close(); image = next }
        tick++
    }

    fun clear() {
        synchronized(lock) { image?.close(); image = null }
        tick++
    }

    /** Draws the picture centred in the scope: whole, or cropped to cover it when [fill]. */
    fun draw(scope: DrawScope, fill: Boolean) = with(scope) {
        tick // read, so this draws again for the next picture
        synchronized(lock) {
            val img = image ?: return@with
            val sx = size.width / img.width
            val sy = size.height / img.height
            val scale = if (fill) maxOf(sx, sy) else minOf(sx, sy)
            val drawn = Size(img.width * scale, img.height * scale)
            val left = (size.width - drawn.width) / 2f
            val top = (size.height - drawn.height) / 2f
            drawIntoCanvas {
                it.nativeCanvas.drawImageRect(
                    img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeXYWH(left, top, drawn.width, drawn.height),
                    SamplingMode.LINEAR, null, true,
                )
            }
        }
    }
}
