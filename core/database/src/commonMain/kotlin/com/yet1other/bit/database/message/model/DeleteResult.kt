package com.yet1other.bit.database.message.model

sealed interface DeleteResult {
    /**
     * [deleted] message rows were removed. [cancelled]: Outbox entries closed by the delete (the messages' own entries
     * and this phone's reaction events on them) that were still open; delivery must drop them. [events]: the DELETE
     * events queued for [recipient], none when nothing had left this phone. [removed]: the messages a peer's DELETE
     * took away.
     */
    class Committed(
        val deleted: Int,
        val cancelled: List<ByteArray>,
        val recipient: ByteArray? = null,
        val events: List<ByteArray> = emptyList(),
        val fileEvents: List<EventEntry> = emptyList(),
        val removed: List<ByteArray> = emptyList(),
    ) : DeleteResult

    /**
     * Delete for everyone named a message that is not this phone's own, messages of more than one chat, or some for a
     * blocked peer.
     */
    data object NotOwn : DeleteResult
}
