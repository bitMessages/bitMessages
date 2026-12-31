package com.yet1other.bit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.ui.common.SystemBarsTheme
import com.yet1other.bit.ui.common.rememberReduceMotion
import com.yet1other.bit.ui.screens.wipe.WipeContent

/**
 * C11 with no app under it: at "Wipe did not finish" when an unfinished emergency wipe failed again at launch, or
 * opened with "Erase and start over" when the database cannot be read. The theme follows the system, as in
 * [DatabaseNewerApp]: nothing may open the database.
 */
@Composable
fun WipeOnlyApp(wipe: WipeComponent) {
    AppTheme(darkTheme = isSystemInDarkTheme(), reduceMotion = rememberReduceMotion()) {
        SystemBarsTheme(LocalDarkTheme.current, followsSystem = true)
        WipeContent(wipe)
    }
}
