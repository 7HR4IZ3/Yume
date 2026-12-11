import SwiftUI
import Shared
import UserNotifications
import WidgetKit

/// Hands home-screen quick actions and tapped notifications to the shared app as a pending action.
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // Started here, not with the first screen: iOS also launches the app in the background to finish saving episodes.
        YumeIos.shared.start()
        WidgetSync.shared.publish = { text in
            WidgetStore.save(text)
            WidgetCenter.shared.reloadAllTimelines()
        }
        UNUserNotificationCenter.current().delegate = self
        UIApplication.shared.shortcutItems = [
            UIApplicationShortcutItem(type: "continue", localizedTitle: "Continue watching", localizedSubtitle: nil, icon: UIApplicationShortcutIcon(type: .play)),
            UIApplicationShortcutItem(type: "today", localizedTitle: "Airing today", localizedSubtitle: nil, icon: UIApplicationShortcutIcon(type: .date)),
            UIApplicationShortcutItem(type: "surprise", localizedTitle: "Surprise me", localizedSubtitle: nil, icon: UIApplicationShortcutIcon(type: .shuffle)),
        ]
        if let item = launchOptions?[.shortcutItem] as? UIApplicationShortcutItem { Self.send(item.type) }
        return true
    }

    func application(_ application: UIApplication, performActionFor shortcutItem: UIApplicationShortcutItem, completionHandler: @escaping (Bool) -> Void) {
        Self.send(shortcutItem.type)
        completionHandler(true)
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler completionHandler: @escaping () -> Void) {
        if let action = response.notification.request.content.userInfo["quick_action"] as? String { Self.send(action) }
        completionHandler()
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification, withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .sound])
    }

    /// iOS woke the app because background downloads finished: hand the events to the downloader.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String, completionHandler: @escaping () -> Void) {
        BackgroundDownloads.shared.handleEvents(identifier: identifier, completion: completionHandler)
    }

    /// yume://resume/<key> and yume://anime/<id>, from the home-screen widget.
    static func open(_ url: URL) {
        guard url.scheme == "yume", let host = url.host else { return }
        let rest = url.path.dropFirst().removingPercentEncoding ?? String(url.path.dropFirst())
        switch host {
        case "resume": send(rest.isEmpty ? "continue" : "resume:" + rest)
        case "anime": send("anime:" + rest)
        default: send(host)
        }
    }

    static func send(_ action: String) {
        QuickActions.shared.post(action: action)
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all)
                .onOpenURL { AppDelegate.open($0) }
        }
    }
}
