@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, FlowPreview::class)

package app.thraize.yume.core.platform

import app.thraize.yume.data.ProgressStore
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.Koin

@Serializable
data class WidgetShow(
    val key: String,
    val animeId: Int? = null,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val coverColor: String? = null,
    val fraction: Float = 0f,
    val leftMs: Long = 0,
)

@Serializable
data class WidgetSnapshot(val updatedAt: Long, val shows: List<WidgetShow>)

/**
 * Keeps the home-screen widget's copy of "Continue watching" current. The widget is a separate process that can't read the
 * app's files, so a small JSON snapshot is handed to Swift, which stores it where both can read it (a shared keychain group,
 * which works without a paid developer account) and asks WidgetKit to redraw.
 */
object WidgetSync {
    private val json = Json { encodeDefaults = true }

    /** Set from Swift: stores the snapshot for the widget and reloads it (WidgetKit can only be called from Swift). */
    var publish: ((String) -> Unit)? = null

    fun start(koin: Koin, scope: CoroutineScope) {
        val progress = koin.get<ProgressStore>()
        scope.launch {
            progress.state.debounce(2_000).collect { doc ->
                val shows = ProgressStore.continueWatching(doc.items, 4).map {
                    WidgetShow(it.key, it.animeId, it.title, it.subtitle, it.coverUrl, it.coverColor, it.fraction, (it.durationMs - it.positionMs).coerceAtLeast(0))
                }
                write(WidgetSnapshot(app.thraize.yume.core.util.nowMillis(), shows))
            }
        }
    }

    private fun write(snapshot: WidgetSnapshot) {
        val text = json.encodeToString(snapshot)
        publish?.let { p -> platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { p(text) } }
    }
}
