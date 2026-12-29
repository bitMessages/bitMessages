package com.yet1other.bit.ui.screens.root.launch

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.ui.App
import com.yet1other.bit.ui.DatabaseClosedApp
import com.yet1other.bit.ui.DatabaseNewerApp
import com.yet1other.bit.ui.WipeOnlyApp

/**
 * The UI entry point for every platform (Android's MainActivity, iOS's IosApp): the one screen [LaunchComponent] shows.
 * Each screen sets its own theme, since only the app may read the theme setting from the database.
 */
@Composable
fun LaunchContent(component: LaunchComponent, modifier: Modifier = Modifier) {
    Children(stack = component.stack, modifier = modifier.fillMaxSize()) { child ->
        when (val instance = child.instance) {
            is LaunchComponent.Child.Main -> App(instance.root)
            is LaunchComponent.Child.WipeUnfinished -> WipeOnlyApp(instance.wipe)
            LaunchComponent.Child.DatabaseNewer -> DatabaseNewerApp()
            is LaunchComponent.Child.DatabaseClosed -> DatabaseClosedApp(instance.component)
            is LaunchComponent.Child.Erase -> WipeOnlyApp(instance.wipe)
        }
    }
}
