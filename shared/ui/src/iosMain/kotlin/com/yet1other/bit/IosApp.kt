package com.yet1other.bit

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackGestureOverlay
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.ApplicationLifecycle
import com.yet1other.bit.transport.ble.appleBleRadio
import com.yet1other.bit.ui.App
import com.yet1other.bit.ui.DatabaseNewerApp
import com.yet1other.bit.ui.WipeUnfinishedApp
import platform.Foundation.NSCoder
import platform.UIKit.UIViewController

/**
 * The iOS entry point, owned by the Swift `AppDelegate` (`IosApp()`). Only the UIKit parts live here
 * (ApplicationLifecycle, ComposeUIViewController); the graph, root and state live in `AppRoot` (nativeMain).
 */
class IosApp {
    // The radio and Bluetooth access are made only if the database can be opened (package A).
    private val appRoot = AppRoot(ApplicationLifecycle(), radio = { appleBleRadio() }, bluetooth = { IosBluetoothAccess() })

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

    /** What [AppRoot.screen] says: the app, or the one screen of a launch without a graph, until a wipe changes it. */
    fun mainViewController(): UIViewController = ComposeUIViewController {
        val screen by appRoot.screen.subscribeAsState()
        when (val current = screen) {
            // The swipe from the leading edge is iOS's back: it drives the root's back dispatcher, no icon.
            is AppScreen.Main -> PredictiveBackGestureOverlay(
                backDispatcher = appRoot.backDispatcher,
                backIcon = null,
                endEdgeEnabled = false,
                modifier = Modifier.fillMaxSize(),
            ) {
                // A new root after an emergency wipe: C1, with nothing of the old one kept.
                key(current.root) { App(current.root) }
            }
            is AppScreen.WipeUnfinished -> WipeUnfinishedApp(current.wipe)
            AppScreen.DatabaseNewer -> DatabaseNewerApp()
        }
    }
}
