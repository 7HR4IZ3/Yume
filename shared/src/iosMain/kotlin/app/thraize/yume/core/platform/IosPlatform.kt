package app.thraize.yume.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume

private fun topController(): UIViewController? {
    val scene = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { it as? UIWindowScene }
    var top = scene?.keyWindow?.rootViewController ?: UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

class IosNetworkMonitor : NetworkMonitor {
    @Volatile private var expensive = false
    // Kept for the life of the app: a monitor nobody holds is released and stops reporting.
    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_update_handler(monitor) { path -> expensive = path?.let { nw_path_is_expensive(it) } ?: true }
        nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
        nw_path_monitor_start(monitor)
    }

    override fun isMetered(): Boolean = expensive
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosPlatformFiles : PlatformFiles {
    // The picker only keeps a weak reference to its delegate.
    private var delegate: PickerDelegate? = null

    override suspend fun share(fileName: String, text: String): Boolean {
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName)
        val ok = (NSString.create(string = text)).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        if (!ok) return false
        val controller = topController() ?: return false
        val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        controller.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    override suspend fun pickText(): String? {
        val controller = topController() ?: return null
        val done = CompletableDeferred<NSURL?>()
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(platform.UniformTypeIdentifiers.UTTypeData, platform.UniformTypeIdentifiers.UTTypeText), asCopy = true)
        delegate = PickerDelegate(done).also { picker.delegate = it }
        controller.presentViewController(picker, animated = true, completion = null)
        val url = done.await()
        delegate = null
        return url?.let { NSString.stringWithContentsOfURL(it, encoding = NSUTF8StringEncoding, error = null) }
    }

    private class PickerDelegate(private val done: CompletableDeferred<NSURL?>) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            done.complete(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { done.complete(null) }
    }
}

class IosAlertScheduler : AlertScheduler {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun requestPermission(): Boolean = suspendCancellableCoroutine { cont ->
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ -> cont.resume(granted) }
    }

    override fun replaceAll(alerts: List<AiringAlert>) {
        center.removeAllPendingNotificationRequests()
        val calendar = NSCalendar.currentCalendar
        val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond
        for (a in alerts) {
            val content = UNMutableNotificationContent().apply {
                setTitle(a.title); setBody(a.body); setSound(UNNotificationSound.defaultSound)
                setUserInfo(mapOf("quick_action" to if (a.animeId > 0) "anime:${a.animeId}" else QuickActions.TODAY))
            }
            val parts: NSDateComponents = calendar.components(units, fromDate = NSDate.dateWithTimeIntervalSince1970(a.atSeconds.toDouble()))
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(parts, repeats = false)
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(a.id, content, trigger), withCompletionHandler = null)
        }
    }

    override fun cancelAll() { center.removeAllPendingNotificationRequests() }
}
