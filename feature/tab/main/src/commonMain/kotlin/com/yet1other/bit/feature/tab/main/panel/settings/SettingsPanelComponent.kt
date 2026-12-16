package com.yet1other.bit.feature.tab.main.panel.settings

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.feature.tab.settings.page.about.AboutComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent

/**
 * The Settings tab: the settings list (C10) and the open subpage. In [ChildPanelsMode.SINGLE] the subpage
 * covers the list; in [ChildPanelsMode.DUAL] they are side by side. [backHandler] drives the back gesture
 * animation.
 */
interface SettingsPanelComponent : BackHandlerOwner {
    val panels: Value<ChildPanels<*, SettingsComponent, *, Details, Nothing, Nothing>>

    fun setMode(mode: ChildPanelsMode)

    /** Closes the open subpage. */
    fun onBackClicked()

    /**
     * The open subpage; [page] lets the list mark it when both are shown. Only pages with a Default are here: the
     * Notifications and Network pages (contract and Preview in feature:tab:settings) join with their milestones,
     * each as one more [SettingsComponent.Page] and one more class.
     */
    sealed class Details(val page: SettingsComponent.Page) {
        class Privacy(val component: PrivacyComponent) : Details(SettingsComponent.Page.Privacy)
        class ChatsAndMedia(val component: ChatsAndMediaComponent) : Details(SettingsComponent.Page.ChatsAndMedia)
        class About(val component: AboutComponent) : Details(SettingsComponent.Page.About)
    }

    sealed interface Output {
        /** From the list's Emergency wipe row: the root opens C11. */
        data object EmergencyWipe : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): SettingsPanelComponent
    }
}
