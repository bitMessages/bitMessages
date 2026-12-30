package com.yet1other.bit.feature.tab.settings.page.data.storage

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.ChatTitle
import kotlinx.coroutines.flow.Flow

/**
 * Storage (Storage7 board, ADR-063): what takes space on this phone, the kinds to clear and the largest chats. Only
 * what nobody needs any more can go, and the messages stay. Clear asks first.
 */
interface StorageComponent {
    val model: Value<Model>

    val notices: Flow<Notice>

    val dialogSlot: Value<ChildSlot<*, Dialog>>

    /** Ticks a kind, or takes the tick away. */
    fun onKindClicked(kind: StoredKind)

    /** Asks before anything goes. */
    fun onClearClicked()

    /** In the question. */
    fun onClearConfirmed()

    fun onDialogDismissed()

    fun onChatClicked(chat: ChatId)

    fun onBackClicked()

    /** [usage]: null until it is read. [unreadable]: the phone could not say. */
    data class Model(val usage: Usage?, val unreadable: Boolean, val clearing: Boolean)

    /**
     * [other]: texts and keys. [free]: null when the phone does not say. [low]: nothing new comes until more is free.
     */
    data class Usage(
        val total: Long,
        val free: Long?,
        val low: Boolean,
        val kinds: List<Kind>,
        val other: Long,
        /** What goes with the kinds that are ticked. */
        val clearable: Long,
        /** Each comes when its name is read, a little after the sizes. */
        val chats: List<LargeChat>,
    ) {
        /** There is something to tick. */
        val canClear: Boolean
            get() = kinds.any { it.clearable > 0 }
    }

    /** [clearable] of [bytes] can go now; a kind with nothing that can has no tick. */
    data class Kind(val kind: StoredKind, val bytes: Long, val clearable: Long, val ticked: Boolean)

    data class LargeChat(
        val chat: ChatId,
        val title: ChatTitle,
        val avatar: Avatar?,
        val bytes: Long,
        val photos: Int,
        val voice: Int,
        val files: Int,
    )

    sealed interface Dialog {
        /** "Clear 41.4 MB?" */
        data class Clear(val bytes: Long, val kinds: Set<StoredKind>) : Dialog {
            val savedToo: Boolean
                get() = StoredKind.Saved in kinds
        }
    }

    /** A snackbar. */
    sealed interface Notice {
        /** All that was asked for went. */
        data class Cleared(val bytes: Long) : Notice

        /** [bytes] went, and the phone refused the rest. */
        data class Partly(val bytes: Long) : Notice

        /** The phone refused, and nothing went. */
        data object NotCleared : Notice

        /** It was gone already, for example by a period. */
        data object NothingLeft : Notice
    }

    sealed interface Output {
        data object Back : Output

        data class OpenChat(val chat: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): StorageComponent
    }
}
