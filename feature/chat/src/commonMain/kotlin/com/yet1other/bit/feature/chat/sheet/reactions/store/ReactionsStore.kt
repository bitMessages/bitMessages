package com.yet1other.bit.feature.chat.sheet.reactions.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.peer.model.Peer

/** One message's reactions, followed as they change, with the peer and your identity for the rows. */
internal interface ReactionsStore : Store<Nothing, ReactionsStore.State, Nothing> {

    /**
     * [message]: null until the first list arrives, and if the message is not in the chat. [peerCode]: empty until the
     * header arrives; [peer]: null while nothing more is known. [me]: null until the identity is Ready.
     */
    data class State(
        val message: ChatMessage? = null,
        val peerCode: String = "",
        val peer: Peer? = null,
        val me: MyIdentity? = null,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class MessageLoaded(val message: ChatMessage?) : Msg

        data class PeerLoaded(val code: String, val peer: Peer?) : Msg

        data class IdentityLoaded(val me: MyIdentity) : Msg
    }
}
