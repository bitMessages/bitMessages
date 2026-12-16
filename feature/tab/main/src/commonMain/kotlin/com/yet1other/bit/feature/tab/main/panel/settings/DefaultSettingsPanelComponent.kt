package com.yet1other.bit.feature.tab.main.panel.settings

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.decompose.router.panels.PanelsNavigation
import com.arkivanov.decompose.router.panels.activateDetails
import com.arkivanov.decompose.router.panels.childPanels
import com.arkivanov.decompose.router.panels.dismissDetails
import com.arkivanov.decompose.router.panels.setMode
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.settings.page.about.AboutComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent.Page
import com.yet1other.bit.feature.tab.settings.page.chats.ChatsAndMediaComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import dev.zacsweers.metro.Inject
import kotlinx.serialization.builtins.serializer

internal class DefaultSettingsPanelComponent(
    componentContext: ComponentContext,
    private val settings: SettingsComponent.Factory,
    private val privacy: PrivacyComponent.Factory,
    private val chatsAndMedia: ChatsAndMediaComponent.Factory,
    private val about: AboutComponent.Factory,
    private val onOutput: (SettingsPanelComponent.Output) -> Unit,
) : SettingsPanelComponent, ComponentContext by componentContext {

    /** A subpage is the details configuration. */
    private val navigation = PanelsNavigation<Unit, Page, Nothing>()

    override val panels: Value<ChildPanels<*, SettingsComponent, *, SettingsPanelComponent.Details, Nothing, Nothing>> =
        childPanels(
            source = navigation,
            serializers = Unit.serializer() to Page.serializer(),
            initialPanels = { Panels(main = Unit) },
            handleBackButton = true,
            mainFactory = { _, context -> settings(context, ::onSettingsOutput) },
            detailsFactory = { page, context ->
                when (page) {
                    Page.Privacy -> SettingsPanelComponent.Details.Privacy(privacy(context, ::onPrivacyOutput))
                    Page.ChatsAndMedia -> SettingsPanelComponent.Details.ChatsAndMedia(
                        chatsAndMedia(context) { output ->
                            when (output) {
                                ChatsAndMediaComponent.Output.Back -> onBackClicked()
                            }
                        },
                    )
                    Page.About -> SettingsPanelComponent.Details.About(about(context, onBack = ::onBackClicked))
                }
            },
        )

    private fun onSettingsOutput(output: SettingsComponent.Output) {
        when (output) {
            is SettingsComponent.Output.OpenPage -> navigation.activateDetails(output.page)
            SettingsComponent.Output.EmergencyWipe -> onOutput(SettingsPanelComponent.Output.EmergencyWipe)
        }
    }

    /** No verified peers are listed before M5, so OpenProfile does not come yet. */
    private fun onPrivacyOutput(output: PrivacyComponent.Output) {
        when (output) {
            PrivacyComponent.Output.Back -> onBackClicked()
            is PrivacyComponent.Output.OpenProfile -> Unit
        }
    }

    override fun setMode(mode: ChildPanelsMode) = navigation.setMode(mode)

    override fun onBackClicked() = navigation.dismissDetails()
}

@Inject
internal class DefaultSettingsPanelComponentFactory(
    private val settings: SettingsComponent.Factory,
    private val privacy: PrivacyComponent.Factory,
    private val chatsAndMedia: ChatsAndMediaComponent.Factory,
    private val about: AboutComponent.Factory,
) : SettingsPanelComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        onOutput: (SettingsPanelComponent.Output) -> Unit,
    ): SettingsPanelComponent =
        DefaultSettingsPanelComponent(componentContext, settings, privacy, chatsAndMedia, about, onOutput)
}
