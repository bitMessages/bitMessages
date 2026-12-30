package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

internal actual val isApplePlatform: Boolean = true

internal actual val systemShowsCopiedNotice: Boolean = false

/** Settings > Accessibility > Motion > Reduce Motion; observed so a change applies at once. */
@Composable
internal actual fun rememberReduceMotion(): Boolean {
    var reduce by remember { mutableStateOf(UIAccessibilityIsReduceMotionEnabled()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val token =
            center.addObserverForName(
                UIAccessibilityReduceMotionStatusDidChangeNotification,
                null,
                NSOperationQueue.mainQueue,
            ) { _ ->
                reduce = UIAccessibilityIsReduceMotionEnabled()
            }
        reduce = UIAccessibilityIsReduceMotionEnabled()
        onDispose { center.removeObserver(token) }
    }
    return reduce
}
