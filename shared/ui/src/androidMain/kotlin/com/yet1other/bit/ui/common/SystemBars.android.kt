package com.yet1other.bit.ui.common

import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat
import java.util.WeakHashMap

private val windows = WeakHashMap<Window, BarIcons>()

private fun Window.barIcons(): BarIcons =
    windows.getOrPut(this) { BarIcons(WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars) }

private fun Window.show(icons: BarIcons) {
    val bars = WindowCompat.getInsetsController(this, decorView)
    bars.isAppearanceLightStatusBars = icons.dark
    bars.isAppearanceLightNavigationBars = icons.dark
}

@Composable
internal actual fun SystemBarsTheme(dark: Boolean, followsSystem: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, dark) {
        val icons = window.barIcons()
        icons.lightTheme = !dark
        window.show(icons)
        onDispose {}
    }
}

@Composable
internal actual fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val icons = window.barIcons()
        icons.hold()
        window.show(icons)
        onDispose {
            icons.release()
            window.show(icons)
        }
    }
}
