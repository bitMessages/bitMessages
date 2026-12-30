package com.yet1other.bit.database.file

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.FileOf
import com.yet1other.bit.database.MAX_BOUND_IDS
import com.yet1other.bit.database.block.PeerBlocked
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.block.refuseBlocked
import com.yet1other.bit.database.message.MessageRows
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** The values of `file_message.state` (File.sq). */
object FileRowState {
    const val OFFERED = "OFFERED"
    const val WANTED = "WANTED"
    const val COMPLETE = "COMPLETE"
    const val CANCELLED = "CANCELLED"
    const val EXPIRED = "EXPIRED"
    const val BROKEN = "BROKEN"

    /** The user let the content go from this phone (ADR-063). It never comes back. */
    const val REMOVED = "REMOVED"
}

/**
 * One offer of a file. [event]: its id in the Outbox of its sender, which the ack names; each offer has a new one, the
 * message keeps its own. [fileKey] is for its chunks, [version] tells it from the offer before.
 */
class NewFile(
    val event: ByteArray,
    val name: String,
    val size: Long,
    val sha256: ByteArray,
    val fileKey: ByteArray,
    val chunkSize: Int,
    val version: Long,
    val expiresAtMs: Long,
)

/** Where the content is on the disk, and the key it is encrypted with there. */
class StoredAt(val name: String, val key: ByteArray)

/**
 * What a call did to a file. [file]: the row after it. [event]: tells the peer. [closed]: Outbox entries that ended
 * with the change; delivery must drop them.
 */
class FileChange(val file: FileOf, val event: QueuedFileEvent? = null, val closed: List<ByteArray> = emptyList())

/** A peer's event about a file. [nextChunk] of an accept, else 0. */
class PeerFileEvent(
    val eventId: ByteArray,
    val messageId: ByteArray,
    val sender: ByteArray,
    val offer: Long,
    val version: Long,
    val says: FileSays,
    val nextChunk: Long = 0,
)

/** What became of a peer's offer. */
sealed interface PeerOffer {
    /** A new message. */
    class Inserted(val file: FileOf) : PeerOffer

    /**
     * The message was here; this is a later offer of its file. [wasComing]: an earlier one had been asked for and was
     * not whole, and the user has not stopped it since.
     */
    class Again(val change: FileChange, val wasComing: Boolean) : PeerOffer

    /**
     * This offer or a later one is here, another content is whole here, or the message was deleted. Nothing changed.
     */
    data object Known : PeerOffer
}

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

/** [FileDao.offerAgain]: the new offer, and its payload. */
class NewOffer(val file: NewFile, val payload: ByteArray)

@Inject
internal class DefaultFileDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : FileDao {

    private val files
        get() = database.fileQueries

    private val outbox
        get() = database.outboxQueries

    private val rows = FileRows(database)
    private val chatRows = MessageRows(database)

    private suspend fun <T> transaction(block: suspend () -> T): T =
        withContext(dispatchers.io) { database.transactionWithResult { block() } }

    override fun left(): Flow<List<String>> =
        files.filesLeft().asFlow().mapToList(dispatchers.io).distinctUntilChanged()

    override suspend fun forgetLeft(names: List<String>) = transaction {
        names.chunked(MAX_BOUND_IDS).forEach { files.forgetLeft(it) }
    }

    override suspend fun storedNames(): Set<String> =
        withContext(dispatchers.io) { files.storedNames().awaitAsList().toSet() }

    override suspend fun file(messageId: ByteArray): FileOf? = withContext(dispatchers.io) { rows.of(messageId) }

    override suspend fun onTheirWay(): List<FileOf> = transaction {
        files.filesOnTheirWay().awaitAsList().mapNotNull { rows.of(it) }
    }

    override suspend fun offer(
        message: NewOutgoing,
        file: NewFile,
        stored: StoredAt,
        encode: (senderSeq: Long) -> ByteArray,
    ) = transaction {
        val seq = chatRows.insertOwn(message)
        insert(message.messageId, file, stored)
        outbox.insertEvent(file.event, message.recipient, FileRows.KIND_FILE_OFFER, message.expiresAtMs, encode(seq))
        chatRows.wrote(message)
    }

    private suspend fun insert(messageId: ByteArray, file: NewFile, stored: StoredAt?) {
        files.insertFile(
            message_id = messageId,
            name = file.name,
            size = file.size,
            sha256 = file.sha256,
            file_key = file.fileKey,
            chunk_size = file.chunkSize.toLong(),
            offer = file.version,
            offer_event = file.event.takeIf { stored != null },
            expires_at = file.expiresAtMs,
            stored_name = stored?.name,
            stored_key = stored?.key,
        )
    }

    private suspend fun offerAnew(messageId: ByteArray, file: NewFile, own: Boolean, name: String = file.name) =
        files.newOffer(
            name = name,
            size = file.size,
            sha256 = file.sha256,
            file_key = file.fileKey,
            chunk_size = file.chunkSize.toLong(),
            offer = file.version,
            offer_event = file.event.takeIf { own },
            expires_at = file.expiresAtMs,
            message_id = messageId,
        )

    override suspend fun waitingOffer(chatId: Long, messageId: ByteArray): ByteArray? = transaction {
        rows.of(messageId)?.takeIf { it.chat_id == chatId }?.offer_event?.takeIf { rows.isOpen(it) }
    }

    override suspend fun offerAgain(
        chatId: Long,
        messageId: ByteArray,
        status: (recipient: ByteArray) -> String,
        again: (FileOf) -> NewOffer?,
    ): FileChange? = transaction {
        val file = rows.of(messageId)?.takeIf { it.chat_id == chatId && it.sender == null } ?: return@transaction null
        val peer = file.peer_id?.takeUnless { database.isBlocked(it) } ?: return@transaction null
        if (file.state == FileRowState.REMOVED) return@transaction null
        val before = file.offer_event ?: return@transaction null
        if (file.state !in OVER && outbox.stateOf(before).awaitAsOneOrNull() != "EXPIRED") return@transaction null
        val new = again(file) ?: return@transaction null
        val closed = listOfNotNull(rows.close(file), before.takeIf { rows.closeEntry(it) })
        offerAnew(messageId, new.file, own = true)
        // Its content stays: the offer is of the same file.
        files.setFileState(
            FileRowState.OFFERED,
            withdrawn = 0,
            next_chunk = 0,
            stored_name = file.stored_name,
            stored_key = file.stored_key,
            kept_since = null,
            message_id = messageId,
        )
        outbox.offer(
            offer_event = new.file.event,
            expires_at = new.file.expiresAtMs,
            payload = new.payload,
            before = before,
        )
        database.messageQueries.offered(status(peer), messageId)
        changed(messageId, closed = closed)
    }

    override suspend fun offered(
        message: NewIncoming,
        file: NewFile,
        events: FileEventSource,
        sortKey: (previousMax: Long?) -> Long,
    ): PeerOffer = transaction {
        if (chatRows.incoming(message, sortKey, ack = file.event)) {
            insert(message.messageId, file, stored = null)
            return@transaction PeerOffer.Inserted(checkNotNull(rows.of(message.messageId)))
        }
        val known =
            rows.of(message.messageId)?.takeIf { it.isFrom(message.sender) && file.version > it.offer }
                ?: return@transaction PeerOffer.Known
        // Removed from this phone it counts as whole: the peer sent it, and nothing of it is asked for again.
        val whole = known.state == FileRowState.COMPLETE || known.state == FileRowState.REMOVED
        if (whole && (known.size != file.size || !known.sha256.contentEquals(file.sha256)))
            return@transaction PeerOffer.Known
        val closed = listOfNotNull(rows.close(known))
        offerAnew(message.messageId, file, own = false, name = if (whole) known.name else file.name)
        if (whole) {
            val said = rows.say(checkNotNull(rows.of(message.messageId)), FileSays.COMPLETE, events)
            return@transaction PeerOffer.Again(changed(message.messageId, said, closed), wasComing = false)
        }
        set(known, FileRowState.OFFERED, withdrawn = false, stored = null)
        PeerOffer.Again(changed(message.messageId, closed = closed), wasComing = known.wanted == 1L)
    }

    override suspend fun accept(
        chatId: Long,
        messageId: ByteArray,
        stored: StoredAt,
        room: Boolean,
        events: FileEventSource,
    ): FileChange? = transaction {
        val file =
            rows.of(messageId)?.takeIf { it.chat_id == chatId && it.sender != null && it.withdrawn == 0L }
                ?: return@transaction null
        if (file.peer_id?.let { database.isBlocked(it) } == true) return@transaction null
        if (file.state != FileRowState.OFFERED && file.state !in ASK_AGAIN) return@transaction null
        set(file, FileRowState.WANTED, withdrawn = false, stored)
        files.setWanted(wanted = 1, message_id = messageId)
        if (room) return@transaction changed(messageId, rows.say(file.from(0), FileSays.ACCEPT, events))
        // What this phone said before is acked or over; until it asks, this row names no event.
        val closed = listOfNotNull(rows.close(file))
        files.setFileEvent(version = file.event_version, event = null, message_id = messageId)
        changed(messageId, closed = closed)
    }

    override suspend fun ask(messageId: ByteArray, events: FileEventSource): FileChange? = transaction {
        val file =
            rows.of(messageId)?.takeIf { it.sender != null && it.state == FileRowState.WANTED }
                ?: return@transaction null
        if (file.peer_id?.let { database.isBlocked(it) } == true) return@transaction null
        changed(messageId, rows.say(file, FileSays.ACCEPT, events))
    }

    override suspend fun cancel(chatId: Long, messageId: ByteArray, events: FileEventSource): FileChange? =
        transaction {
            val file = rows.of(messageId)?.takeIf { it.chat_id == chatId } ?: return@transaction null
            val own = file.sender == null
            if (own) {
                // Also after the peer stopped it: it could ask again.
                if (file.withdrawn == 1L || file.state !in FileRows.STANDS) return@transaction null
                val said = rows.say(file, FileSays.CANCEL, events)
                set(file, FileRowState.CANCELLED, withdrawn = true, stored = file.stored())
                // An offer still under way is not sent any more; the peer may have it all the same.
                val closed = listOfNotNull(file.offer_event?.takeIf { rows.closeEntry(it) })
                if (closed.isNotEmpty()) database.messageQueries.setFailed(messageId)
                return@transaction changed(messageId, said, closed)
            }
            if (file.state != FileRowState.OFFERED && file.state != FileRowState.WANTED) return@transaction null
            val said =
                rows.say(file, if (file.state == FileRowState.WANTED) FileSays.CANCEL else FileSays.DECLINE, events)
            set(file, FileRowState.CANCELLED, withdrawn = false, stored = null)
            files.setWanted(wanted = 0, message_id = messageId)
            changed(messageId, said)
        }

    override suspend fun apply(event: PeerFileEvent, events: FileEventSource): FileChange? = transaction {
        database.refuseBlocked(event.sender)
        outbox.insertPendingAck(event.eventId, event.sender, events.nowMs)
        val file = rows.of(event.messageId) ?: return@transaction null
        val own = file.sender == null
        if (file.peer_id?.contentEquals(event.sender) != true || (!own && !file.isFrom(event.sender)))
            return@transaction null
        if (event.offer != file.offer || event.version <= file.peer_version) return@transaction null
        if (event.nextChunk !in 0..(file.size - 1) / file.chunk_size) return@transaction null
        val change = if (own) ofReceiver(file, event, events) else ofSender(file, event)
        if (change != null) files.setPeerVersion(version = event.version, message_id = event.messageId)
        change?.let { changed(event.messageId, it.event, it.closed) }
    }

    /** The peer about this phone's file. */
    private suspend fun ofReceiver(file: FileOf, event: PeerFileEvent, events: FileEventSource): FileChange? =
        when (event.says) {
            FileSays.ACCEPT ->
                when {
                    // By the state, not by the clock: one set ahead must not end an offer for the peer. Of a removed
                    // file there is nothing left to
                    // send; its offer is over too, and that it was removed is not said.
                    file.state == FileRowState.EXPIRED || file.state == FileRowState.REMOVED ->
                        FileChange(file, rows.say(file, FileSays.OVER, events))
                    // The cancel may have come before the offer it is about, and was nothing to the peer then.
                    file.withdrawn == 1L -> FileChange(file, rows.say(file, FileSays.CANCEL, events))
                    else -> {
                        set(
                            file,
                            FileRowState.WANTED,
                            withdrawn = false,
                            stored = file.stored(),
                            nextChunk = event.nextChunk,
                        )
                        FileChange(file)
                    }
                }
            FileSays.COMPLETE ->
                if (file.state == FileRowState.REMOVED) null
                else {
                    set(file, FileRowState.COMPLETE, withdrawn = false, stored = file.stored())
                    FileChange(file)
                }
            FileSays.DECLINE,
            FileSays.CANCEL,
            FileSays.OVER -> {
                // Whoever stopped or ended it before the peer did: it stays so.
                if (file.withdrawn == 1L || file.state == FileRowState.COMPLETE || file.state == FileRowState.REMOVED)
                    null
                else {
                    set(file, FileRowState.CANCELLED, withdrawn = false, stored = file.stored())
                    FileChange(file)
                }
            }
        }

    /** The peer about its own file: it can only stop it. */
    private suspend fun ofSender(file: FileOf, event: PeerFileEvent): FileChange? {
        if (event.says != FileSays.CANCEL && event.says != FileSays.OVER) return null
        if (file.state == FileRowState.COMPLETE || file.state == FileRowState.REMOVED) return null
        val closed = listOfNotNull(rows.close(file))
        set(
            file,
            if (event.says == FileSays.OVER) FileRowState.EXPIRED else FileRowState.CANCELLED,
            withdrawn = true,
            stored = null,
        )
        return FileChange(file, closed = closed)
    }

    override suspend fun arrived(messageId: ByteArray, offer: Long, storedName: String, nextChunk: Long) =
        withContext(dispatchers.io) {
            files.setNextChunk(next_chunk = nextChunk, message_id = messageId, offer = offer, stored_name = storedName)
            Unit
        }

    override suspend fun came(
        messageId: ByteArray,
        offer: Long,
        storedName: String,
        matches: Boolean,
        events: FileEventSource,
    ): FileChange? = transaction {
        val file =
            rows.of(messageId)?.takeIf { it.sender != null && it.state == FileRowState.WANTED }
                ?: return@transaction null
        if (file.offer != offer || file.stored_name != storedName) return@transaction null
        // A broken one ends for the sender too: it would wait for an answer.
        val said = rows.say(file, if (matches) FileSays.COMPLETE else FileSays.CANCEL, events)
        set(
            file,
            if (matches) FileRowState.COMPLETE else FileRowState.BROKEN,
            withdrawn = false,
            stored = file.stored().takeIf { matches },
            keptSince = events.nowMs.takeIf { matches },
        )
        changed(messageId, said)
    }

    override suspend fun end(nowMs: Long): List<FileChange> = transaction {
        files
            .endedOffers(nowMs)
            .awaitAsList()
            .mapNotNull { rows.of(it) }
            .map { file ->
                val closed = listOfNotNull(rows.close(file))
                val state = if (file.state == FileRowState.BROKEN) FileRowState.BROKEN else FileRowState.EXPIRED
                set(file, state, withdrawn = true, stored = file.stored().takeIf { file.sender == null })
                changed(file.message_id, closed = closed)
            }
    }

    private suspend fun set(
        file: FileOf,
        state: String,
        withdrawn: Boolean,
        stored: StoredAt?,
        nextChunk: Long = 0,
        keptSince: Long? = null,
    ) =
        files.setFileState(
            state = state,
            withdrawn = if (withdrawn) 1 else 0,
            next_chunk = nextChunk,
            stored_name = stored?.name,
            stored_key = stored?.key,
            kept_since = keptSince,
            message_id = file.message_id,
        )

    private suspend fun changed(
        messageId: ByteArray,
        event: QueuedFileEvent? = null,
        closed: List<ByteArray> = emptyList(),
    ) = FileChange(checkNotNull(rows.of(messageId)), event, closed + listOfNotNull(event?.replaced))

    private fun FileOf.isFrom(peer: ByteArray) =
        sender?.contentEquals(peer) == true && peer_id?.contentEquals(peer) == true

    private fun FileOf.stored(): StoredAt? = stored_name?.let { StoredAt(it, stored_key ?: return null) }

    private fun FileOf.from(chunk: Long) = copy(next_chunk = chunk)

    private companion object {
        /** Of the peer's file: the user may ask once more while the offer stands. */
        val ASK_AGAIN = setOf(FileRowState.CANCELLED, FileRowState.BROKEN)

        /** Of an own one: Send again may offer it. */
        val OVER = setOf(FileRowState.CANCELLED, FileRowState.EXPIRED, FileRowState.BROKEN)
    }
}
