package com.yet1other.bit.database.message.model

sealed interface OwnReactionsResult {
    /**
     * Stored with a new Outbox entry for [recipient]. [replaced]: the earlier set's event, if it was still unacked; its
     * Outbox entry is now DONE and must not be sent (the new set supersedes it).
     */
    class Committed(val recipient: ByteArray, val version: Long, val replaced: ByteArray?) : OwnReactionsResult

    /** The set is the one already stored: nothing written. */
    data object Unchanged : OwnReactionsResult

    /** The message is not in a private chat on this phone. */
    data object NoSuchMessage : OwnReactionsResult
}
