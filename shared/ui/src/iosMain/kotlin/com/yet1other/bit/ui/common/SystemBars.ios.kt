package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/**
 * The status bar takes its style from the interface style of the window. It stays unspecified while the app follows the
 * system, or the system's theme could not be read any more.
 */
@Composable
internal actual fun SystemBarsTheme(dark: Boolean, followsSystem: Boolean) {
    DisposableEffect(dark, followsSystem) {
        val style =
            when {
                followsSystem -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
                else -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            }
        UIApplication.sharedApplication.connectedScenes
            .filterIsInstance<UIWindowScene>()
            .flatMap { it.windows.filterIsInstance<UIWindow>() }
            .forEach { it.overrideUserInterfaceStyle = style }
        onDispose {}
    }
}
