package com.yet1other.bit.database.file

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.FileOf
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.file.model.FileSays
import com.yet1other.bit.database.file.model.QueuedFileEvent
import com.yet1other.bit.database.message.model.EventEntry

/** The changes of file_message that more than one DAO makes. Each function runs inside a transaction. */
internal class FileRows(private val database: AppDatabase) {
    private val files = database.fileQueries
    private val outbox = database.outboxQueries

    suspend fun of(messageId: ByteArray): FileOf? = files.fileOf(messageId).awaitAsOneOrNull()

    /**
     * [file]'s event takes the place of the one before it. Null when there is nobody to tell: no peer, or a blocked
     * one.
     */
    suspend fun say(file: FileOf, says: FileSays, source: FileEventSource): QueuedFileEvent? {
        val peer = file.peer_id?.takeUnless { database.isBlocked(it) } ?: return null
        val replaced = close(file)
        val event = source.newId()
        val version = maxOf(source.nowMs, file.event_version + 1)
        outbox.insertEvent(event, peer, KIND_FILE_EVENT, source.expiresAtMs, source.encode(event, file, version, says))
        files.setFileEvent(version = version, event = event, message_id = file.message_id)
        return QueuedFileEvent(EventEntry(event, peer), replaced)
    }

    /** Ends the entry of this phone's last event if the peer has not acked it; returns it then. */
    suspend fun close(file: FileOf): ByteArray? = file.event_id?.takeIf { closeEntry(it) }

    suspend fun isOpen(id: ByteArray): Boolean = outbox.stateOf(id).awaitAsOneOrNull() in OPEN

    suspend fun closeEntry(id: ByteArray): Boolean = isOpen(id).also { if (it) outbox.markDone(id) }

    /**
     * Before the row goes from this phone only: the peer must not wait for what cannot come, or go on sending. Null
     * when nobody waits.
     */
    suspend fun endWithItsRow(messageId: ByteArray, source: FileEventSource): QueuedFileEvent? {
        val file = of(messageId) ?: return null
        val own = file.sender == null
        val waiting = if (own) file.withdrawn == 0L && file.state in STANDS else file.state == FileRowState.WANTED
        if (!waiting) return null
        val said = say(file, if (own) FileSays.OVER else FileSays.CANCEL, source) ?: return null
        // The delete closes what the row names, and this one is to go.
        files.setFileEvent(version = file.event_version, event = null, message_id = messageId)
        return said
    }

    internal companion object {
        const val KIND_FILE_OFFER = "FILE_OFFER"
        const val KIND_FILE_EVENT = "FILE_EVENT"
        /** An own offer that the peer may still say yes to. */
        val STANDS = setOf(FileRowState.OFFERED, FileRowState.WANTED, FileRowState.CANCELLED)
        private val OPEN = setOf("PENDING", "IN_FLIGHT")
    }
}
