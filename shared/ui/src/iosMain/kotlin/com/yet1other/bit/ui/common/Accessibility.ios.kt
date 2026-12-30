package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceTransparencyEnabled
import platform.UIKit.UIAccessibilityIsVoiceOverRunning
import platform.UIKit.UIAccessibilityReduceTransparencyStatusDidChangeNotification
import platform.UIKit.UIAccessibilityVoiceOverStatusDidChangeNotification

/** VoiceOver; observed so turning it on or off applies at once. */
@Composable
internal actual fun rememberScreenReaderOn(): Boolean =
    rememberAccessibilityFlag(UIAccessibilityVoiceOverStatusDidChangeNotification) {
        UIAccessibilityIsVoiceOverRunning()
    }

/** Settings > Accessibility > Display & Text Size > Reduce Transparency. */
@Composable
internal actual fun rememberReduceTransparency(): Boolean =
    rememberAccessibilityFlag(UIAccessibilityReduceTransparencyStatusDidChangeNotification) {
        UIAccessibilityIsReduceTransparencyEnabled()
    }

@Composable
private fun rememberAccessibilityFlag(notification: String?, read: () -> Boolean): Boolean {
    var flag by remember { mutableStateOf(read()) }
    DisposableEffect(notification) {
        val center = NSNotificationCenter.defaultCenter
        val token = center.addObserverForName(notification, null, NSOperationQueue.mainQueue) { _ -> flag = read() }
        flag = read()
        onDispose { center.removeObserver(token) }
    }
    return flag
}
