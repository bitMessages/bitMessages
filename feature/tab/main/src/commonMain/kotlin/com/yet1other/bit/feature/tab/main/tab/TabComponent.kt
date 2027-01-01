package com.yet1other.bit.feature.tab.main.tab

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.outbox.OutboxComponent

/**
 * The app after onboarding: the Chats, People, Outbox and Settings tabs. A tab keeps its state (an open chat, an open
 * subpage) while another tab is shown; back returns to the tab shown before. Tabs switch instantly.
 */
interface TabComponent {
    val childStack: Value<ChildStack<*, MainChild>>

    /**
     * The shown tab's search, for the field in the tab bar (N3 v3): Chats and People have one, Outbox and Settings
     * none. Switching tabs closes an open search first, dropping its query.
     */
    val barSearch: Value<BarSearch>

    /** What the navigation bar shows besides the tabs. */
    val model: Value<Model>

    fun openChats()

    fun openPeople()

    fun openOutbox()

    fun openSettings()

    /**
     * Shows the Chats tab with this chat open (from a profile in People, or a link in a running app), or with its
     * invitation when you are [invited].
     */
    fun openChat(id: ChatId, invited: Boolean = false)

    /** [openChat] with the recorder on: a voice message in place of a call. */
    fun openRecorder(id: ChatId)

    /**
     * One pane, or list and details side by side. The UI sets it from the window width; every tab with details follows
     * it, the ones not shown too, so a tab never opens in the wrong layout.
     */
    fun setPanelsMode(mode: ChildPanelsMode)

    /** [search] is null on a tab without search. */
    data class BarSearch(val search: SearchComponent?)

    data class Model(
        /** The Outbox badge: messages that failed; 0 for none. */
        val outboxFailed: Int,
    )

    sealed class MainChild {
        class ChatsChild(val component: ChatsPanelComponent) : MainChild()

        class PeopleChild(val component: PeoplePanelComponent) : MainChild()

        class OutboxChild(val component: OutboxComponent) : MainChild()

        class SettingsChild(val component: SettingsPanelComponent) : MainChild()
    }

    sealed interface Output {
        /** Settings > Emergency wipe: the root opens C11 over the tabs. */
        data object EmergencyWipe : Output
    }

    /** The chat the tabs start on. [invited]: it is an invitation, so its sheet is open over the list and no chat. */
    data class StartChat(val id: ChatId, val invited: Boolean = false)

    /** [startChat] is open in the Chats tab from the start (a link, ADR-057); null starts on the chat list. */
    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            startChat: StartChat?,
            onOutput: (Output) -> Unit,
        ): TabComponent
    }
}
