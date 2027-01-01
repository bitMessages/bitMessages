package com.yet1other.bit.feature.call.bar

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * The bar over a chat where a call goes on without this phone. A tap on it is for the chat, which starts calls: it
 * joins then.
 */
interface CallBarComponent {
    /** Null: no such call, or the user is in it. */
    val model: Value<Model>

    data class Model(val call: CallAround? = null)

    sealed interface CallAround

    /** Somebody speaks in Live, and the user does not listen. */
    data class LiveCall(val speaker: PeerName) : CallAround

    data class GroupCall(
        /** Without [host]. */
        val others: List<PeerName>,
        val host: PeerName,
        val seconds: Int,
        val isFull: Boolean,
    ) : CallAround {
        val count: Int
            get() = others.size + 1
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, chat: ChatId): CallBarComponent
    }
}
