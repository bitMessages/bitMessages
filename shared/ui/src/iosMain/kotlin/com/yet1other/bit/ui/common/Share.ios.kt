package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberShare(onEnded: (path: String) -> Unit): (path: String) -> Boolean {
    val ended by rememberUpdatedState(onEnded)
    return share@{ path ->
        val screen = appScreen()
        if (screen == null || screen.presentedViewController != null) return@share false
        val sheet =
            UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(path)), applicationActivities = null)
        // Called for each app that was picked and for a cancel; the file goes when the sheet does.
        sheet.completionWithItemsHandler = { activity, completed, _, _ ->
            if (completed || activity == null) ended(path)
        }
        // On a wide screen it is a popover and needs a place: the middle of the lower edge.
        sheet.popoverPresentationController?.apply {
            sourceView = screen.view
            sourceRect = screen.view.bounds.useContents { CGRectMake(size.width / 2, size.height, 0.0, 0.0) }
        }
        screen.presentViewController(sheet, animated = true, completion = null)
        true
    }
}

@Composable internal actual fun LightSystemBarIcons() = Unit
