package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.chat.model.ChatId
import kotlinx.coroutines.flow.Flow

/** The People tab (C6). */
interface PeopleRepository {
    /**
     * Everybody this phone had a session with and whose private chat is there, in no order; now and after every change.
     * Somebody heard only in the Live area is not here. A chat the user deleted takes its person along, until the next
     * session makes the chat again.
     */
    val people: Flow<List<Person>>
}

data class Person(
    val peer: Peer,
    /** Their private chat. */
    val chat: ChatId,
    /**
     * A session over a link that works now (ADR-029), as `ChatHeader.nearby`. Else [Peer.lastSeen] says when it was.
     */
    val nearby: Boolean,
)
