package com.yet1other.bit.feature.tab.chats.page.archive

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import kotlinx.coroutines.flow.Flow

/**
 * The Archived page over Home: a back button, the title "Archived", the note "A chat comes back to Chats when a new
 * message arrives. Muted chats stay here." and the archived rows (drawn like Home rows).
 *
 * Home opens it from the Archived row ([ChatsComponent.Model.archived]). The Default offers Unarchive and Mute; Delete
 * chat comes later. [PreviewArchiveComponent] draws the design.
 */
interface ArchiveComponent {
    val model: Value<Model>

    /** A change the phone could not store; [model] shows the stored one again. */
    val notSaved: Flow<Unit>

    fun onChatClicked(id: ChatId)

    /** Swipe right (Unarchive) or a custom action; [Model.actions] lists what is available. */
    fun onChatAction(id: ChatId, action: Action)

    fun onBackClicked()

    data class Model(
        val rows: List<ChatsComponent.Row>,
        val actions: Set<Action>,
        /** The list is loaded and holds no chat. */
        val empty: Boolean = rows.isEmpty(),
    )

    enum class Action {
        Unarchive,
        Mute,
        Delete,
    }

    sealed interface Output {
        data object Back : Output

        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): ArchiveComponent
    }
}
