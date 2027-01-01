package com.yet1other.bit.feature.tab.main.panel.people

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.people.PeopleComponent

/**
 * The People tab: the people list (C6) and the open profile (C7). In [ChildPanelsMode.SINGLE] the profile covers the
 * list; in [ChildPanelsMode.DUAL] they are side by side. "Message" on the profile leaves the tab through
 * [Output.OpenChat]; the Chats tab shows that chat. [backHandler] drives the back gesture animation. [search] is the
 * tab's search state (N3 v3): a person found opens their profile, closing search on one pane.
 */
interface PeoplePanelComponent : BackHandlerOwner {
    val panels: Value<ChildPanels<*, PeopleComponent, *, Details, Nothing, Nothing>>

    val search: SearchComponent

    fun setMode(mode: ChildPanelsMode)

    /** Closes the open profile. */
    fun onBackClicked()

    /** The open profile; [chat] lets the list mark the person when both are shown. */
    class Details(val chat: ChatId, val component: ProfileComponent)

    sealed interface Output {
        data class OpenChat(val chat: ChatId) : Output

        /** The chat with the recorder on: a voice message in place of a call. */
        data class RecordVoice(val chat: ChatId) : Output

        /** Search on the profile. */
        data class OpenSearch(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): PeoplePanelComponent
    }
}
