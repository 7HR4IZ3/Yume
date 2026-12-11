package app.thraize.yume.data

import app.thraize.yume.core.storage.JsonStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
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
            for (signal in dirty) store.write(flow.value)
        }
    }

    fun update(transform: (T) -> T) {
        flow.update(transform)
        dirty.trySend(Unit)
    }
}
