package com.yet1other.bit.database.file

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.FileOf
import com.yet1other.bit.database.MAX_BOUND_IDS
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.block.refuseBlocked
import com.yet1other.bit.database.file.model.FileChange
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.file.model.FileSays
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.NewOffer
import com.yet1other.bit.database.file.model.PeerFileEvent
import com.yet1other.bit.database.file.model.PeerOffer
import com.yet1other.bit.database.file.model.QueuedFileEvent
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.message.MessageRows
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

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
