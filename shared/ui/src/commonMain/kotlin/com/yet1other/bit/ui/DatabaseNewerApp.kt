package com.yet1other.bit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.ui.common.SystemBarsTheme
import com.yet1other.bit.ui.common.rememberReduceMotion
import com.yet1other.bit.ui.screens.update.DatabaseNewerContent

/**
 * What `LaunchContent` shows instead of [App] when the database was saved by a newer build (package A). The theme
 * follows the system: the app's own theme setting is in the database, which nothing may open.
 */
@Composable
fun DatabaseNewerApp() {
    AppTheme(darkTheme = isSystemInDarkTheme(), reduceMotion = rememberReduceMotion()) {
        SystemBarsTheme(LocalDarkTheme.current, followsSystem = true)
        DatabaseNewerContent()
    }
}
