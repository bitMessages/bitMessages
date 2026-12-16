package com.yet1other.bit.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.common.rememberReduceMotion
import com.yet1other.bit.ui.screens.wipe.WipeContent

/**
 * What `LaunchContent` shows instead of [App] when an unfinished emergency wipe failed again at launch: C11 alone,
 * at "Wipe did not finish". The theme follows the system, as in [DatabaseNewerApp]: nothing may open the database.
 */
@Composable
fun WipeUnfinishedApp(wipe: WipeComponent) {
    AppTheme(darkTheme = isSystemInDarkTheme(), reduceMotion = rememberReduceMotion()) {
        WipeContent(wipe)
    }
}
