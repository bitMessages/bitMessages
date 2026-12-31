package com.yet1other.bit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.ui.common.SystemBarsTheme
import com.yet1other.bit.ui.common.rememberReduceMotion
import com.yet1other.bit.ui.screens.root.launch.DatabaseClosedContent

/**
 * What `LaunchContent` shows instead of [App] when the database cannot be opened. The theme follows the system, as in
 * [DatabaseNewerApp].
 */
@Composable
fun DatabaseClosedApp(component: DatabaseClosedComponent) {
    AppTheme(darkTheme = isSystemInDarkTheme(), reduceMotion = rememberReduceMotion()) {
        SystemBarsTheme(LocalDarkTheme.current, followsSystem = true)
        DatabaseClosedContent(component)
    }
}
