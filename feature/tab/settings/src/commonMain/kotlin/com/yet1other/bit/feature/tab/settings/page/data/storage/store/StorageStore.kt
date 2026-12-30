package com.yet1other.bit.feature.tab.settings.page.data.storage.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredKind

internal interface StorageStore : Store<StorageStore.Intent, StorageStore.State, StorageStore.Label> {

    sealed interface Intent {
        data class Tick(val kind: StoredKind) : Intent

        data class Clear(val kinds: Set<StoredKind>) : Intent
    }

    data class State(
        val usage: StorageUsage? = null,
        val unreadable: Boolean = false,
        /** Of the largest chats, once they are read; one that was deleted is missing. */
        val chats: Map<ChatId, ChatHeader> = emptyMap(),
        val ticked: Set<StoredKind> = TICKED,
        val clearing: Boolean = false,
    ) {
        /** The ticked kinds of which something can go. */
        val toClear: Map<StoredKind, Long>
            get() =
                usage
                    ?.kinds
                    .orEmpty()
                    .filter { (kind, amount) -> kind in ticked && amount.clearable > 0 }
                    .mapValues { it.value.clearable }
    }

    sealed interface Label {
        data class Cleared(val content: ClearedContent) : Label
    }

    sealed interface Action {
        data object Read : Action
    }

    sealed interface Msg {
        data class Read(val usage: StorageUsage) : Msg

        data class ChatRead(val chat: ChatId, val header: ChatHeader?) : Msg

        data object NotRead : Msg

        data class Ticked(val kinds: Set<StoredKind>) : Msg

        data class Clearing(val on: Boolean) : Msg
    }

    companion object {
        /** Saved messages are never chosen for the person (ADR-063 §1). */
        val TICKED: Set<StoredKind> = StoredKind.entries.toSet() - StoredKind.Saved
    }
}
