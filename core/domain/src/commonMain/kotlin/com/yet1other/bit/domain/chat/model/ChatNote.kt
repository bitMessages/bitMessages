package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Instant

/**
 * What happened in the Live area, a group or a private chat. Not a message: it cannot be selected, quoted, searched or
 * reacted to.
 */
sealed interface ChatNote : ChatEntry {
    /** "Alex joined the area": the first announce of a peer who was out of the area. */
    data class Joined(override val key: MessageKey, override val at: Instant, val peer: Peer) : ChatNote

    /** "You left the area at 14:40": the in-area count fell to 0. */
    data class YouLeft(override val key: MessageKey, override val at: Instant) : ChatNote

    /** What happened to a group (ADR-061). [by] did it; null: you. */
    data class InGroup(override val key: MessageKey, override val at: Instant, val by: Peer?, val what: GroupEvent) :
        ChatNote

    /** A call of a private chat. Only this phone writes it, for itself (ADR-047). */
    data class Call(override val key: MessageKey, val call: PastCall) : ChatNote {
        override val at: Instant
            get() = call.at
    }
}
