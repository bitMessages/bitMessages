package com.yet1other.bit.feature.tab.chats.page.archive.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent.Action as RowAction

internal interface ArchiveStore : Store<ArchiveStore.Intent, ArchiveStore.State, ArchiveStore.Label> {

    sealed interface Intent {
        /** A swipe (Unarchive) or a custom action on one row. */
        data class Act(val id: ChatId, val action: RowAction) : Intent
    }

    /** [chats]: the archived chats only. [loaded]: they are the archive's, not the empty start. */
    data class State(
        val chats: List<ChatSummary> = emptyList(),
        val loaded: Boolean = false,
        /** Chats whose peer is typing now. */
        val typing: Set<ChatId> = emptySet(),
        /** What was not sent, of every chat. */
        val drafts: Map<ChatId, ChatDraft> = emptyMap(),
    )

    sealed interface Label {
        /** The phone could not store the change; the rows still show what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object ObserveChats : Action

        data object ObserveTyping : Action

        data object ObserveDrafts : Action
    }

    sealed interface Msg {
        data class ChatsLoaded(val chats: List<ChatSummary>) : Msg

        data class TypingChanged(val typing: Set<ChatId>) : Msg

        data class DraftsChanged(val drafts: Map<ChatId, ChatDraft>) : Msg
    }
}
