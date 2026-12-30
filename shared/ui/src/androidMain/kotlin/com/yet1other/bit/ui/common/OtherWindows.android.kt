package com.yet1other.bit.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Needs HIDE_OVERLAY_WINDOWS in the app's manifest: without it the system throws. */
@Composable
internal actual fun rememberOtherWindows(): OtherWindows {
    val context = LocalContext.current
    return remember(context) {
        val window = context.findActivity()?.window
        OtherWindows { hidden ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window?.setHideOverlayWindows(hidden)
        }
    }
}

/** Null in a preview. */
private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
