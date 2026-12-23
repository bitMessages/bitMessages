import SwiftUI
import SharedUI
import UserNotifications

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            ContentView(app: appDelegate.app)
                .onOpenURL { url in appDelegate.app.openUrl(url: url.absoluteString) }
        }
    }
}

/// Owns the Kotlin app (graph and root component) for the process and hands its state to iOS state restoration.
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    let app = IosApp()

    /// SwiftUI puts its own object in UIApplication.delegate, so the scene delegate finds the app here.
    fileprivate static var current: AppDelegate?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        AppDelegate.current = self
        // Before the launch ends, or a tap that started the app is lost.
        UNUserNotificationCenter.current().delegate = self
        app.start()
        return true
    }

    /// Adds a scene delegate so the home screen quick action reaches the app.
    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }

    func application(_ application: UIApplication, shouldSaveSecureApplicationState coder: NSCoder) -> Bool {
        app.saveState(coder: coder)
        return true
    }

    func application(_ application: UIApplication, shouldRestoreSecureApplicationState coder: NSCoder) -> Bool {
        app.restoreState(coder: coder)
        return true
    }

    /// The app is in front, on another screen than this chat (the notifier makes none for the open chat): a banner.
    /// A passive one only corrects what is shown, so it goes into the list quietly.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        let quiet = notification.request.content.interruptionLevel == .passive
        completionHandler(quiet ? [.list] : [.banner, .list, .sound])
    }

    /// A tap on a message notification, also the one that started the app: opens its chat.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        if response.actionIdentifier == UNNotificationDefaultActionIdentifier,
           let link = response.notification.request.content.userInfo["link"] as? String {
            app.openLink(url: link)
        }
        completionHandler()
    }
}

/// Opens the emergency wipe screen (C11) from the home screen quick action, on a cold start and while running.
final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        if let item = connectionOptions.shortcutItem {
            _ = SceneDelegate.handle(item)
        }
    }

    func windowScene(
        _ windowScene: UIWindowScene,
        performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        completionHandler(SceneDelegate.handle(shortcutItem))
    }

    private static func handle(_ item: UIApplicationShortcutItem) -> Bool {
        guard item.type.hasSuffix(".wipe"), let app = AppDelegate.current?.app else { return false }
        app.openWipe()
        return true
    }
}
