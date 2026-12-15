import SwiftUI
import SharedUI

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
final class AppDelegate: NSObject, UIApplicationDelegate {
    let app = IosApp(assistant: AppleAssistantBridge())

    /// SwiftUI puts its own object in UIApplication.delegate, so the scene delegate finds the app here.
    fileprivate static var current: AppDelegate?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        AppDelegate.current = self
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
