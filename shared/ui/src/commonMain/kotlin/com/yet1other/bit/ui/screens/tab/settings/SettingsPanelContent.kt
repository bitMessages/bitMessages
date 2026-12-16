package com.yet1other.bit.ui.screens.tab.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.experimental.panels.ChildPanels
import com.arkivanov.decompose.extensions.compose.experimental.panels.HorizontalChildPanelsLayout
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.PredictiveBackParams
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.materialPredictiveBackAnimatable
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.ui.screens.tab.main.PanelPlaceholder
import com.yet1other.bit.ui.screens.tab.settings.list.SettingsContent
import com.yet1other.bit.ui.screens.tab.settings.page.about.AboutContent
import com.yet1other.bit.ui.screens.tab.settings.page.chats.ChatsAndMediaContent
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.PrivacyContent

/**
 * The Settings tab: the list and the open subpage, one over the other or side by side (the component's mode).
 * Side by side, the open page's row shows as selected and the page has no back button.
 */
@Composable
fun SettingsPanelContent(
    component: SettingsPanelComponent,
    modifier: Modifier = Modifier,
) {
    val panels by component.panels.subscribeAsState()
    val twoPanes = panels.mode != ChildPanelsMode.SINGLE

    ChildPanels(
        panels = component.panels,
        mainChild = {
            SettingsContent(
                component = it.instance,
                selected = if (twoPanes) panels.details?.instance?.page else null,
            )
        },
        detailsChild = {
            when (val details = it.instance) {
                is SettingsPanelComponent.Details.Privacy -> PrivacyContent(details.component, showBack = !twoPanes)
                is SettingsPanelComponent.Details.ChatsAndMedia ->
                    ChatsAndMediaContent(details.component, showBack = !twoPanes)
                is SettingsPanelComponent.Details.About -> AboutContent(details.component, showBack = !twoPanes)
            }
        },
        modifier = modifier,
        secondPanelPlaceholder = { PanelPlaceholder(text = null) },
        layout = remember { HorizontalChildPanelsLayout(dualWeights = 0.4f to 0.6f) },
        predictiveBackParams = { state ->
            if (state.mode == ChildPanelsMode.SINGLE && state.details != null) {
                PredictiveBackParams(
                    backHandler = component.backHandler,
                    onBack = component::onBackClicked,
                    animatable = ::materialPredictiveBackAnimatable,
                )
            } else {
                null
            }
        },
    )
}
