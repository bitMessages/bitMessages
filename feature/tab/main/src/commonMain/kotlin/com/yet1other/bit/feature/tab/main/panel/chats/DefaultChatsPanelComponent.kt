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
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.ChatComponent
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
    startChat: ChatId?,
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    search: SearchComponent.Factory,
    private val chatOnScreen: ChatOnScreen,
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
            initialPanels = { Panels(main = Unit, details = startChat?.let { DetailsConfig.Chat(it.value) }) },
            savePanels = { SerializableContainer(it, panelsSerializer) },
            restorePanels = { it.consume(panelsSerializer)?.withoutLivePage() },
            handleBackButton = true,
            mainFactory = { _, context -> chats(context, ::onChatsOutput) },
            detailsFactory = { config, context ->
                val id = ChatId((config as DetailsConfig.Chat).chatId)
                chatOnScreen.follow(context.lifecycle, id)
                Details(id, chat(context, id, ::onChatOutput))
            },
            extraFactory = { config, context ->
                val id = ChatId(config.chatId)
                Extra(id, profile(context, id, ::onProfileOutput))
            },
        )

    init {
        // An open search takes the title away and its keyboard covers the countdown to the wipe that the title started:
        // one that nobody sees must not run (ADR-039).
        this.search.model.subscribe { if (it.active) panels.value.main.instance.onWipeCancelled() }
    }

    private fun onChatsOutput(output: ChatsComponent.Output) {
        when (output) {
            is ChatsComponent.Output.OpenChat -> openChat(output.id)
        }
    }

    private fun onSearchOutput(output: SearchComponent.Output) {
        when (output) {
            is SearchComponent.Output.OpenChat -> openChat(output.id)
            is SearchComponent.Output.OpenPerson -> Unit
        }
    }

    private fun onChatOutput(output: ChatComponent.Output) {
        when (output) {
            ChatComponent.Output.Back -> onBackClicked()
            is ChatComponent.Output.OpenProfile -> openProfile(output.chat)
            // Message privately: the peer's chat takes the Live area's place.
            is ChatComponent.Output.OpenChat -> openChat(output.chat)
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

    /**
     * One pane: an open search closes under the chat, so it does not keep focus and the keyboard behind it, and back
     * from the chat lands on the list. Two panes: the chat opens beside the results, which stay. Every way in takes
     * this path: a search result, a row, another tab, a link.
     */
    override fun openChat(id: ChatId) {
        if (panels.value.mode == ChildPanelsMode.SINGLE) search.onCloseClicked()
        navigate { it.copy(details = DetailsConfig.Chat(id.value), extra = null) }
    }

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

        /** The Live area had a page of its own until 2026-12-22; only a state saved before that still names it. */
        @Serializable
        data object Live : DetailsConfig
    }

    @Serializable
    private data class ProfileConfig(val chatId: Long)

    private companion object {
        val panelsSerializer = Panels.serializer(Unit.serializer(), DetailsConfig.serializer(), ProfileConfig.serializer())

        /** An older saved state opens on the list instead of failing to load. */
        fun Panels<Unit, DetailsConfig, ProfileConfig>.withoutLivePage() =
            if (details == DetailsConfig.Live) copy(details = null, extra = null) else this
    }
}

@Inject
internal class DefaultChatsPanelComponentFactory(
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val search: SearchComponent.Factory,
    private val chatOnScreen: ChatOnScreen,
) : ChatsPanelComponent.Factory {
    override fun invoke(componentContext: ComponentContext, startChat: ChatId?): ChatsPanelComponent =
        DefaultChatsPanelComponent(componentContext, startChat, chats, chat, profile, search, chatOnScreen)
}
