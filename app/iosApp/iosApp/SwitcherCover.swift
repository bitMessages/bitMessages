import UIKit

/// Covers every window of the app while it is in the background, so the picture that iOS takes for the app switcher shows no chat.
///
/// UIKit takes the picture when the calls of `didEnterBackground` have returned ("Preparing your UI to run in the background"). Not already
/// at `willDeactivate`: that also comes under Control Center and the system's permission questions, where the screen must stay readable.
@MainActor
final class SwitcherCover {
    /// By the identifier of the scene's session. A window is shown only as long as somebody holds it.
    private var covers: [String: UIWindow] = [:]

    init() {
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(connected), name: UIScene.willConnectNotification, object: nil)
        center.addObserver(self, selector: #selector(left), name: UIScene.didEnterBackgroundNotification, object: nil)
        center.addObserver(self, selector: #selector(cameBack), name: UIScene.willEnterForegroundNotification, object: nil)
        center.addObserver(self, selector: #selector(cameBack), name: UIScene.didDisconnectNotification, object: nil)
    }

    /// iOS can start the app in the background, for Bluetooth, and take a picture there without a `didEnterBackground`.
    @objc private func connected(_ notification: Notification) {
        if UIApplication.shared.applicationState == .background { left(notification) }
    }

    @objc private func left(_ notification: Notification) {
        guard let scene = notification.object as? UIWindowScene, covers[scene.session.persistentIdentifier] == nil else { return }
        let content = UIViewController()
        content.view.backgroundColor = .systemBackground
        let cover = UIWindow(windowScene: scene)
        // Above sheets, dialogs and system pickers of the app too.
        cover.windowLevel = .alert + 1
        cover.rootViewController = content
        // Not the key window: the keyboard and the focus stay where they were.
        cover.isHidden = false
        covers[scene.session.persistentIdentifier] = cover
    }

    @objc private func cameBack(_ notification: Notification) {
        guard let scene = notification.object as? UIScene else { return }
        covers.removeValue(forKey: scene.session.persistentIdentifier)?.isHidden = true
    }
}
