package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.Person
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
