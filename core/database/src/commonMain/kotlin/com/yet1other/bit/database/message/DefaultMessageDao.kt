package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.EventToSend
import com.yet1other.bit.database.MediaOf
import com.yet1other.bit.database.MessageDetails
import com.yet1other.bit.database.MessageForDelete
import com.yet1other.bit.database.OpenEntries
import com.yet1other.bit.database.OutboxItems
import com.yet1other.bit.database.OutgoingForSend
import com.yet1other.bit.database.OwnMessage
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.block.refuseBlocked
import com.yet1other.bit.database.file.FileRows
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.EventEntry
import com.yet1other.bit.database.message.model.MediaState
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.OwnDelete
import com.yet1other.bit.database.message.model.OwnEdit
import com.yet1other.bit.database.message.model.OwnEditResult
import com.yet1other.bit.database.message.model.OwnReactions
import com.yet1other.bit.database.message.model.OwnReactionsResult
import com.yet1other.bit.database.message.model.PartResult
import com.yet1other.bit.database.message.model.PeerDelete
import com.yet1other.bit.database.message.model.PeerEdit
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.database.message.model.PeerReactions
import com.yet1other.bit.database.message.model.PeerReactionsResult
import com.yet1other.bit.database.message.model.PeerReadResult
import com.yet1other.bit.database.message.model.SentAgain
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** This phone's reactor value in the reaction tables. */
private val OWN = ByteArray(0)

@Inject
internal class DefaultMessageDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : MessageDao {

    private val messages
        get() = database.messageQueries

    private val outbox
        get() = database.outboxQueries

    private val reactions
        get() = database.reactionQueries

    private val deleted
        get() = database.deletedMessageQueries

    private val chats
        get() = database.chatQueries

    private val mediaRows
        get() = database.mediaQueries

    private val chatRows = MessageRows(database)
    private val fileRows = FileRows(database)

    override suspend fun insertOutgoing(message: NewOutgoing): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val seq = chatRows.insertOwn(message)
                outbox.insert(message.messageId, message.recipient, message.expiresAtMs)
                chatRows.wrote(message)
                seq
            }
        }

    override suspend fun insertIncoming(message: NewIncoming, sortKey: (previousMax: Long?) -> Long): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult { chatRows.incoming(message, sortKey) }
        }

    override suspend fun insertOutgoingMedia(
        message: NewOutgoing,
        media: NewMedia,
        parts: List<NewPart>,
        encodeMessage: (senderSeq: Long) -> ByteArray,
        encodePart: (NewPart) -> ByteArray,
    ): Long =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val seq = chatRows.insertOwn(message)
                insertMedia(message.messageId, media, MediaState.COMPLETE)
                outbox.insertEvent(
                    message.messageId,
                    message.recipient,
                    KIND_MEDIA_MESSAGE,
                    message.expiresAtMs,
                    encodeMessage(seq),
                )
                insertOwnParts(message, parts, KIND_MEDIA_PART, encodePart)
                chatRows.wrote(message)
                seq
            }
        }

    override suspend fun insertOutgoingPhotos(
        photos: List<NewOwnPhoto>,
        encodePart: (message: NewOutgoing, NewPart) -> ByteArray,
    ) =
        withContext(dispatchers.io) {
            database.transaction {
                for (photo in photos) {
                    val message = photo.message
                    chatRows.insertOwn(message)
                    insertMedia(message.messageId, photo.media, MediaState.COMPLETE)
                    outbox.insertEvent(
                        message.messageId,
                        message.recipient,
                        KIND_PHOTO_MESSAGE,
                        message.expiresAtMs,
                        payload = null,
                    )
                }
                for (photo in photos) insertOwnParts(photo.message, photo.parts, KIND_PHOTO_PART) {
                    encodePart(photo.message, it)
                }
                photos.lastOrNull()?.let { chatRows.wrote(it.message) }
            }
        }

    private suspend fun insertOwnParts(
        message: NewOutgoing,
        parts: List<NewPart>,
        kind: String,
        encodePart: (NewPart) -> ByteArray,
    ) {
        for (part in parts) {
            mediaRows.insertPart(message.messageId, part.index.toLong(), part.partId, part.data)
            outbox.insertEvent(part.partId, message.recipient, kind, message.expiresAtMs, encodePart(part))
        }
    }

    override suspend fun insertIncomingMedia(
        message: NewIncoming,
        media: NewMedia,
        sortKey: (previousMax: Long?) -> Long,
    ): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                chatRows.incoming(message, sortKey).also { inserted ->
                    if (inserted) insertMedia(message.messageId, media, MediaState.RECEIVING) else waitAnew(message)
                }
            }
        }

    private suspend fun waitAnew(message: NewIncoming) {
        val row = mediaRows.mediaOf(message.messageId).awaitAsOneOrNull() ?: return
        if (!row.isFrom(message.sender) || row.state in HAD) return
        mediaRows.setState(MediaState.RECEIVING, message.messageId)
        messages.setReceivedAt(message.receivedAtMs, message.messageId, message.sender)
    }

    private fun MediaOf.isFrom(peer: ByteArray) =
        sender?.contentEquals(peer) == true && peer_id?.contentEquals(peer) == true

    override suspend fun applyPeerPart(
        part: PeerPart,
        sha256: (ByteArray) -> ByteArray,
        isPhoto: (content: ByteArray, width: Int, height: Int) -> Boolean,
        staleUpToMs: Long,
        hasRoom: () -> Boolean,
    ): PartResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.refuseBlocked(part.sender)
                storePart(part, sha256, isPhoto, staleUpToMs, hasRoom).also {
                    if (it.acked) outbox.insertPendingAck(part.partId, part.sender, part.receivedAtMs)
                }
            }
        }

    private suspend fun storePart(
        part: PeerPart,
        sha256: (ByteArray) -> ByteArray,
        isPhoto: (content: ByteArray, width: Int, height: Int) -> Boolean,
        staleUpToMs: Long,
        hasRoom: () -> Boolean,
    ): PartResult {
        val media = mediaRows
        val row =
            media.mediaOf(part.messageId).awaitAsOneOrNull()
                ?: return when {
                    // Deleted here or by its sender: acked so the sender stops.
                    deleted.countTombstones(part.messageId, part.sender).awaitAsOne() > 0 -> PartResult.Ignored
                    messages.countById(part.messageId).awaitAsOne() > 0 -> PartResult.Refused
                    else -> PartResult.NoMessage
                }
        if (!row.isFrom(part.sender) || part.index >= row.parts) return PartResult.Refused
        if (row.state in HAD) return PartResult.Ignored
        if (row.state == MediaState.BROKEN) return PartResult.Late
        if ((row.received_at ?: Long.MAX_VALUE) <= staleUpToMs) {
            breakForTime(part.messageId, part.sender)
            return PartResult.Late
        }
        if (row.width != null && !hasRoom()) {
            // A copy is acked also now: it takes no room, and its sender would send it on and on.
            return if (media.hasPart(part.messageId, part.index.toLong()).awaitAsOne() > 0) PartResult.Ignored
            else PartResult.NoSpace
        }
        val before = media.partCount(part.messageId).awaitAsOne()
        media.insertPart(part.messageId, part.index.toLong(), part.partId, part.data)
        val after = media.partCount(part.messageId).awaitAsOne()
        if (after == before) return PartResult.Ignored
        if (after < row.parts) return PartResult.Stored
        val content = media.partsOf(part.messageId).awaitAsList().fold(ByteArray(0)) { all, it -> all + it.data_ }
        val width = row.width
        val height = row.height
        val whole =
            content.size.toLong() == row.size &&
                sha256(content).contentEquals(row.sha256) &&
                (width == null || height == null || isPhoto(content, width.toInt(), height.toInt()))
        if (whole) {
            media.setWhole(part.receivedAtMs, part.messageId)
            return PartResult.Complete
        }
        breakMedia(part.messageId)
        return PartResult.Broken
    }

    override suspend fun expirePeerMedia(receivedUpToMs: Long): Int =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val stale = mediaRows.staleReceiving(receivedUpToMs).awaitAsList()
                stale.forEach { breakForTime(it.message_id, it.sender) }
                stale.size
            }
        }

    /**
     * The ack of the message goes too: it would take the first message of the next try, which opens the note, out of
     * the sender's Outbox.
     */
    private suspend fun breakForTime(messageId: ByteArray, sender: ByteArray) {
        breakMedia(messageId)
        outbox.deletePendingAck(messageId, sender)
    }

    private suspend fun breakMedia(messageId: ByteArray) {
        mediaRows.deletePartAcks(messageId)
        mediaRows.deleteParts(messageId)
        mediaRows.setState(MediaState.BROKEN, messageId)
    }

    override suspend fun expireOwn(nowMs: Long): List<ByteArray> =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val messageIds =
                    outbox.expiredTexts(nowMs).awaitAsList() + mediaRows.expiredOwnMedia(nowMs).awaitAsList()
                messageIds.flatMap { message ->
                    val open = mediaRows.openEntriesOf(message).awaitAsList()
                    open.forEach { outbox.markExpired(it) }
                    messages.setFailed(message)
                    open
                }
            }
        }

    override fun outboxItems(): Flow<List<OutboxItems>> = outbox.outboxItems().asFlow().mapToList(dispatchers.io)

    override suspend fun sendAgain(
        chatId: Long,
        messageId: ByteArray,
        expiresAtMs: Long,
        allowed: (sentAtMs: Long) -> Boolean,
        status: (recipient: ByteArray) -> String,
        encodeMessage: (OwnMessage, MediaOf) -> ByteArray,
        encodePart: (NewPart) -> ByteArray,
    ): SentAgain =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val message =
                    messages.ownMessage(messageId, chatId).awaitAsOneOrNull()
                        ?: return@transactionWithResult SentAgain.NotInOutbox
                val recipient = message.peer_id ?: return@transactionWithResult SentAgain.NotInOutbox
                if (database.isBlocked(recipient)) return@transactionWithResult SentAgain.NotInOutbox
                if (message.status == MessageStatus.DELIVERED || message.status == MessageStatus.READ)
                    return@transactionWithResult SentAgain.NotInOutbox
                val failed = message.status == MessageStatus.FAILED
                if (failed && !allowed(message.sent_at)) return@transactionWithResult SentAgain.TooOld
                val left = outbox.entriesOf(messageId).awaitAsList().filter { failed || it.state in OPEN }
                if (left.isEmpty()) return@transactionWithResult SentAgain.NotInOutbox
                if (failed) {
                    for (entry in left) {
                        val payload =
                            when (entry.kind) {
                                KIND_MEDIA_MESSAGE -> encodeMessage(message, mediaRows.mediaOf(messageId).awaitAsOne())
                                KIND_MEDIA_PART,
                                KIND_PHOTO_PART ->
                                    mediaRows.partData(messageId, entry.message_id).awaitAsOne().let {
                                        encodePart(NewPart(it.part_index.toInt(), entry.message_id, it.data_))
                                    }
                                else -> null
                            }
                        outbox.reopen(expiresAtMs, payload, entry.message_id)
                    }
                    messages.queuedAgain(status(recipient), messageId)
                }
                SentAgain.Waits(recipient, left.map { it.message_id })
            }
        }

    override suspend fun media(messageId: ByteArray): MediaOf? =
        withContext(dispatchers.io) {
            mediaRows.mediaOf(messageId).awaitAsOneOrNull()
        }

    override suspend fun mediaContent(messageId: ByteArray): ByteArray? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                if (mediaRows.mediaOf(messageId).awaitAsOneOrNull()?.state != MediaState.COMPLETE)
                    return@transactionWithResult null
                mediaRows.partsOf(messageId).awaitAsList().fold(ByteArray(0)) { all, it -> all + it.data_ }
            }
        }

    override suspend fun mediaArrived(messageId: ByteArray): ByteArray? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val state = mediaRows.mediaOf(messageId).awaitAsOneOrNull()?.state
                if (state == null || state == MediaState.BROKEN) return@transactionWithResult null
                val parts = mediaRows.partsOf(messageId).awaitAsList()
                val run =
                    parts.withIndex().takeWhile { (i, part) -> part.part_index == i.toLong() }.map { it.value.data_ }
                if (run.isEmpty()) null else run.fold(ByteArray(0)) { all, data -> all + data }
            }
        }

    private suspend fun insertMedia(messageId: ByteArray, media: NewMedia, state: String) {
        mediaRows.insertMedia(
            message_id = messageId,
            mime = media.mime,
            size = media.size.toLong(),
            parts = media.parts.toLong(),
            sha256 = media.sha256,
            codec = media.codec?.toLong(),
            duration_ms = media.durationMs,
            waveform = media.waveform,
            state = state,
        )
        media.photo?.let { photo ->
            mediaRows.insertPhoto(
                message_id = messageId,
                width = photo.width.toLong(),
                height = photo.height.toLong(),
                blurhash = photo.blurhash,
                album_id = photo.album?.albumId,
                album_index = photo.album?.index?.toLong(),
                album_count = photo.album?.count?.toLong(),
            )
        }
    }

    override suspend fun receivedAt(sender: ByteArray, messageId: ByteArray): Long? =
        withContext(dispatchers.io) {
            messages.receivedAtOf(messageId, sender).awaitAsOneOrNull()?.received_at
        }

    override suspend fun details(chatId: Long, messageId: ByteArray): MessageDetails? =
        withContext(dispatchers.io) {
            messages.messageDetails(messageId, chatId).awaitAsOneOrNull()
        }

    override suspend fun outgoingForSend(messageId: ByteArray, takes: (photo: Boolean) -> Boolean): OutgoingForSend? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                messages.outgoingForSend(messageId).awaitAsOneOrNull()?.also {
                    if (takes(it.kind == KIND_PHOTO_MESSAGE) && it.attempts == 0L) outbox.markTried(messageId)
                }
            }
        }

    override suspend fun openOutbox(): List<OpenEntries> =
        withContext(dispatchers.io) {
            outbox.openEntries().awaitAsList()
        }

    override suspend fun markPending(messageId: ByteArray, status: String) =
        withContext(dispatchers.io) {
            database.transaction {
                outbox.markPending(messageId)
                messages.setStatus(status, messageOf(messageId))
            }
        }

    override suspend fun markInFlight(messageId: ByteArray) =
        withContext(dispatchers.io) {
            database.transaction {
                outbox.markInFlight(messageId)
                messages.setStatus(MessageStatus.SENDING, messageOf(messageId))
            }
        }

    override suspend fun markSent(messageId: ByteArray) =
        withContext(dispatchers.io) {
            database.transaction { messages.setStatus(MessageStatus.SENT, messageOf(messageId)) }
        }

    /** The message whose status the Outbox entry [id] sets: an offer of a file has an id of its own. */
    private suspend fun messageOf(id: ByteArray): ByteArray =
        database.fileQueries.messageOfOffer(id).awaitAsOneOrNull() ?: id

    override suspend fun markDelivered(messageId: ByteArray, atMs: Long): EventEntry? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                outbox.markDone(messageId)
                messages.messageOfEdit(messageId).awaitAsOneOrNull()?.let { edited ->
                    messages.editAcked(edited)
                    return@transactionWithResult null
                }
                // A voice note is Delivered once its message and every part are acked, in whatever order the acks come.
                val message = mediaRows.ownMessageOfPart(messageId).awaitAsOneOrNull() ?: messageOf(messageId)
                messages.keepLaterRead(message_id = messageOf(messageId), at = atMs)
                if (mediaRows.unackedEntriesOf(message).awaitAsOne() == 0L) messages.setDelivered(atMs, message)
                releaseEdit(message)
            }
        }

    /**
     * The edit that waited until the peer has [messageId]: it goes now. Null while the message is neither DELIVERED nor
     * READ.
     */
    private suspend fun releaseEdit(messageId: ByteArray): EventEntry? =
        outbox.waitingEditOf(messageId).awaitAsOneOrNull()?.let {
            outbox.endWait(it.message_id)
            EventEntry(it.message_id, it.recipient)
        }

    override suspend fun editOwn(
        edit: OwnEdit,
        allowed: (sentAtMs: Long) -> Boolean,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long, text: String) -> ByteArray,
    ): OwnEditResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val row =
                    messages.messageToEdit(edit.target, edit.chatId).awaitAsOneOrNull()
                        ?: return@transactionWithResult OwnEditResult.NoSuchMessage
                val recipient = row.peer_id
                if (!row.mine || (row.has_media && !row.is_photo) || recipient == null || !allowed(row.sent_at))
                    return@transactionWithResult OwnEditResult.NotAllowed
                database.refuseBlocked(recipient)
                val text =
                    (if (row.is_photo) edit.caption else edit.text)
                        ?: return@transactionWithResult OwnEditResult.Invalid
                if (row.body == text) return@transactionWithResult OwnEditResult.Unchanged
                val version = nextVersion(row.edit_version)
                // Also when it failed without a try. DONE: acked, whatever was counted.
                if (row.attempts == 0L && row.outbox_state != "DONE") {
                    messages.replaceUnsentText(text, version, edit.target)
                    return@transactionWithResult OwnEditResult.Committed(replaced = null, event = null)
                }
                row.edit_event?.let { outbox.markDone(it) }
                val delivered = row.status == MessageStatus.DELIVERED || row.status == MessageStatus.READ
                outbox.insertEdit(
                    edit.eventId,
                    recipient,
                    if (delivered) "PENDING" else WAITING,
                    edit.expiresAtMs,
                    encode(version, text),
                )
                messages.replaceOwnText(text, version, edit.nowMs, edit.eventId, edit.target)
                OwnEditResult.Committed(row.edit_event, EventEntry(edit.eventId, recipient).takeIf { delivered })
            }
        }

    override suspend fun applyPeerEdit(edit: PeerEdit): Boolean =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.refuseBlocked(edit.sender)
                outbox.insertPendingAck(edit.eventId, edit.sender, edit.receivedAtMs)
                val stored =
                    messages.textOfPeer(edit.target, edit.sender).awaitAsOneOrNull()
                        ?: return@transactionWithResult false
                stored.edit_version?.let { if (it >= edit.version) return@transactionWithResult false }
                val text = (if (stored.is_photo) edit.caption else edit.text) ?: return@transactionWithResult false
                messages.replacePeerText(text, edit.version, edit.receivedAtMs, edit.target, edit.sender)
                true
            }
        }

    override suspend fun pendingAcks(peer: ByteArray): List<ByteArray> =
        withContext(dispatchers.io) {
            outbox.pendingAcksFor(peer).awaitAsList()
        }

    override suspend fun deletePendingAcks(peer: ByteArray, messageIds: List<ByteArray>) =
        withContext(dispatchers.io) {
            database.transaction {
                messageIds.forEach { outbox.deletePendingAck(it, peer) }
            }
        }

    override suspend fun eventToSend(eventId: ByteArray): EventToSend? =
        withContext(dispatchers.io) {
            outbox.eventToSend(eventId).awaitAsOneOrNull()
        }

    override suspend fun setOwnReactions(
        set: OwnReactions,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long) -> ByteArray,
    ): OwnReactionsResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val recipient =
                    reactions.peerOfMessage(set.target).awaitAsOneOrNull()?.peer_id
                        ?: return@transactionWithResult OwnReactionsResult.NoSuchMessage
                database.refuseBlocked(recipient)
                val last = reactions.setOf(set.target, OWN).awaitAsOneOrNull()
                if (last != null && current(set.target, OWN) == set.emoji) {
                    return@transactionWithResult OwnReactionsResult.Unchanged
                }
                if (last == null && set.emoji.isEmpty()) return@transactionWithResult OwnReactionsResult.Unchanged
                val version = nextVersion(last?.version)
                val replaced = last?.event_id?.takeIf { outbox.stateOf(it).awaitAsOneOrNull() != "DONE" }
                if (replaced != null) outbox.markDone(replaced)
                write(set.target, OWN, set.emoji, version, set.eventId)
                outbox.insertEvent(set.eventId, recipient, KIND_REACTION, set.expiresAtMs, encode(version))
                OwnReactionsResult.Committed(recipient, version, replaced)
            }
        }

    override suspend fun applyPeerReactions(set: PeerReactions, oweAck: Boolean): PeerReactionsResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.refuseBlocked(set.reactor)
                if (oweAck) outbox.insertPendingAck(set.eventId, set.reactor, set.receivedAtMs)
                if (set.reactor.isEmpty()) return@transactionWithResult PeerReactionsResult.Ignored
                if (reactions.countInPrivateChat(set.target, set.reactor).awaitAsOne() == 0L) {
                    // Any chat's message, a Live row too: it is here, so there is nothing to wait for.
                    val here = messages.countById(set.target).awaitAsOne() > 0
                    val deletedHere = deleted.countTombstones(set.target, set.reactor).awaitAsOne() > 0
                    return@transactionWithResult if (here || deletedHere) PeerReactionsResult.Ignored
                    else PeerReactionsResult.NoMessage
                }
                val last = reactions.setOf(set.target, set.reactor).awaitAsOneOrNull()
                if (last != null && last.version >= set.version)
                    return@transactionWithResult PeerReactionsResult.Ignored
                write(set.target, set.reactor, set.emoji, set.version, set.eventId)
                PeerReactionsResult.Applied
            }
        }

    override suspend fun deleteForEveryone(
        delete: OwnDelete,
        encode: (eventId: ByteArray, targets: List<ByteArray>) -> ByteArray,
    ): DeleteResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val rows = delete.targets.mapNotNull { messages.messageForDelete(it).awaitAsOneOrNull() }
                if (rows.any { it.sender != null } || rows.map { it.chat_id }.distinct().size > 1) {
                    return@transactionWithResult DeleteResult.NotOwn
                }
                val recipient = rows.firstOrNull()?.peer_id
                // The peer cannot be told, so it would keep them.
                if (recipient != null && database.isBlocked(recipient)) return@transactionWithResult DeleteResult.NotOwn
                // Every one gets a DELETE, even one this phone never wrote to a link: a send already under way when the
                // user deleted can still reach the peer, and the peer's tombstone makes a DELETE for a message it never
                // got harmless and keeps that late copy out.
                val cancelled = rows.flatMap { remove(it.message_id) }
                val events =
                    if (recipient == null) emptyList()
                    else
                        rows.chunked(MAX_DELETE_TARGETS).map { chunk ->
                            val event = delete.newEventId()
                            outbox.insertEvent(
                                event,
                                recipient,
                                KIND_DELETE,
                                delete.expiresAtMs,
                                encode(event, chunk.map { it.message_id }),
                            )
                            event
                        }
                DeleteResult.Committed(rows.size, cancelled, recipient.takeIf { events.isNotEmpty() }, events)
            }
        }

    override suspend fun deleteOnThisPhone(
        messageIds: List<ByteArray>,
        nowMs: Long,
        files: FileEventSource?,
    ): DeleteResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val rows = messageIds.mapNotNull { messages.messageForDelete(it).awaitAsOneOrNull() }
                rows.forEach { row -> row.sender?.let { deleted.insertTombstone(row.message_id, it, nowMs) } }
                val ends =
                    files?.let { rows.mapNotNull { row -> fileRows.endWithItsRow(row.message_id, it) } }.orEmpty()
                val cancelled = ends.mapNotNull { it.replaced } + rows.flatMap { remove(it.message_id) }
                DeleteResult.Committed(rows.size, cancelled, fileEvents = ends.map { it.event })
            }
        }

    override suspend fun applyPeerDelete(delete: PeerDelete): DeleteResult.Committed =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                database.refuseBlocked(delete.sender)
                outbox.insertPendingAck(delete.eventId, delete.sender, delete.receivedAtMs)
                val removing = mutableListOf<MessageForDelete>()
                for (target in delete.targets) {
                    val row = messages.messageForDelete(target).awaitAsOneOrNull()
                    if (row == null) {
                        // A Live row's id: not a private message, nothing to delete or remember.
                        if (messages.countById(target).awaitAsOne() > 0) continue
                        // Not here (yet): remembered so a copy still on its way is not shown, within the sender's cap.
                        if (deleted.countTombstonesOf(delete.sender).awaitAsOne() < MAX_TOMBSTONES_PER_SENDER) {
                            deleted.insertTombstone(target, delete.sender, delete.receivedAtMs)
                        }
                        continue
                    }
                    // Only the sender's own message, and only in its chat with that sender.
                    if (
                        row.sender?.contentEquals(delete.sender) != true ||
                            row.peer_id?.contentEquals(delete.sender) != true
                    )
                        continue
                    deleted.insertTombstone(target, delete.sender, delete.receivedAtMs)
                    removing += row
                }
                DeleteResult.Committed(
                    removing.size,
                    removing.flatMap { remove(it.message_id) },
                    removed = removing.map { it.message_id },
                )
            }
        }

    override suspend fun purgeDeleted(beforeMs: Long) =
        withContext(dispatchers.io) {
            deleted.purgeTombstones(beforeMs)
            Unit
        }

    override suspend fun markReadUpTo(chatId: Long, messageId: ByteArray, tellPeer: Boolean, nowMs: Long): ByteArray? =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val place =
                    messages.peerMessagePlace(messageId, chatId).awaitAsOneOrNull() ?: return@transactionWithResult null
                if (chats.unreadUpTo(chatId, place.sort_key, place.sender_seq, messageId).awaitAsOne() > 0) {
                    for (read in
                        database.storageQueries
                            .readNowUpTo(chatId, place.sort_key, place.sender_seq, messageId)
                            .awaitAsList()) {
                        if (read.is_file == 1L)
                            database.storageQueries.fileReadAt(now = nowMs, message_id = read.message_id)
                        else database.storageQueries.mediaReadAt(now = nowMs, message_id = read.message_id)
                    }
                    chats.clearUnreadUpTo(
                        chat_id = chatId,
                        sort_key = place.sort_key,
                        sender_seq = place.sender_seq,
                        message_id = messageId,
                    )
                }
                if (tellPeer) moveReadMark(chatId) else null
            }
        }

    /** The peer, when the mark moved on and is owed. */
    private suspend fun moveReadMark(chatId: Long): ByteArray? {
        val mark = chats.readMarkOfChat(chatId).awaitAsOneOrNull() ?: return null
        val before = chats.readMarkSeq(chatId).awaitAsOneOrNull()
        if (before != null && mark.sender_seq <= before) return null
        if (chats.setReadMark(mark = mark.message_id, chat_id = chatId) == 0L) return null
        val peer = chats.peerOfChat(chatId).awaitAsOneOrNull()?.peer_id ?: return null
        if (!database.isBlocked(peer)) return peer
        // It moves on, so that the messages read now are not told after an unblock either.
        database.blockedQueries.dropReadMarkTo(peer)
        return null
    }

    override suspend fun owedReadMark(peer: ByteArray): ByteArray? =
        withContext(dispatchers.io) {
            chats.owedReadMark(peer).awaitAsOneOrNull()
        }

    override suspend fun readMarkSent(peer: ByteArray, mark: ByteArray) =
        withContext(dispatchers.io) {
            chats.readMarkSent(peer, mark)
            Unit
        }

    override suspend fun dropOwedReadMarks(setting: String, value: String) =
        withContext(dispatchers.io) {
            database.transaction {
                database.settingQueries.put(setting, value)
                chats.dropOwedReadMarks()
            }
        }

    override suspend fun applyPeerRead(peer: ByteArray, mark: ByteArray, atMs: Long): PeerReadResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val own =
                    messages.ownMessageForRead(mark, peer).awaitAsOneOrNull()
                        ?: return@transactionWithResult PeerReadResult(0, null)
                if (database.isBlocked(peer)) return@transactionWithResult PeerReadResult(0, null)
                val read = messages.markReadUpTo(at = atMs, chat_id = own.chat_id, mark = mark, seq = own.sender_seq)
                messages.keepReadMark(at = atMs, chat_id = own.chat_id, mark = mark, seq = own.sender_seq)
                // The marked one only: an earlier one was DELIVERED before, and that released its edit.
                PeerReadResult(read, releaseEdit(mark))
            }
        }

    /** Removes one message, its reactions and its open Outbox entries; returns the entries it closed. */
    private suspend fun remove(messageId: ByteArray): List<ByteArray> {
        val edit = messages.editEventOf(messageId).awaitAsOneOrNull()?.edit_event
        val file = database.fileQueries.fileEntriesOf(messageId).awaitAsOneOrNull()
        val entries =
            listOfNotNull(
                messageId,
                reactions.ownEventOf(messageId).awaitAsOneOrNull(),
                edit,
                file?.offer_event,
                file?.event_id,
            ) + mediaRows.partEventsOf(messageId).awaitAsList()
        val open = entries.filter { id -> outbox.stateOf(id).awaitAsOneOrNull().let { it in OPEN || it == WAITING } }
        open.forEach { outbox.markDone(it) }
        reactions.deleteReactionsOfMessage(messageId)
        reactions.deleteSetsOfMessage(messageId)
        messages.deleteMessage(messageId)
        return open
    }

    private suspend fun current(target: ByteArray, reactor: ByteArray): List<String> =
        reactions.reactionsOf(target, reactor).awaitAsList()

    private suspend fun write(
        target: ByteArray,
        reactor: ByteArray,
        emoji: List<String>,
        version: Long,
        event: ByteArray,
    ) {
        reactions.clearReactions(target, reactor)
        emoji.forEachIndexed { i, e -> reactions.insertReaction(target, reactor, e, i.toLong()) }
        reactions.putSet(target, reactor, version, event)
    }

    private companion object {
        const val KIND_REACTION = "REACTION"
        const val KIND_DELETE = "DELETE"
        const val KIND_MEDIA_MESSAGE = "MEDIA_MESSAGE"
        const val KIND_MEDIA_PART = "MEDIA_PART"

        /** Built from its row when it is sent, as a text is. */
        const val KIND_PHOTO_MESSAGE = "PHOTO_MESSAGE"

        /** An edit's entry until its message is DELIVERED. */
        const val WAITING = "WAITING"

        /** Outbox states of an entry still to send. */
        val OPEN = setOf("PENDING", "IN_FLIGHT")

        /**
         * All of a peer's content came: whatever comes of it again is acked and not stored, also when it is not here
         * any more.
         */
        val HAD = setOf(MediaState.COMPLETE, MediaState.REMOVED)
    }
}
