package com.yet1other.bit.domain.peer.model

import com.yet1other.bit.domain.chat.model.ChatId

data class Person(
    val peer: Peer,
    /** Their private chat. */
    val chat: ChatId,
    /**
     * A session over a link that works now (ADR-029), as `ChatHeader.nearby`. Else [Peer.lastSeen] says when it was.
     */
    val nearby: Boolean,
)
