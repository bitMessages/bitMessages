package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable

/**
 * Opens the system's share sheet with the file at a path: the file only, no text. [onEnded] gets the path once the
 * system is done with it; Android never says so. False when the sheet could not open.
 */
@Composable internal expect fun rememberShare(onEnded: (path: String) -> Unit): (path: String) -> Boolean

/**
 * While it is shown, the clock and the icons of the system are light, for a screen that is dark in both themes. Android
 * only.
 */
@Composable internal expect fun LightSystemBarIcons()
