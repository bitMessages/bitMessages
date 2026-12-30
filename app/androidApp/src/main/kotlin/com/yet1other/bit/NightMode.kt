package com.yet1other.bit

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import com.yet1other.bit.domain.settings.model.ThemeMode

/**
 * Tells the system the theme of Settings > Appearance: it draws the splash before any code of the app runs, and it
 * keeps the mode for the next start. A mode it has already changes nothing. Below Android 12 there is no such setting,
 * and the splash follows the phone.
 */
internal fun Context.keepNightMode(theme: ThemeMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    getSystemService(UiModeManager::class.java)
        .setApplicationNightMode(
            when (theme) {
                // For one app this is no schedule: the app has no mode of its own and follows the phone.
                ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
            },
        )
}
