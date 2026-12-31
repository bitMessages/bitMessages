package com.yet1other.bit.messaging.model

sealed interface DeleteMessagesResult {
    /** [deleted] messages were removed from this phone (ids already gone are not counted). */
    data class Committed(val deleted: Int) : DeleteMessagesResult

    /**
     * Delete for everyone named a message that is not this phone's own, messages of more than one chat, or some for a
     * blocked peer.
     */
    data object NotOwn : DeleteMessagesResult
}
