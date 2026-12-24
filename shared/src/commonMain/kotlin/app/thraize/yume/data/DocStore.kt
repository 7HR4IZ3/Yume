package app.thraize.yume.data

import app.thraize.yume.core.storage.JsonStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A document that screens observe as a [StateFlow] and that is written to disk after every change.
 *
 * Writes go through ONE writer coroutine that always saves the newest state and coalesces bursts. Writing from a fresh
 * coroutine per change let two writes race and the older one land last, which is how a finished download could be left
 * on disk as "still downloading".
 */
class DocStore<T : Any>(private val store: JsonStore<T>, scope: CoroutineScope) {
    private val flow = MutableStateFlow(store.readOrDefault())
    private val dirty = Channel<Unit>(Channel.CONFLATED)

    val state: StateFlow<T> get() = flow
    val value: T get() = flow.value

    init {
        scope.launch {
            for (signal in dirty) save()
        }
    }

    /** Keeps trying: a full disk, or a virus scanner holding the file open, must not end saving for the rest of the run. */
    private suspend fun save() {
        var wait = 50L
        while (true) {
            try {
                store.write(flow.value)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(5_000)
            }
        }
    }

    fun update(transform: (T) -> T) {
        flow.update(transform)
        dirty.trySend(Unit)
    }
}
