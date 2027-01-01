package com.yet1other.bit.feature.tab.main.panel.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.decompose.router.panels.PanelsNavigation
import com.arkivanov.decompose.router.panels.activateDetails
import com.arkivanov.decompose.router.panels.childPanels
import com.arkivanov.decompose.router.panels.dismissDetails
import com.arkivanov.decompose.router.panels.setMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.instancekeeper.getOrCreate
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent.Details
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent.Output
import com.yet1other.bit.feature.tab.main.search.InMemoryRecentSearches
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.people.PeopleComponent
import dev.zacsweers.metro.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

internal class DefaultPeoplePanelComponent(
    componentContext: ComponentContext,
    private val people: PeopleComponent.Factory,
    private val profile: ProfileComponent.Factory,
    search: SearchComponent.Factory,
    private val onOutput: (Output) -> Unit,
) : PeoplePanelComponent, ComponentContext by componentContext {

    /** The tab's search, kept while the tab lives; its recent queries are this tab's own. */
    override val search: SearchComponent =
        search(
            childContext(key = "search"),
            SearchComponent.Origin.People,
            instanceKeeper.getOrCreate("search.recents") { InMemoryRecentSearches() },
            ::onSearchOutput,
        )

    private val navigation = PanelsNavigation<Unit, ProfileConfig, Nothing>()

    override val panels: Value<ChildPanels<*, PeopleComponent, *, Details, Nothing, Nothing>> =
        childPanels(
            source = navigation,
            serializers = Unit.serializer() to ProfileConfig.serializer(),
            initialPanels = { Panels(main = Unit) },
            handleBackButton = true,
            mainFactory = { _, context -> people(context, ::onPeopleOutput) },
            detailsFactory = { config, context ->
                val id = ChatId(config.chatId)
                Details(id, profile(context, id, ::onProfileOutput))
            },
        )

    private fun onPeopleOutput(output: PeopleComponent.Output) {
        when (output) {
            is PeopleComponent.Output.OpenProfile -> navigation.activateDetails(ProfileConfig(output.chat.value))
            is PeopleComponent.Output.RecordVoice -> onOutput(Output.RecordVoice(output.chat))
        }
    }

    private fun onSearchOutput(output: SearchComponent.Output) {
        when (output) {
            is SearchComponent.Output.OpenPerson -> {
                if (panels.value.mode == ChildPanelsMode.SINGLE) search.onCloseClicked()
                navigation.activateDetails(ProfileConfig(output.chat.value))
            }
            is SearchComponent.Output.OpenChat -> Unit
        }
    }

    private fun onProfileOutput(output: ProfileComponent.Output) {
        when (output) {
            ProfileComponent.Output.Back -> onBackClicked()
            is ProfileComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.chat))
            // Nothing here shows your code beside a profile.
            ProfileComponent.Output.OpeningVerify -> Unit
            is ProfileComponent.Output.OpenSearch -> onOutput(Output.OpenSearch(output.chat))
        }
    }

    override fun setMode(mode: ChildPanelsMode) = navigation.setMode(mode)

    override fun onBackClicked() = navigation.dismissDetails()

    @Serializable private data class ProfileConfig(val chatId: Long)
}

@Inject
internal class DefaultPeoplePanelComponentFactory(
    private val people: PeopleComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val search: SearchComponent.Factory,
) : PeoplePanelComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): PeoplePanelComponent =
        DefaultPeoplePanelComponent(componentContext, people, profile, search, onOutput)
}
