package com.yet1other.bit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackGestureOverlay
import com.arkivanov.essenty.lifecycle.ApplicationLifecycle
import com.yet1other.bit.notifications.NativeMessageNotifications
import com.yet1other.bit.notifications.notifyAboutMessages
import com.yet1other.bit.permissions.nativeBluetoothAccess
import com.yet1other.bit.permissions.nativeNotificationAccess
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_body_needs_update
import com.yet1other.bit.resources.home_preview_voice
import com.yet1other.bit.resources.notification_new_message
import com.yet1other.bit.transport.ble.appleBleRadio
import com.yet1other.bit.ui.screens.root.launch.LaunchContent
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSCoder
import platform.UIKit.UIViewController

/**
 * The iOS entry point, owned by the Swift `AppDelegate` (`IosApp()`). Only the UIKit parts live here
 * (ApplicationLifecycle, ComposeUIViewController); the graph, root and state live in `AppRoot` (nativeMain).
 */
class IosApp {
    private val lifecycle = ApplicationLifecycle()

    private val messageNotifications = NativeMessageNotifications()

    // The radio and the permission controllers are made only if the database can be opened (package A).
    private val appRoot = AppRoot(
        lifecycle = lifecycle,
        radio = { appleBleRadio() },
        bluetooth = { nativeBluetoothAccess(lifecycle) },
        notifications = { nativeNotificationAccess(lifecycle) },
        graphStarted = { graph ->
            // Never locked here: the system hides the text itself ("Show Previews").
            graph.notifyAboutMessages(
                messageNotifications,
                locked = flowOf(false),
                voiceMessage = { length -> getString(Res.string.home_preview_voice, length) },
                needsUpdate = { getString(Res.string.chat_body_needs_update) },
            ) {
                getString(Res.string.notification_new_message)
            }
        },
    )

    /** `application(_:didFinishLaunchingWithOptions:)` */
    fun start() = appRoot.start()

    /** `.onOpenURL` (the links of debug builds; ignored otherwise). */
    fun openUrl(url: String) = appRoot.openUrl(url)

    /** A tap on a notification: the link of its `userInfo` opens the chat (ADR-057). */
    fun openLink(url: String) = appRoot.openLink(url)

    /** The Home Screen quick action "Emergency wipe" (cold launch or while running): C11. */
    fun openWipe() = appRoot.openWipe()

    /** `application(_:shouldSaveSecureApplicationState:)` */
    fun saveState(coder: NSCoder) = appRoot.saveState(coder)

    /** `application(_:shouldRestoreSecureApplicationState:)`, called before the UI exists. */
    fun restoreState(coder: NSCoder) = appRoot.restoreState(coder)

    /** [AppRoot.launch]: the app, or the one screen of a launch without a graph, until a wipe changes it. */
    fun mainViewController(): UIViewController = ComposeUIViewController {
        // The swipe from the leading edge is iOS's back: it drives the tree's back dispatcher, no icon.
        PredictiveBackGestureOverlay(
            backDispatcher = appRoot.backDispatcher,
            backIcon = null,
            endEdgeEnabled = false,
            modifier = Modifier.fillMaxSize(),
        ) {
            LaunchContent(appRoot.launch)
        }
    }
}
