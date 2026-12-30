package com.yet1other.bit.feature.tab.settings.page.notifications.muted

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerName
import kotlinx.coroutines.flow.Flow

/** The page Muted chats: each chat with Unmute. A chat that was unmuted leaves the list, and [notices] says so. */
interface MutedChatsComponent {
    /** The newest activity first. */
    val model: Value<Model>

    val notices: Flow<Notice>

    fun onUnmuteClicked(chat: ChatId)

    fun onBackClicked()

    /** [chats] is null until they are loaded. */
    data class Model(val chats: List<Item>?)

    /** [avatar]: null when it is not known yet. */
    data class Item(val chat: ChatId, val title: Title, val avatar: Avatar?)

    sealed interface Title {
        data class Person(val name: PeerName) : Title
        data class Group(val name: String) : Title
    }

    /** A snackbar. */
    sealed interface Notice {
        /** "Alex can notify you again". */
        data class Unmuted(val title: Title) : Notice

        /** The change could not be stored. */
        data object NotSaved : Notice
    }

    sealed interface Output {
        data object Back : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): MutedChatsComponent
    }
}
