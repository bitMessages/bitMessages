package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Calls [onLost] when the window loses the focus it had, which on Android is all that tells of the notification shade
 * over the app. A window that has no focus yet, as after a rotation, has lost nothing.
 */
@Composable
internal fun WindowFocusLostEffect(onLost: () -> Unit) {
    val window = LocalWindowInfo.current
    val lost by rememberUpdatedState(onLost)
    LaunchedEffect(window) {
        var had = false
        snapshotFlow { window.isWindowFocused }
            .collect { focused ->
                if (had && !focused) lost()
                had = focused
            }
    }
}
