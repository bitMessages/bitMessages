package com.yet1other.bit.feature.tab.main.panel.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.decompose.router.panels.PanelsNavigation
import com.arkivanov.decompose.router.panels.childPanels
import com.arkivanov.decompose.router.panels.setMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.instancekeeper.getOrCreate
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.assistant.AssistantComponent
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.live.LiveComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent.Details
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent.Extra
import com.yet1other.bit.feature.tab.main.search.InMemoryRecentSearches
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import dev.zacsweers.metro.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

internal class DefaultChatsPanelComponent(
    componentContext: ComponentContext,
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val live: LiveComponent.Factory,
    private val assistant: AssistantComponent.Factory,
    search: SearchComponent.Factory,
) : ChatsPanelComponent, ComponentContext by componentContext {

    /** The tab's search, kept while the tab lives; its recent queries are this tab's own. */
    override val search: SearchComponent = search(
        childContext(key = "search"),
        SearchComponent.Origin.Chats,
        instanceKeeper.getOrCreate("search.recents") { InMemoryRecentSearches() },
        ::onSearchOutput,
    )

    private val navigation = PanelsNavigation<Unit, DetailsConfig, ProfileConfig>()

    override val panels: Value<ChildPanels<*, ChatsComponent, *, Details, *, Extra>> =
        childPanels(
            source = navigation,
            serializers = Triple(Unit.serializer(), DetailsConfig.serializer(), ProfileConfig.serializer()),
            initialPanels = { Panels(main = Unit) },
            handleBackButton = true,
            mainFactory = { _, context -> chats(context, ::onChatsOutput) },
            detailsFactory = { config, context ->
                when (config) {
                    is DetailsConfig.Chat -> {
                        val id = ChatId(config.chatId)
                        Details.Chat(id, chat(context, id, ::onChatOutput))
                    }
                    DetailsConfig.Live -> Details.Live(live(context, ::onLiveOutput))
                    DetailsConfig.Assistant -> Details.Assistant(assistant(context, ::onAssistantOutput))
                }
            },
            extraFactory = { config, context ->
                val id = ChatId(config.chatId)
                Extra(id, profile(context, id, ::onProfileOutput))
            },
        )

    private fun onChatsOutput(output: ChatsComponent.Output) {
        when (output) {
            is ChatsComponent.Output.OpenChat -> openChat(output.id)
            ChatsComponent.Output.OpenLiveArea -> openLiveArea()
            ChatsComponent.Output.OpenAssistant -> openAssistant()
        }
    }

    private fun onSearchOutput(output: SearchComponent.Output) {
        when (output) {
            is SearchComponent.Output.OpenChat -> {
                // One pane: search closes under the chat, so back from the chat lands on the list. Two panes: the
                // chat opens beside the results, which stay.
                if (panels.value.mode == ChildPanelsMode.SINGLE) search.onCloseClicked()
                openChat(output.id)
            }
            is SearchComponent.Output.OpenPerson -> Unit
        }
    }

    private fun onChatOutput(output: ChatComponent.Output) {
        when (output) {
            ChatComponent.Output.Back -> onBackClicked()
            is ChatComponent.Output.OpenProfile -> openProfile(output.chat)
        }
    }

    private fun onLiveOutput(output: LiveComponent.Output) {
        when (output) {
            LiveComponent.Output.Back -> onBackClicked()
            // Message privately: the peer's chat takes the Live area's place.
            is LiveComponent.Output.OpenChat -> openChat(output.chat)
            // View profile: over the peer's chat, so back from the profile lands in that chat.
            is LiveComponent.Output.OpenProfile ->
                navigate { it.copy(details = DetailsConfig.Chat(output.chat.value), extra = ProfileConfig(output.chat.value)) }
        }
    }

    private fun onAssistantOutput(output: AssistantComponent.Output) {
        when (output) {
            AssistantComponent.Output.Back -> onBackClicked()
        }
    }

    private fun onProfileOutput(output: ProfileComponent.Output) {
        when (output) {
            ProfileComponent.Output.Back -> navigate { it.copy(extra = null) }
            // "Message" on the profile: that chat, with the profile closed (often the chat it was opened from).
            is ProfileComponent.Output.OpenChat -> openChat(output.chat)
        }
    }

    override fun setMode(mode: ChildPanelsMode) = navigation.setMode(mode)

    override fun onBackClicked() =
        navigate { if (it.extra != null) it.copy(extra = null) else it.copy(details = null) }

    override fun openChat(id: ChatId) = navigate { it.copy(details = DetailsConfig.Chat(id.value), extra = null) }

    override fun openLiveArea() = navigate { it.copy(details = DetailsConfig.Live, extra = null) }

    override fun openAssistant() = navigate { it.copy(details = DetailsConfig.Assistant, extra = null) }

    override fun openProfile(chat: ChatId) = navigate { it.copy(extra = ProfileConfig(chat.value)) }

    private fun navigate(
        transform: (Panels<Unit, DetailsConfig, ProfileConfig>) -> Panels<Unit, DetailsConfig, ProfileConfig>,
    ) {
        navigation.navigate(transform) { _, _ -> }
    }

    @Serializable
    private sealed interface DetailsConfig {
        @Serializable
        data class Chat(val chatId: Long) : DetailsConfig

        @Serializable
        data object Live : DetailsConfig

        @Serializable
        data object Assistant : DetailsConfig
    }

    @Serializable
    private data class ProfileConfig(val chatId: Long)
}

@Inject
internal class DefaultChatsPanelComponentFactory(
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val live: LiveComponent.Factory,
    private val assistant: AssistantComponent.Factory,
    private val search: SearchComponent.Factory,
) : ChatsPanelComponent.Factory {
    override fun invoke(componentContext: ComponentContext): ChatsPanelComponent =
        DefaultChatsPanelComponent(componentContext, chats, chat, profile, live, assistant, search)
}
