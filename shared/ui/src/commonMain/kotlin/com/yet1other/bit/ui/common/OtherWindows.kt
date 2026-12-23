package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** Hides (true) or allows (false) other apps' windows over the window this is shown in. */
internal fun interface OtherWindows {
    fun setHidden(hidden: Boolean)
}

/** Android 12 and later; does nothing on older versions and on iOS, which has no such windows. */
@Composable
internal expect fun rememberOtherWindows(): OtherWindows

/** Tests record the calls with it. */
internal val LocalOtherWindows = staticCompositionLocalOf<OtherWindows?> { null }

/**
 * No other app's window lies over the app while this is composed; they come back as soon as it leaves, for whatever
 * reason. For a screen where a covered button is a danger (C11), not for the whole app: people use bubbles and dimmers.
 */
@Composable
internal fun HideOtherWindows() {
    val windows = LocalOtherWindows.current ?: rememberOtherWindows()
    DisposableEffect(windows) {
        windows.setHidden(true)
        onDispose { windows.setHidden(false) }
    }
}
