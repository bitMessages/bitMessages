package com.yet1other.bit.feature.tab.main.panel.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.decompose.router.panels.PanelsNavigation
import com.arkivanov.decompose.router.panels.childPanels
import com.arkivanov.decompose.router.panels.setMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.instancekeeper.getOrCreate
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent.Details
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent.Extra
import com.yet1other.bit.feature.tab.main.search.InMemoryRecentSearches
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import dev.zacsweers.metro.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

internal class DefaultChatsPanelComponent(
    componentContext: ComponentContext,
    startChat: TabComponent.StartChat?,
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val info: GroupInfoComponent.Factory,
    private val leave: LeaveGroupComponent.Factory,
    private val invitation: InvitationComponent.Factory,
    search: SearchComponent.Factory,
) : ChatsPanelComponent, ComponentContext by componentContext {

    /** The tab's search, kept while the tab lives; its recent queries are this tab's own. */
    override val search: SearchComponent =
        search(
            childContext(key = "search"),
            SearchComponent.Origin.Chats,
            instanceKeeper.getOrCreate("search.recents") { InMemoryRecentSearches() },
            ::onSearchOutput,
        )

    private var list: ChatsComponent? = null

    private val navigation = PanelsNavigation<Unit, DetailsConfig, ExtraConfig>()

    override val panels: Value<ChildPanels<*, ChatsComponent, *, Details, *, Extra>> =
        childPanels(
            source = navigation,
            initialPanels = {
                Panels(
                    main = Unit,
                    details = startChat?.takeIf { !it.invited }?.let { DetailsConfig.Chat(it.id.value) },
                )
            },
            savePanels = { SerializableContainer(it, panelsSerializer) },
            restorePanels = { it.consume(panelsSerializer)?.withoutLivePage() },
            handleBackButton = true,
            mainFactory = { _, context -> chats(context, ::onChatsOutput).also { list = it } },
            detailsFactory = { config, context ->
                val id = ChatId((config as DetailsConfig.Chat).chatId)
                val chat = chat(context, id, ::onChatOutput)
                context.stopsCountdown(chat.menuSlot, chat.sheetSlot, chat.dialogSlot, chat.pageSlot)
                Details(id, chat)
            },
            extraFactory = { config, context ->
                val id = ChatId(config.chatId)
                if (config.group) {
                    val info = info(context, id) { onInfoOutput(id, it) }
                    context.stopsCountdown(info.sheetSlot, info.dialogSlot)
                    Extra.Group(id, info)
                } else {
                    val profile = profile(context, id, ::onProfileOutput)
                    context.stopsCountdown(profile.menuSlot, profile.dialogSlot, profile.pageSlot)
                    Extra.Profile(id, profile)
                }
            },
        )

    /**
     * A countdown to the wipe that nobody sees must not run (ADR-039). On one pane the list stops it by leaving the
     * screen. On two it goes on beside a chat, whose sheets, dialogs and menus lie over both. A page stays in its pane,
     * but what it opens does not.
     */
    private fun ComponentContext.stopsCountdown(vararg slots: Value<ChildSlot<*, *>>) = slots.forEach { slot ->
        slot.subscribe(lifecycle) { if (it.child != null) list?.onWipeCancelled() }
    }

    /**
     * The system's Back from a profile that was opened from a group's page; the panels alone would close it down to the
     * chat.
     */
    private val backToGroup = BackCallback(isEnabled = false) { onBackClicked() }

    init {
        backHandler.register(backToGroup)
        panels.subscribe(lifecycle) { backToGroup.isEnabled = (it.extra?.configuration as? ExtraConfig)?.from != null }
    }

    private val dialogs = SlotNavigation<LeaveConfig>()

    override val dialogSlot: Value<ChildSlot<*, LeaveGroupComponent>> =
        childSlot(source = dialogs, serializer = LeaveConfig.serializer(), key = "dialog", handleBackButton = false) {
            config,
            context ->
            leave(context, ChatId(config.chatId)) { output ->
                dialogs.dismiss()
                if (output == LeaveGroupComponent.Output.Left) closeChat(config.chatId)
            }
        }

    private val invitations = SlotNavigation<InvitationConfig>()

    override val invitationSlot: Value<ChildSlot<*, InvitationComponent>> =
        childSlot(
            source = invitations,
            serializer = InvitationConfig.serializer(),
            initialConfiguration = { startChat?.takeIf { it.invited }?.let { InvitationConfig(it.id.value) } },
            key = "invitation",
            handleBackButton = false,
        ) { config, context ->
            val id = ChatId(config.chatId)
            invitation(context, id) { output ->
                when (output) {
                    InvitationComponent.Output.Joined -> openChat(id)
                    InvitationComponent.Output.Closed -> invitations.dismiss()
                    InvitationComponent.Output.NotSaved -> {
                        invitations.dismiss()
                        panels.value.main.instance.onInvitationNotSaved()
                    }
                }
            }
        }

    init {
        // An open search takes the title away, and its keyboard covers the countdown that the title started.
        this.search.model.subscribe { if (it.active) list?.onWipeCancelled() }
    }

    private fun onChatsOutput(output: ChatsComponent.Output) {
        when (output) {
            is ChatsComponent.Output.OpenChat -> openChat(output.id, output.invited)
            is ChatsComponent.Output.LeaveGroup -> askToLeave(output.id)
        }
    }

    private fun onSearchOutput(output: SearchComponent.Output) {
        when (output) {
            is SearchComponent.Output.OpenChat -> openChat(output.id, output.invited)
            is SearchComponent.Output.OpenPerson -> Unit
        }
    }

    private fun onChatOutput(output: ChatComponent.Output) {
        when (output) {
            ChatComponent.Output.Back -> onBackClicked()
            is ChatComponent.Output.OpenProfile -> openProfile(output.chat)
            // Message privately: the peer's chat takes the Live area's place.
            is ChatComponent.Output.OpenChat -> openChat(output.chat)
            is ChatComponent.Output.OpenInvitation -> openChat(output.chat, invited = true)
            is ChatComponent.Output.OpenGroup ->
                navigate { it.copy(extra = ExtraConfig(output.chat.value, group = true)) }
            is ChatComponent.Output.LeaveGroup -> askToLeave(output.chat)
        }
    }

    private fun onProfileOutput(output: ProfileComponent.Output) {
        when (output) {
            ProfileComponent.Output.Back -> navigate { it.copy(extra = it.extra?.under()) }
            // "Message" on the profile: that chat, with the profile closed (often the chat it was opened from).
            is ProfileComponent.Output.OpenChat -> openChat(output.chat)
            // Nothing here shows your code beside a profile.
            ProfileComponent.Output.OpeningVerify -> Unit
            is ProfileComponent.Output.OpenSearch -> openSearch(output.chat)
        }
    }

    private fun onInfoOutput(group: ChatId, output: GroupInfoComponent.Output) {
        when (output) {
            GroupInfoComponent.Output.Back -> navigate { it.copy(extra = null) }
            is GroupInfoComponent.Output.OpenProfile ->
                navigate { it.copy(extra = ExtraConfig(output.chat.value, from = group.value)) }
            is GroupInfoComponent.Output.OpenChat -> openChat(output.chat)
            GroupInfoComponent.Output.Search -> openSearch(group)
            GroupInfoComponent.Output.Leave -> askToLeave(group)
        }
    }

    override fun setMode(mode: ChildPanelsMode) = navigation.setMode(mode)

    override fun onBackClicked() = navigate {
        if (it.extra != null) it.copy(extra = it.extra?.under()) else it.copy(details = null)
    }

    /**
     * One pane: an open search closes under the chat, so it does not keep focus and the keyboard behind it, and back
     * from the chat lands on the list. Two panes: the chat opens beside the results, which stay. Every way in takes
     * this path: a search result, a row, another tab, a link, a notification. What stood over the panels would hide the
     * chat, or ask about another one, so it goes. An invitation stands over the list: on one pane, and when it is of
     * the open chat, that chat closes.
     */
    override fun openChat(id: ChatId, invited: Boolean) {
        if (panels.value.mode == ChildPanelsMode.SINGLE) search.onCloseClicked()
        panels.value.main.instance.onSheetDismissed()
        dialogs.dismiss()
        if (invited) {
            list?.onWipeCancelled() // The sheet covers it.
            invitations.activate(InvitationConfig(id.value))
            if (panels.value.mode == ChildPanelsMode.SINGLE) navigate { it.copy(details = null, extra = null) }
            else closeChat(id.value)
        } else {
            invitations.dismiss()
            navigate { it.copy(details = DetailsConfig.Chat(id.value), extra = null) }
        }
    }

    override fun openSearch(id: ChatId) {
        openChat(id)
        panels.value.details?.instance?.component?.onSearchClicked()
    }

    override fun openRecorder(id: ChatId) {
        openChat(id)
        panels.value.details?.instance?.component?.onMicClicked()
    }

    override fun openProfile(chat: ChatId) = navigate { it.copy(extra = ExtraConfig(chat.value)) }

    override fun openArchived() {
        if (panels.value.mode == ChildPanelsMode.SINGLE) navigate { it.copy(details = null, extra = null) }
        list?.onArchivedClicked()
    }

    private fun askToLeave(group: ChatId) {
        list?.onWipeCancelled() // The question covers it.
        dialogs.activate(LeaveConfig(group.value))
    }

    /** The chat is gone: so is what stood over it. */
    private fun closeChat(id: Long) = navigate {
        if ((it.details as? DetailsConfig.Chat)?.chatId == id) it.copy(details = null, extra = null) else it
    }

    private fun navigate(
        transform: (Panels<Unit, DetailsConfig, ExtraConfig>) -> Panels<Unit, DetailsConfig, ExtraConfig>,
    ) {
        navigation.navigate(transform) { _, _ -> }
    }

    @Serializable
    private sealed interface DetailsConfig {
        @Serializable data class Chat(val chatId: Long) : DetailsConfig

        /** The Live area had a page of its own until 2026-12-22; only a state saved before that still names it. */
        @Serializable data object Live : DetailsConfig
    }

    @Serializable private data class LeaveConfig(val chatId: Long)

    @Serializable private data class InvitationConfig(val chatId: Long)

    /**
     * A profile, or the page of a [group]. [from]: the group whose page the profile was opened from. States saved
     * before groups have only the first.
     */
    @Serializable
    private data class ExtraConfig(val chatId: Long, val group: Boolean = false, val from: Long? = null) {
        fun under(): ExtraConfig? = from?.let { ExtraConfig(it, group = true) }
    }

    private companion object {
        val panelsSerializer =
            Panels.serializer(Unit.serializer(), DetailsConfig.serializer(), ExtraConfig.serializer())

        /** An older saved state opens on the list instead of failing to load. */
        fun Panels<Unit, DetailsConfig, ExtraConfig>.withoutLivePage() =
            if (details == DetailsConfig.Live) copy(details = null, extra = null) else this
    }
}

@Inject
internal class DefaultChatsPanelComponentFactory(
    private val chats: ChatsComponent.Factory,
    private val chat: ChatComponent.Factory,
    private val profile: ProfileComponent.Factory,
    private val info: GroupInfoComponent.Factory,
    private val leave: LeaveGroupComponent.Factory,
    private val invitation: InvitationComponent.Factory,
    private val search: SearchComponent.Factory,
) : ChatsPanelComponent.Factory {
    override fun invoke(componentContext: ComponentContext, startChat: TabComponent.StartChat?): ChatsPanelComponent =
        DefaultChatsPanelComponent(componentContext, startChat, chats, chat, profile, info, leave, invitation, search)
}
