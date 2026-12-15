package com.yet1other.bit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackGestureOverlay
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.ApplicationLifecycle
import com.yet1other.bit.assistant.NoAppleModel
import com.yet1other.bit.transport.ble.appleBleRadio
import com.yet1other.bit.ui.App
import com.yet1other.bit.ui.DatabaseNewerApp
import platform.Foundation.NSCoder
import platform.UIKit.UIViewController

/**
 * The iOS entry point, owned by the Swift `AppDelegate` (`IosApp()`). Only the UIKit parts live here
 * (ApplicationLifecycle, ComposeUIViewController); the graph, root and state live in `AppRoot` (nativeMain).
 * [assistant] is the app's bridge to Apple Foundation Models (`IosApp(assistant: AppleAssistantBridge())`).
 */
class IosApp(assistant: AssistantBridge?) {
    constructor() : this(null)

    // The radio and Bluetooth access are made only if the database can be opened (package A).
    private val appRoot = AppRoot(
        ApplicationLifecycle(),
        radio = { appleBleRadio() },
        bluetooth = { IosBluetoothAccess() },
        assistant = assistant?.let(::AssistantBridgeAdapter) ?: NoAppleModel,
    )

    /** `application(_:didFinishLaunchingWithOptions:)` */
    fun start() = appRoot.start()

    /** `.onOpenURL` (debug links of debug builds; ignored otherwise). */
    fun openUrl(url: String) = appRoot.openUrl(url)

    /** The Home Screen quick action "Emergency wipe" (cold launch or while running): C11. */
    fun openWipe() = appRoot.openWipe()

    /** `application(_:shouldSaveSecureApplicationState:)` */
    fun saveState(coder: NSCoder) = appRoot.saveState(coder)

    /** `application(_:shouldRestoreSecureApplicationState:)`, called before the UI exists. */
    fun restoreState(coder: NSCoder) = appRoot.restoreState(coder)

    /**
     * The swipe from the leading edge is iOS's back: it drives the root's back dispatcher, no icon. Over a database
     * from a newer build, only the screen that says so.
     */
    fun mainViewController(): UIViewController = ComposeUIViewController {
        if (appRoot.databaseNewer) {
            DatabaseNewerApp()
        } else {
            PredictiveBackGestureOverlay(
                backDispatcher = appRoot.backDispatcher,
                backIcon = null,
                endEdgeEnabled = false,
                modifier = Modifier.fillMaxSize(),
            ) {
                // A new root after an emergency wipe: C1, with nothing of the old one kept.
                val root by appRoot.component.subscribeAsState()
                key(root) { App(root) }
            }
        }
    }
}
