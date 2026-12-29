package com.yet1other.bit.feature.tab.main.panel.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent

/**
 * The Chats tab: the chat list (C2) in the main panel, the open chat (C3, C5, C16) in details and the peer's
 * profile (C7) or the group's page (ADR-061) in the extra panel. In [ChildPanelsMode.SINGLE] each covers the one before; in [ChildPanelsMode.DUAL] the list and
 * the top one are side by side; in [ChildPanelsMode.TRIPLE] all three. [backHandler] drives the back gesture
 * animation; back closes the profile first, then the chat. [search] is the tab's search state (N3 v3): while it is
 * active the list shows its results in place; opening a result closes it on one pane and keeps it on two.
 *
 * "New group" is a page over all of it ([pageSlot]), and the question before leaving a group ([dialogSlot]) is asked here because its row,
 * its chat and its page all lead to it.
 */
interface ChatsPanelComponent : BackHandlerOwner {
    val panels: Value<ChildPanels<*, ChatsComponent, *, Details, *, Extra>>

    val search: SearchComponent

    /** "New group", over every panel: Back closes it before anything under it ([PAGE_BACK_PRIORITY]). */
    val pageSlot: Value<ChildSlot<*, InviteComponent>>

    /** "Leave Camp B?" */
    val dialogSlot: Value<ChildSlot<*, LeaveGroupComponent>>

    fun setMode(mode: ChildPanelsMode)

    /** Closes the profile or the group's page when one is open, else the chat. A profile opened from a group's page leads back to it. */
    fun onBackClicked()

    /** Shows the chat over the list (from another tab, a profile, a link in a running app); closes any profile. */
    fun openChat(id: ChatId)

    /** Shows the peer's profile over the open chat. */
    fun openProfile(chat: ChatId)

    /** The open chat: with a person, Saved messages or the Live area; [id] lets the list mark it when both are shown. */
    class Details(val id: ChatId, val component: ChatComponent)

    /** What stands over the open chat. */
    sealed interface Extra {
        val chat: ChatId

        /** The profile of the peer in [chat]. */
        class Profile(override val chat: ChatId, val component: ProfileComponent) : Extra

        /** The page of the group [chat]. */
        class Group(override val chat: ChatId, val component: GroupInfoComponent) : Extra
    }

    /** [startChat] is open from the start, over the list (a link, ADR-057); null starts on the list. */
    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, startChat: ChatId?): ChatsPanelComponent
    }

    companion object {
        /** Of the callback of [pageSlot] in [backHandler]. Decompose gives everything inside the panels one more than the default. */
        const val PAGE_BACK_PRIORITY = 2
    }
}
