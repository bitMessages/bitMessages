package com.yet1other.bit.database.file

import com.yet1other.bit.database.FileOf
import com.yet1other.bit.database.block.PeerBlocked
import com.yet1other.bit.database.file.model.FileChange
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.NewOffer
import com.yet1other.bit.database.file.model.PeerFileEvent
import com.yet1other.bit.database.file.model.PeerOffer
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import kotlinx.coroutines.flow.Flow

/**
 * The files of the chats: their rows (File.sq). The content is on disk, and a row names it. Every change is one
 * transaction with what it queues. [offer], [offered] and [apply] throw [PeerBlocked] for a blocked peer and change
 * nothing; the others tell it nothing.
 */
interface FileDao {
    /** The stored files that no row names any more, to be deleted from the disk; emits again after every change. */
    fun left(): Flow<List<String>>

    /** They are gone from the disk. */
    suspend fun forgetLeft(names: List<String>)

    /** Every stored file with a row, of the private chats and of Saved. */
    suspend fun storedNames(): Set<String>

    suspend fun file(messageId: ByteArray): FileOf?

    /** The files that were asked for and are not whole, of both sides. */
    suspend fun onTheirWay(): List<FileOf>

    /** This phone's file, whole at [stored], with the message and the Outbox entry of its offer. */
    suspend fun offer(message: NewOutgoing, file: NewFile, stored: StoredAt, encode: (senderSeq: Long) -> ByteArray)

    /**
     * The Outbox entry of the present offer of the own file [messageId], while the peer has not acked it and its time
     * is not over.
     */
    suspend fun waitingOffer(chatId: Long, messageId: ByteArray): ByteArray?

    /**
     * The own file [messageId] of [chatId] once more, as [again] makes it of the row: only when its offer is over or
     * was never delivered. Null when there is no such file, the offer still stands or [again] gives none.
     */
    suspend fun offerAgain(
        chatId: Long,
        messageId: ByteArray,
        status: (recipient: ByteArray) -> String,
        again: (FileOf) -> NewOffer?,
    ): FileChange?

    /**
     * A peer's offer, with its ack owed. A file that is whole here, or was and is removed, never changes: a later offer
     * of the same content is answered with [events], under the name the file has, and one of another content is as good
     * as [PeerOffer.Known].
     */
    suspend fun offered(
        message: NewIncoming,
        file: NewFile,
        events: FileEventSource,
        sortKey: (previousMax: Long?) -> Long,
    ): PeerOffer

    /**
     * The user asks for the peer's file. With no [room] the peer is not asked yet: [ask] does it later. Null when it
     * cannot be asked for (any more). That goes by the row alone, as what the screen offers does: [end] says when the
     * time is over.
     */
    suspend fun accept(
        chatId: Long,
        messageId: ByteArray,
        stored: StoredAt,
        room: Boolean,
        events: FileEventSource,
    ): FileChange?

    /** Asks the peer for the rest of a file on its way. Null when it is not on its way to this phone. */
    suspend fun ask(messageId: ByteArray, events: FileEventSource): FileChange?

    /** The user stops the file, whoever sends it. Null when there is nothing to stop. */
    suspend fun cancel(chatId: Long, messageId: ByteArray, events: FileEventSource): FileChange?

    /**
     * What the peer says, with the ack it is owed. Null when it changes nothing: an old one, another offer, or not that
     * peer's to say.
     */
    suspend fun apply(event: PeerFileEvent, events: FileEventSource): FileChange?

    /**
     * The chunks before [nextChunk] are at the receiver, of the try with [offer] and [storedName]; nothing for an
     * earlier one.
     */
    suspend fun arrived(messageId: ByteArray, offer: Long, storedName: String, nextChunk: Long)

    /**
     * All of the peer's file came, in the try with [offer] and [storedName]. [matches]: it is what was offered; else it
     * is [FileRowState.BROKEN] and its content goes. Null, and nothing changes, for an earlier try.
     */
    suspend fun came(
        messageId: ByteArray,
        offer: Long,
        storedName: String,
        matches: Boolean,
        events: FileEventSource,
    ): FileChange?

    /**
     * The offers whose time is over at [nowMs], of both sides: nobody can ask for them, and what came of them goes. A
     * broken file stays [FileRowState.BROKEN].
     */
    suspend fun end(nowMs: Long): List<FileChange>
}
