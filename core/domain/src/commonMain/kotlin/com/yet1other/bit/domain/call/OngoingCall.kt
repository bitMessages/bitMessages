package com.yet1other.bit.domain.call

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId

/** A call of any kind that the user is in, or starts. One that only rings here is none. */
data class OngoingCall(
    val with: With,
    /** When they began to talk, of the monotonic clock; null: not yet. */
    val sinceMs: Long?,
    val muted: Boolean,
    /** It ends for the others too when this phone leaves. */
    val isHost: Boolean = false,
) {
    sealed interface With {
        data class Person(val peer: PeerId) : With

        data class Group(val chat: ChatId) : With

        /** Everybody nearby: nobody has to be there. */
        data object Live : With
    }
}
