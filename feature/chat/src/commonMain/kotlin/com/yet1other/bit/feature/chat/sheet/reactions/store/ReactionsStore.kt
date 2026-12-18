package com.yet1other.bit.feature.chat.sheet.reactions.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.ChatMessage

/** One message's reactions, followed as they change, with the peer's code and nickname and your identity colour. */
internal interface ReactionsStore : Store<Nothing, ReactionsStore.State, Nothing> {

    /**
     * [message]: null until the first list arrives, and if the message is not in the chat. [peerCode]: empty until the
     * header arrives. [peerNickname]: null until the peer's announce was heard. [myNickname] and [myColorIndex]: null
     * until the identity is Ready.
     */
    data class State(
        val message: ChatMessage? = null,
        val peerCode: String = "",
        val peerNickname: String? = null,
        val myNickname: String? = null,
        val myColorIndex: Int? = null,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class MessageLoaded(val message: ChatMessage?) : Msg
        data class PeerLoaded(val code: String, val nickname: String?) : Msg
        data class IdentityLoaded(val nickname: String, val colorIndex: Int) : Msg
    }
}
