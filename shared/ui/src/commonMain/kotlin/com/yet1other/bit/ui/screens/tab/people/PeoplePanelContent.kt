package com.yet1other.bit.ui.screens.tab.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.people_no_selection
import com.yet1other.bit.ui.common.AppChildPanels
import com.yet1other.bit.ui.screens.profile.main.ProfileContent
import com.yet1other.bit.ui.screens.tab.main.PanelPlaceholder
import org.jetbrains.compose.resources.stringResource

/**
 * The People tab: the list and the open profile. On one pane the profile covers the list; on two panes they sit side by
 * side at 40/60 and the open person's row shows as selected. Back closes the profile with the predictive back
 * animation.
 */
@Composable
fun PeoplePanelContent(
    component: PeoplePanelComponent,
    modifier: Modifier = Modifier,
) {
    val panels by component.panels.subscribeAsState()
    val twoPanes = panels.mode != ChildPanelsMode.SINGLE

    AppChildPanels(
        panels = component.panels,
        backHandler = component.backHandler,
        onBack = component::onBackClicked,
        mainChild = {
            PeopleContent(
                component = it.instance,
                selected = if (twoPanes) panels.details?.instance?.chat else null,
                search = component.search,
            )
        },
        detailsChild = { ProfileContent(component = it.instance.component, modifier = Modifier) },
        modifier = modifier,
        secondPanelPlaceholder = { PanelPlaceholder(stringResource(Res.string.people_no_selection)) },
    )
}
