package com.yet1other.bit.feature.tab.main.panel.chats

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.assistant.AssistantComponent
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.live.LiveComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent

/**
 * The Chats tab: the chat list (C2) in the main panel, the open chat (C3) or the Live area (C5) in details and the
 * peer's profile (C7) in the extra panel. In [ChildPanelsMode.SINGLE] each covers the one before; in [ChildPanelsMode.DUAL] the list and
 * the top one are side by side; in [ChildPanelsMode.TRIPLE] all three. [backHandler] drives the back gesture
 * animation; back closes the profile first, then the chat. [search] is the tab's search state (N3 v3): while it is
 * active the list shows its results in place; opening a result closes it on one pane and keeps it on two.
 */
interface ChatsPanelComponent : BackHandlerOwner {
    val panels: Value<ChildPanels<*, ChatsComponent, *, Details, *, Extra>>

    val search: SearchComponent

    fun setMode(mode: ChildPanelsMode)

    /** Closes the profile when it is open, else the chat. */
    fun onBackClicked()

    /** Shows the chat over the list (from another tab, a profile, a notification later); closes any profile. */
    fun openChat(id: ChatId)

    /** Shows the Live area over the list (its row on Home); closes any profile. */
    fun openLiveArea()

    /** Shows the assistant's chat over the list (its row on Home); closes any profile. */
    fun openAssistant()

    /** Shows the peer's profile over the open chat. */
    fun openProfile(chat: ChatId)

    /** What the details panel shows. */
    sealed interface Details {
        /** The open chat; [id] lets the list mark it when both are shown. */
        class Chat(val id: ChatId, val component: ChatComponent) : Details

        /** The Live area, opened from its row on Home. */
        class Live(val component: LiveComponent) : Details

        /** The assistant's chat (ADR-050), opened from its row on Home. */
        class Assistant(val component: AssistantComponent) : Details
    }

    /** The open profile of the peer in [chat]. */
    class Extra(val chat: ChatId, val component: ProfileComponent)

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext): ChatsPanelComponent
    }
}
