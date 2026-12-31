package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable

/**
 * The icons of the status and navigation bar follow the theme the app shows, which may not be the system's. Every entry
 * of the app calls it inside its theme. [followsSystem]: the theme is the system's one.
 */
@Composable internal expect fun SystemBarsTheme(dark: Boolean, followsSystem: Boolean)

/** Which icons the bars of one window get: the theme's, or light ones while a black screen holds them. */
internal class BarIcons(var lightTheme: Boolean) {
    private var holds = 0

    /** True: dark icons, for a light background. */
    val dark: Boolean
        get() = lightTheme && holds == 0

    fun hold() {
        holds++
    }

    fun release() {
        holds--
    }
}
