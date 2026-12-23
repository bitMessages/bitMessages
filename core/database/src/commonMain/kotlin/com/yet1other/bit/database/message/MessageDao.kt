package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.MessageDetails
import com.yet1other.bit.database.MessageForDelete
import com.yet1other.bit.database.MessagesOfChat
import com.yet1other.bit.database.OpenEntries
import com.yet1other.bit.database.EventToSend
import com.yet1other.bit.database.OutgoingForSend
import com.yet1other.bit.database.ReactionsOfChat
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Status values in the `private_message` table (architecture §4.3, M1 states). */
object MessageStatus {
    const val QUEUED = "QUEUED"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"

    /** The peer's read mark reached it (schema 5). Never goes back. */
    const val READ = "READ"
    const val RECEIVED = "RECEIVED"
}

class NewOutgoing(
    val messageId: ByteArray,
    val chatId: Long,
    val recipient: ByteArray,
    val body: String,
    val nowMs: Long,
    val expiresAtMs: Long,
    val status: String,
    /** The message this one replies to, or null. */
    val replyTo: ByteArray? = null,
)

class NewIncoming(
    val messageId: ByteArray,
    val chatId: Long,
    val sender: ByteArray,
    val senderSeq: Long,
    val sentAtMs: Long,
    val receivedAtMs: Long,
    val body: String,
    val hops: Int,
    /** The message this one replies to, or null. It may name a message this phone never got. */
    val replyTo: ByteArray? = null,
)

/** This phone's reactor value in the reaction tables. */
private val OWN = ByteArray(0)

/** This phone's whole reaction set on one message, to store and send (ADR draft 2026-12-11). */
class OwnReactions(
    val eventId: ByteArray,
    val target: ByteArray,
    val emoji: List<String>,
    val nowMs: Long,
    val expiresAtMs: Long,
)

sealed interface OwnReactionsResult {
    /**
     * Stored with a new Outbox entry for [recipient]. [replaced]: the earlier set's event, if it was still
     * unacked; its Outbox entry is now DONE and must not be sent (the new set supersedes it).
     */
    class Committed(val recipient: ByteArray, val version: Long, val replaced: ByteArray?) : OwnReactionsResult

    /** The set is the one already stored: nothing written. */
    data object Unchanged : OwnReactionsResult

    /** The message is not in a private chat on this phone. */
    data object NoSuchMessage : OwnReactionsResult
}

/** A peer's whole reaction set on one message, as received. */
class PeerReactions(
    val eventId: ByteArray,
    val target: ByteArray,
    val reactor: ByteArray,
    val version: Long,
    val emoji: List<String>,
    val receivedAtMs: Long,
)

/** What became of a peer's reaction set. */
enum class PeerReactionsResult {
    Applied,

    /** An older version, or a message outside that peer's private chat or deleted on this phone. */
    Ignored,

    /** The target is not on this phone (yet). */
    NoMessage,
}

/**
 * Delete for everyone: this phone's own messages in one private chat. [newEventId] gives the id of each DELETE event
 * queued (one per [MAX_DELETE_TARGETS] targets).
 */
class OwnDelete(
    val targets: List<ByteArray>,
    val nowMs: Long,
    val expiresAtMs: Long,
    val newEventId: () -> ByteArray,
)

/** Targets per DELETE event (the inner payload's limit). */
const val MAX_DELETE_TARGETS = 32

/**
 * Deleted messages remembered per sender. A DELETE naming an id that is not here adds a row only below this, so a
 * peer cannot grow the table without end; a real peer names few such ids (a send that crossed its own delete).
 */
const val MAX_TOMBSTONES_PER_SENDER = 1_024L

sealed interface DeleteResult {
    /**
     * [deleted] message rows were removed. [cancelled]: Outbox entries closed by the delete (the messages' own
     * entries and this phone's reaction events on them) that were still open; delivery must drop them. [events]: the
     * DELETE events queued for [recipient], none when nothing had left this phone.
     */
    class Committed(
        val deleted: Int,
        val cancelled: List<ByteArray>,
        val recipient: ByteArray? = null,
        val events: List<ByteArray> = emptyList(),
    ) : DeleteResult

    /** Delete for everyone named a message that is not this phone's own, or messages of more than one chat. */
    data object NotOwn : DeleteResult
}

/** A peer's DELETE, as received. */
class PeerDelete(
    val eventId: ByteArray,
    val sender: ByteArray,
    val targets: List<ByteArray>,
    val receivedAtMs: Long,
)

/**
 * Messages, the Outbox and owed acks. Every write that the crash table of architecture §8.3 names is one
 * transaction here: message + Outbox entry, message + pending ack, Outbox state + message status.
 */
interface MessageDao {
    fun messages(chatId: Long): Flow<List<MessagesOfChat>>

    /**
     * The message row and its Outbox entry, atomically (ADR-009); an archived chat comes back to Chats in the same
     * transaction. Returns the sender sequence used.
     */
    suspend fun insertOutgoing(message: NewOutgoing): Long

    /**
     * The message and its pending ack, atomically; an archived chat that is not muted comes back to Chats in the same
     * transaction. [sortKey] computes the row's display sort key from the previous max sort key of the same sender
     * before [NewIncoming.senderSeq] (null when none) inside the transaction, keeping read-modify-write atomic while
     * leaving the ordering rule (§6.3) to the caller in `:core:messaging`. Returns false for a duplicate (same
     * message id): nothing is inserted except the ack it is owed again, and an archived chat stays archived.
     */
    suspend fun insertIncoming(message: NewIncoming, sortKey: (previousMax: Long?) -> Long): Boolean

    /** When [sender]'s incoming message [messageId] arrived; null when the row is gone, has no time, or is not from [sender]. */
    suspend fun receivedAt(sender: ByteArray, messageId: ByteArray): Long?

    /** The stored times and hop count of [messageId] in private chat [chatId]; null when it is not there. */
    suspend fun details(chatId: Long, messageId: ByteArray): MessageDetails?

    suspend fun outgoingForSend(messageId: ByteArray): OutgoingForSend?

    suspend fun openOutbox(): List<OpenEntries>

    /** Outbox PENDING + the message's status (QUEUED or SENDING). */
    suspend fun markPending(messageId: ByteArray, status: String)

    /** Outbox IN_FLIGHT with the packet id + message SENDING: written to a link, no hop ack yet (ADR-028). */
    suspend fun markInFlight(messageId: ByteArray, packetId: Long)

    /** Message SENT: the next phone acknowledged it (hop ack, ADR-028). The Outbox entry stays IN_FLIGHT. */
    suspend fun markSent(messageId: ByteArray)

    /** Outbox DONE + message DELIVERED. Idempotent. */
    suspend fun markDelivered(messageId: ByteArray, atMs: Long)

    suspend fun pendingAcks(peer: ByteArray): List<ByteArray>

    suspend fun deletePendingAcks(peer: ByteArray, messageIds: List<ByteArray>)

    /** An Outbox event entry still to send (its recipient and payload), or null. */
    suspend fun eventToSend(eventId: ByteArray): EventToSend?

    fun reactions(chatId: Long): Flow<List<ReactionsOfChat>>

    /**
     * Replaces this phone's reactions on [OwnReactions.target] and queues their event, atomically. [nextVersion]
     * computes the new version from the stored set's version (null when none) inside the transaction, keeping
     * read-modify-write atomic while leaving the version policy to the caller in `:core:messaging`. [encode] builds
     * the payload from that version.
     */
    suspend fun setOwnReactions(
        set: OwnReactions,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long) -> ByteArray,
    ): OwnReactionsResult

    /**
     * A peer's set, atomically with the ack it is owed ([oweAck]: always, so a resend stops even when the set is
     * not used; false when the set was acked already, on an earlier try). Used only for a message in that peer's
     * private chat and a version above the one stored. [PeerReactionsResult.NoMessage]: the target is not on this
     * phone and was not deleted here, so the caller may try again once it arrives.
     */
    suspend fun applyPeerReactions(set: PeerReactions, oweAck: Boolean = true): PeerReactionsResult

    /**
     * Deletes this phone's own messages on both phones, atomically: the rows and their reactions go, open Outbox
     * entries close, and DELETE events naming every target that may have left this phone are queued. [encode]
     * builds an event's payload from its id and targets (at most [MAX_DELETE_TARGETS]). A target already gone is
     * skipped.
     */
    suspend fun deleteForEveryone(delete: OwnDelete, encode: (eventId: ByteArray, targets: List<ByteArray>) -> ByteArray): DeleteResult

    /**
     * Deletes messages on this phone only. An own message's open Outbox entry closes (it is not sent); a peer's
     * message is remembered so a resend of it is not shown again. Never queues an event.
     */
    suspend fun deleteOnThisPhone(messageIds: List<ByteArray>, nowMs: Long): DeleteResult

    /**
     * A peer's DELETE, atomically with the ack it is owed. Only messages that peer wrote in its chat are removed and
     * remembered as deleted; this phone's own messages and other peers' are left alone. A target that is not here
     * is remembered too (up to [MAX_TOMBSTONES_PER_SENDER] for that peer), so one that arrives later is acked and not
     * shown. [DeleteResult.Committed.cancelled]
     * holds this phone's reaction events on them that were still open.
     */
    suspend fun applyPeerDelete(delete: PeerDelete): DeleteResult.Committed

    /** Forgets deletions made before [beforeMs]. */
    suspend fun purgeDeleted(beforeMs: Long)

    /**
     * The chat is on screen: its newest message from the peer becomes the read mark, owed to the peer until a
     * packet carrying it is hop-acked. Returns the peer when a new mark is owed, null when nothing changed.
     */
    suspend fun markChatRead(chatId: Long): ByteArray?

    /** The read mark still owed to [peer], or null. */
    suspend fun owedReadMark(peer: ByteArray): ByteArray?

    /** A packet carrying [mark] to [peer] was hop-acked: the mark is no longer owed, unless a newer one was set. */
    suspend fun readMarkSent(peer: ByteArray, mark: ByteArray)

    /** Read receipts were turned off: no read mark is owed to anyone any more. */
    suspend fun dropOwedReadMarks()

    /**
     * [peer] read up to [mark], an own message in its private chat: it and the delivered own messages sent before
     * it become READ. Returns how many changed; 0 for a mark that is not such a message.
     */
    suspend fun applyPeerRead(peer: ByteArray, mark: ByteArray, atMs: Long): Long
}

@Inject
internal class DefaultMessageDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : MessageDao {

    private val messages get() = database.messageQueries
    private val outbox get() = database.outboxQueries
    private val reactions get() = database.reactionQueries
    private val deleted get() = database.deletedMessageQueries
    private val chats get() = database.chatQueries

    override fun messages(chatId: Long): Flow<List<MessagesOfChat>> =
        messages.messagesOfChat(chatId).asFlow().mapToList(dispatchers.io)

    override suspend fun insertOutgoing(message: NewOutgoing): Long = withContext(dispatchers.io) {
        database.transactionWithResult {
            val seq = messages.nextOwnSeq().awaitAsOne()
            messages.insertOutgoing(
                message_id = message.messageId,
                chat_id = message.chatId,
                sender_seq = seq,
                sent_at = message.nowMs,
                sort_key = message.nowMs,
                body = message.body,
                status = message.status,
                reply_to = message.replyTo,
            )
            outbox.insert(message.messageId, message.recipient, message.expiresAtMs)
            database.chatQueries.touchChat(message.nowMs, message.chatId)
            database.chatQueries.setUserWrote(message.chatId)
            database.chatQueries.unarchiveForOwnMessage(message.chatId)
            seq
        }
    }

    override suspend fun insertIncoming(message: NewIncoming, sortKey: (previousMax: Long?) -> Long): Boolean = withContext(dispatchers.io) {
        database.transactionWithResult {
            outbox.insertPendingAck(message.messageId, message.sender, message.receivedAtMs)
            if (messages.countById(message.messageId).awaitAsOne() > 0) return@transactionWithResult false
            // Deleted by its sender before it got here, or deleted here and resent: acked, not shown.
            if (deleted.countTombstones(message.messageId, message.sender).awaitAsOne() > 0) return@transactionWithResult false
            val previous = messages.maxSortKeyBefore(message.chatId, message.sender, message.senderSeq)
                .awaitAsOneOrNull()?.max_key
            val key = sortKey(previous)
            messages.insertIncoming(
                message_id = message.messageId,
                chat_id = message.chatId,
                sender = message.sender,
                sender_seq = message.senderSeq,
                sent_at = message.sentAtMs,
                received_at = message.receivedAtMs,
                sort_key = key,
                body = message.body,
                hops = message.hops.toLong(),
                reply_to = message.replyTo,
            )
            database.chatQueries.touchChat(key, message.chatId)
            // A new message from the peer, not a duplicate (returned above): back to Chats unless muted.
            database.chatQueries.unarchiveForPeerMessage(message.chatId)
            database.chatQueries.addUnread(message.chatId)
            true
        }
    }

    override suspend fun receivedAt(sender: ByteArray, messageId: ByteArray): Long? = withContext(dispatchers.io) {
        messages.receivedAtOf(messageId, sender).awaitAsOneOrNull()?.received_at
    }

    override suspend fun details(chatId: Long, messageId: ByteArray): MessageDetails? = withContext(dispatchers.io) {
        messages.messageDetails(messageId, chatId).awaitAsOneOrNull()
    }

    override suspend fun outgoingForSend(messageId: ByteArray): OutgoingForSend? = withContext(dispatchers.io) {
        messages.outgoingForSend(messageId).awaitAsOneOrNull()
    }

    override suspend fun openOutbox(): List<OpenEntries> = withContext(dispatchers.io) {
        outbox.openEntries().awaitAsList()
    }

    override suspend fun markPending(messageId: ByteArray, status: String) = withContext(dispatchers.io) {
        database.transaction {
            outbox.markPending(messageId)
            messages.setStatus(status, messageId)
        }
    }

    override suspend fun markInFlight(messageId: ByteArray, packetId: Long) = withContext(dispatchers.io) {
        database.transaction {
            outbox.markInFlight(packetId, messageId)
            messages.setStatus(MessageStatus.SENDING, messageId)
        }
    }

    override suspend fun markSent(messageId: ByteArray) = withContext(dispatchers.io) {
        messages.setStatus(MessageStatus.SENT, messageId)
        Unit
    }

    override suspend fun markDelivered(messageId: ByteArray, atMs: Long) = withContext(dispatchers.io) {
        database.transaction {
            outbox.markDone(messageId)
            messages.setDelivered(atMs, messageId)
        }
    }

    override suspend fun pendingAcks(peer: ByteArray): List<ByteArray> = withContext(dispatchers.io) {
        outbox.pendingAcksFor(peer).awaitAsList()
    }

    override suspend fun deletePendingAcks(peer: ByteArray, messageIds: List<ByteArray>) = withContext(dispatchers.io) {
        database.transaction {
            messageIds.forEach { outbox.deletePendingAck(it, peer) }
        }
    }

    override suspend fun eventToSend(eventId: ByteArray): EventToSend? = withContext(dispatchers.io) {
        outbox.eventToSend(eventId).awaitAsOneOrNull()
    }

    override fun reactions(chatId: Long): Flow<List<ReactionsOfChat>> =
        reactions.reactionsOfChat(chatId).asFlow().mapToList(dispatchers.io)

    override suspend fun setOwnReactions(
        set: OwnReactions,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long) -> ByteArray,
    ): OwnReactionsResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val recipient = reactions.peerOfMessage(set.target).awaitAsOneOrNull()?.peer_id
                    ?: return@transactionWithResult OwnReactionsResult.NoSuchMessage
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
                if (oweAck) outbox.insertPendingAck(set.eventId, set.reactor, set.receivedAtMs)
                if (set.reactor.isEmpty()) return@transactionWithResult PeerReactionsResult.Ignored
                if (reactions.countInPrivateChat(set.target, set.reactor).awaitAsOne() == 0L) {
                    // Any chat's message, a Live row too: it is here, so there is nothing to wait for.
                    val here = messages.countById(set.target).awaitAsOne() > 0
                    val deletedHere = deleted.countTombstones(set.target, set.reactor).awaitAsOne() > 0
                    return@transactionWithResult if (here || deletedHere) PeerReactionsResult.Ignored else PeerReactionsResult.NoMessage
                }
                val last = reactions.setOf(set.target, set.reactor).awaitAsOneOrNull()
                if (last != null && last.version >= set.version) return@transactionWithResult PeerReactionsResult.Ignored
                write(set.target, set.reactor, set.emoji, set.version, set.eventId)
                PeerReactionsResult.Applied
            }
        }

    override suspend fun deleteForEveryone(delete: OwnDelete, encode: (eventId: ByteArray, targets: List<ByteArray>) -> ByteArray): DeleteResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val rows = delete.targets.mapNotNull { messages.messageForDelete(it).awaitAsOneOrNull() }
                if (rows.any { it.sender != null } || rows.map { it.chat_id }.distinct().size > 1) {
                    return@transactionWithResult DeleteResult.NotOwn
                }
                val recipient = rows.firstOrNull()?.peer_id
                // Every one gets a DELETE, even one this phone never wrote to a link: a send already under way when the
                // user deleted can still reach the peer, and the peer's tombstone makes a DELETE for a message it never
                // got harmless and keeps that late copy out.
                lowerUnreadFor(rows)
                val cancelled = rows.flatMap { remove(it.message_id) }
                val events = if (recipient == null) emptyList() else rows.chunked(MAX_DELETE_TARGETS).map { chunk ->
                    val event = delete.newEventId()
                    outbox.insertEvent(event, recipient, KIND_DELETE, delete.expiresAtMs, encode(event, chunk.map { it.message_id }))
                    event
                }
                DeleteResult.Committed(rows.size, cancelled, recipient.takeIf { events.isNotEmpty() }, events)
            }
        }

    override suspend fun deleteOnThisPhone(messageIds: List<ByteArray>, nowMs: Long): DeleteResult =
        withContext(dispatchers.io) {
            database.transactionWithResult {
                val rows = messageIds.mapNotNull { messages.messageForDelete(it).awaitAsOneOrNull() }
                rows.forEach { row -> row.sender?.let { deleted.insertTombstone(row.message_id, it, nowMs) } }
                lowerUnreadFor(rows)
                DeleteResult.Committed(rows.size, rows.flatMap { remove(it.message_id) })
            }
        }

    override suspend fun applyPeerDelete(delete: PeerDelete): DeleteResult.Committed = withContext(dispatchers.io) {
        database.transactionWithResult {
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
                if (row.sender?.contentEquals(delete.sender) != true || row.peer_id?.contentEquals(delete.sender) != true) continue
                deleted.insertTombstone(target, delete.sender, delete.receivedAtMs)
                removing += row
            }
            lowerUnreadFor(removing)
            DeleteResult.Committed(removing.size, removing.flatMap { remove(it.message_id) })
        }
    }

    override suspend fun purgeDeleted(beforeMs: Long) = withContext(dispatchers.io) {
        deleted.purgeTombstones(beforeMs)
        Unit
    }

    override suspend fun markChatRead(chatId: Long): ByteArray? = withContext(dispatchers.io) {
        database.transactionWithResult {
            val mark = chats.newestFromPeer(chatId).awaitAsOneOrNull() ?: return@transactionWithResult null
            if (chats.setReadMark(mark = mark, chat_id = chatId) == 0L) return@transactionWithResult null
            chats.peerOfChat(chatId).awaitAsOneOrNull()?.peer_id
        }
    }

    override suspend fun owedReadMark(peer: ByteArray): ByteArray? = withContext(dispatchers.io) {
        chats.owedReadMark(peer).awaitAsOneOrNull()
    }

    override suspend fun readMarkSent(peer: ByteArray, mark: ByteArray) = withContext(dispatchers.io) {
        chats.readMarkSent(peer, mark)
        Unit
    }

    override suspend fun dropOwedReadMarks() = withContext(dispatchers.io) {
        chats.dropOwedReadMarks()
        Unit
    }

    override suspend fun applyPeerRead(peer: ByteArray, mark: ByteArray, atMs: Long): Long = withContext(dispatchers.io) {
        database.transactionWithResult {
            val own = messages.ownMessageForRead(mark, peer).awaitAsOneOrNull() ?: return@transactionWithResult 0L
            messages.markReadUpTo(at = atMs, chat_id = own.chat_id, mark = mark, seq = own.sender_seq)
        }
    }

    /**
     * Lowers the unread count of each chat by the peer messages of [rows] that are unread, before any of them is removed:
     * the unread ones are the newest `unread` peer messages of the chat, read once per chat. Clearing a chat of 8 000
     * messages took seconds when each removal counted the chat again.
     */
    private suspend fun lowerUnreadFor(rows: List<MessageForDelete>) {
        rows.filter { it.sender != null }.groupBy { it.chat_id }.forEach { (chat, removed) ->
            val unread = chats.unreadOfPrivateChat(chat).awaitAsOneOrNull() ?: return@forEach
            if (unread == 0L) return@forEach
            val newest = chats.newestPeerMessages(chat, unread).awaitAsList().mapTo(HashSet()) { it.toList() }
            val gone = removed.count { it.message_id.toList() in newest }
            if (gone > 0) chats.lowerUnreadBy(removed = gone.toLong(), chat_id = chat)
        }
    }

    /** Removes one message, its reactions and its open Outbox entries; returns the entries it closed. [lowerUnreadFor] first. */
    private suspend fun remove(messageId: ByteArray): List<ByteArray> {
        val entries = listOfNotNull(messageId, reactions.ownEventOf(messageId).awaitAsOneOrNull())
        val open = entries.filter { (outbox.stateOf(it).awaitAsOneOrNull() ?: "DONE") != "DONE" }
        open.forEach { outbox.markDone(it) }
        reactions.deleteReactionsOfMessage(messageId)
        reactions.deleteSetsOfMessage(messageId)
        messages.deleteMessage(messageId)
        return open
    }

    private suspend fun current(target: ByteArray, reactor: ByteArray): List<String> =
        reactions.reactionsOf(target, reactor).awaitAsList()

    private suspend fun write(target: ByteArray, reactor: ByteArray, emoji: List<String>, version: Long, event: ByteArray) {
        reactions.clearReactions(target, reactor)
        emoji.forEachIndexed { i, e -> reactions.insertReaction(target, reactor, e, i.toLong()) }
        reactions.putSet(target, reactor, version, event)
    }

    private companion object {
        const val KIND_REACTION = "REACTION"
        const val KIND_DELETE = "DELETE"
    }
}
