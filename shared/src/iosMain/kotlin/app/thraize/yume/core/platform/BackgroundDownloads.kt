@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.thraize.yume.core.platform

import app.thraize.yume.data.downloads.Fetch
import app.thraize.yume.data.downloads.SegmentFetcher
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import okio.FileSystem
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLock
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/**
 * The system's background download session. Files handed to it keep coming in while the app is in the background, or even
 * closed by the system: iOS fetches them itself and wakes the app when they are all done. Each task carries the path it is
 * saved to (as its description), so a file that lands while the app was not running is still put in the right place.
 */
object BackgroundDownloads {
    const val IDENTIFIER = "app.thraize.yume.downloads"

    private val lock = NSLock()
    private val listeners = HashMap<String, (String?) -> Unit>()
    private val failures = HashMap<String, String>()
    private var finishEvents: (() -> Unit)? = null
    private val delegate = SessionDelegate()

    val session: NSURLSession by lazy {
        val config = NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(IDENTIFIER).apply {
            sessionSendsLaunchEvents = true
            discretionary = false
            HTTPMaximumConnectionsPerHost = 4
            timeoutIntervalForResource = 3.0 * 24 * 3600
        }
        NSURLSession.sessionWithConfiguration(config, delegate = delegate, delegateQueue = null)
    }

    /** Called by the app delegate when iOS wakes the app for this session; [completion] is called once its events are handled. */
    fun handleEvents(identifier: String, completion: () -> Unit) {
        if (identifier != IDENTIFIER) { completion(); return }
        lock.lock(); finishEvents = completion; lock.unlock()
        session // reconnects to the session so its events are delivered
    }

    internal fun listen(target: String, onDone: (String?) -> Unit) { lock.lock(); listeners[target] = onDone; lock.unlock() }
    internal fun forget(target: String) { lock.lock(); listeners.remove(target); lock.unlock() }

    private class SessionDelegate : NSObject(), NSURLSessionDownloadDelegateProtocol {
        override fun URLSession(session: NSURLSession, downloadTask: NSURLSessionDownloadTask, didFinishDownloadingToURL: NSURL) {
            val target = downloadTask.taskDescription ?: return
            val status = (downloadTask.response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            if (status !in 200..299) {
                lock.lock(); failures[target] = "HTTP $status"; lock.unlock()
                return
            }
            // The file must be moved before this returns: the system deletes it afterwards.
            val fm = NSFileManager.defaultManager
            val to = NSURL.fileURLWithPath(target)
            fm.removeItemAtURL(to, error = null)
            to.URLByDeletingLastPathComponent?.let { fm.createDirectoryAtURL(it, withIntermediateDirectories = true, attributes = null, error = null) }
            if (!fm.moveItemAtURL(didFinishDownloadingToURL, toURL = to, error = null)) {
                lock.lock(); failures[target] = "Could not save a file"; lock.unlock()
            }
        }

        override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
            val target = task.taskDescription ?: return
            lock.lock()
            val failure = failures.remove(target)
            val listener = listeners[target]
            lock.unlock()
            val error = didCompleteWithError?.localizedDescription ?: failure
            listener?.invoke(error)
        }

        override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
            lock.lock(); val done = finishEvents; finishEvents = null; lock.unlock()
            if (done != null) dispatch_async(dispatch_get_main_queue()) { done() }
        }
    }
}

/** [SegmentFetcher] on the background session, so saving an episode carries on when the app is not on screen. */
class IosBackgroundFetcher(private val fs: FileSystem, private val retries: Int = 2) : SegmentFetcher {
    private val session get() = BackgroundDownloads.session

    private suspend fun runningTargets(): Set<String> = suspendCancellableCoroutine { cont ->
        session.getAllTasksWithCompletionHandler { tasks ->
            cont.resume(tasks.orEmpty().mapNotNull { (it as? NSURLSessionTask)?.taskDescription }.toSet())
        }
    }

    private fun start(job: Fetch, headers: Map<String, String>) {
        val url = NSURL.URLWithString(job.url) ?: return
        val request = NSMutableURLRequest(uRL = url)
        headers.forEach { (k, v) -> request.setValue(v, forHTTPHeaderField = k) }
        val task = session.downloadTaskWithRequest(request)
        task.taskDescription = job.target.toString()
        task.resume()
    }

    override suspend fun fetchAll(group: String, jobs: List<Fetch>, headers: Map<String, String>, onSaved: suspend (Fetch) -> Unit) {
        if (jobs.isEmpty()) return
        val results = Channel<Pair<String, String?>>(Channel.UNLIMITED)
        val byTarget = jobs.associateBy { it.target.toString() }
        byTarget.keys.forEach { t -> BackgroundDownloads.listen(t) { err -> results.trySend(t to err) } }
        val tries = HashMap<String, Int>()
        try {
            val running = runningTargets()
            for ((t, job) in byTarget) {
                when {
                    fs.exists(job.target) -> results.trySend(t to null) // landed while nobody was listening
                    t !in running -> start(job, headers)
                }
            }
            var left = byTarget.size
            while (left > 0) {
                val (t, err) = results.receive()
                val job = byTarget[t] ?: continue
                if (err == null && fs.exists(job.target)) {
                    left--
                    BackgroundDownloads.forget(t)
                    onSaved(job)
                } else {
                    val n = (tries[t] ?: 0) + 1
                    tries[t] = n
                    if (n > retries) throw IllegalStateException(err ?: "Download failed")
                    start(job, headers)
                }
            }
        } catch (e: Throwable) {
            // Paused, deleted or failed: nothing of this group should keep fetching in the background.
            val targets = byTarget.keys
            session.getAllTasksWithCompletionHandler { tasks ->
                tasks.orEmpty().forEach { (it as? NSURLSessionTask)?.let { task -> if (task.taskDescription in targets) task.cancel() } }
            }
            if (e is CancellationException) throw e
            throw e
        } finally {
            byTarget.keys.forEach(BackgroundDownloads::forget)
        }
    }
}
