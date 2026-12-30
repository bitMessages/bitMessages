package com.yet1other.bit.database.message

import com.yet1other.bit.database.EventToSend
import com.yet1other.bit.database.MediaOf
import com.yet1other.bit.database.MessageDetails
import com.yet1other.bit.database.OpenEntries
import com.yet1other.bit.database.OutboxItems
import com.yet1other.bit.database.OutgoingForSend
import com.yet1other.bit.database.OwnMessage
import com.yet1other.bit.database.block.PeerBlocked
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
import kotlinx.coroutines.flow.Flow

/** The Outbox kind of a part of a photo: its payload does not say that it is not of a voice note. */
const val KIND_PHOTO_PART = "PHOTO_PART"

/** Targets per DELETE event (the inner payload's limit). */
const val MAX_DELETE_TARGETS = 32

/**
 * Deleted messages remembered per sender. A DELETE naming an id that is not here adds a row only below this, so a peer
 * cannot grow the table without end; a real peer names few such ids (a send that crossed its own delete).
 */
const val MAX_TOMBSTONES_PER_SENDER = 1_024L

/**
 * Messages, the Outbox and owed acks. Every write that the crash table of architecture §8.3 names is one transaction
 * here: message + Outbox entry, message + pending ack, Outbox state + message status.
 *
 * What stores or queues something for or of a blocked peer throws [PeerBlocked] and changes nothing: the inserts, and
 * what [applyPeerPart], [applyPeerEdit], [applyPeerReactions], [applyPeerDelete], [setOwnReactions] and [editOwn] do.
 */
interface MessageDao {
    /**
     * The message row and its Outbox entry, atomically (ADR-009); an archived chat comes back to Chats in the same
     * transaction. Returns the sender sequence used.
     */
    suspend fun insertOutgoing(message: NewOutgoing): Long

    /**
     * The message and its pending ack, atomically; an archived chat that is not muted comes back to Chats in the same
     * transaction. [sortKey] computes the row's display sort key from the previous max sort key of the same sender
     * before [NewIncoming.senderSeq] (null when none) inside the transaction, keeping read-modify-write atomic while
     * leaving the ordering rule (§6.3) to the caller in `:core:messaging`. Returns false for a duplicate (same message
     * id): nothing is inserted except the ack it is owed again, and an archived chat stays archived.
     */
    suspend fun insertIncoming(message: NewIncoming, sortKey: (previousMax: Long?) -> Long): Boolean

    /**
     * This phone's message with content in [parts], in one transaction (ADR-009): the message (empty body), its media,
     * every part, and Outbox entries for the message ([encodeMessage] with its sender sequence) and for each part in
     * order ([encodePart]). Returns the sender sequence.
     */
    suspend fun insertOutgoingMedia(
        message: NewOutgoing,
        media: NewMedia,
        parts: List<NewPart>,
        encodeMessage: (senderSeq: Long) -> ByteArray,
        encodePart: (NewPart) -> ByteArray,
    ): Long

    /**
     * Photos sent together, in one transaction (ADR-009): as [insertOutgoingMedia] for each, first all the messages,
     * then the parts, so the peer sees the whole album before the first picture. The message goes as its row is when it
     * is sent ([outgoingForSend]).
     */
    suspend fun insertOutgoingPhotos(
        photos: List<NewOwnPhoto>,
        encodePart: (message: NewOutgoing, NewPart) -> ByteArray,
    )

    /**
     * As [insertIncoming], with the message's [media]; its parts come later ([applyPeerPart]). One that comes again for
     * a note that is not whole starts the note's wait anew, and opens a broken one: its sender may have sent it again.
     * False also then.
     */
    suspend fun insertIncomingMedia(
        message: NewIncoming,
        media: NewMedia,
        sortKey: (previousMax: Long?) -> Long,
    ): Boolean

    /**
     * Stores a peer's part of a message it sent, and owes the ack in the same transaction ([PartResult.acked]). With
     * the last part in, checks the content against its message with [sha256], and a photo with [isPhoto] and the size
     * it claims. A note whose message came at or before [staleUpToMs] waited long enough: it is broken instead.
     */
    suspend fun applyPeerPart(
        part: PeerPart,
        sha256: (ByteArray) -> ByteArray,
        isPhoto: (content: ByteArray, width: Int, height: Int) -> Boolean,
        staleUpToMs: Long,
        hasRoom: () -> Boolean = { true },
    ): PartResult

    /**
     * Peers' notes still missing parts whose message came at or before [receivedUpToMs]: they are BROKEN, their parts
     * deleted, and the acks still owed for them and for the message too. Returns how many.
     */
    suspend fun expirePeerMedia(receivedUpToMs: Long): Int

    /**
     * Closes this phone's texts, voice notes and photos that are not delivered at [nowMs], their expiry (ADR-025): the
     * open entries of the message and of its parts are EXPIRED and the message is [MessageStatus.FAILED], in one
     * transaction. Reactions, read marks and deletes do not expire. Returns the entries closed; delivery must drop
     * them.
     */
    suspend fun expireOwn(nowMs: Long): List<ByteArray>

    /**
     * Own private messages waiting or failed, oldest first, of all chats. Emits again after every write to a message.
     */
    fun outboxItems(): Flow<List<OutboxItems>>

    /**
     * Send again: a [MessageStatus.FAILED] message waits anew, in one transaction, with [expiresAtMs]. It keeps its id,
     * sequence, time and place. A voice note or a photo goes whole, also what was acked: the peer may have dropped its
     * parts since. A message that waits already is left as it is. [encodeMessage] and [encodePart] make a voice note's
     * payloads again. [allowed] decides by its own time whether a failed one may go again; one that waits always may.
     */
    suspend fun sendAgain(
        chatId: Long,
        messageId: ByteArray,
        expiresAtMs: Long,
        allowed: (sentAtMs: Long) -> Boolean,
        status: (recipient: ByteArray) -> String,
        encodeMessage: (OwnMessage, MediaOf) -> ByteArray,
        encodePart: (NewPart) -> ByteArray,
    ): SentAgain

    /** The media of [messageId], with who sent it; null for a message without media. */
    suspend fun media(messageId: ByteArray): MediaOf?

    /** The whole content of [messageId], only once it is [MediaState.COMPLETE]. */
    suspend fun mediaContent(messageId: ByteArray): ByteArray?

    /**
     * The parts of [messageId] that are here, from part 0 up to the first one missing, joined: what can be played
     * before the rest arrives. Null when part 0 is not here or the content is [MediaState.BROKEN].
     */
    suspend fun mediaArrived(messageId: ByteArray): ByteArray?

    /**
     * When [sender]'s incoming message [messageId] arrived; null when the row is gone, has no time, or is not from
     * [sender].
     */
    suspend fun receivedAt(sender: ByteArray, messageId: ByteArray): Long?

    /** The stored times and hop count of [messageId] in private chat [chatId]; null when it is not there. */
    suspend fun details(chatId: Long, messageId: ByteArray): MessageDetails?

    /**
     * An own text or photo message whose entry is open, to be sent now. The same transaction notes that it was tried,
     * so an edit comes either before it, and the new text goes, or after it, and the peer is told ([editOwn]). Not
     * noted when the peer does not [takes] a photo: the row is answered, and it must not be sent.
     */
    suspend fun outgoingForSend(messageId: ByteArray, takes: (photo: Boolean) -> Boolean = { true }): OutgoingForSend?

    suspend fun openOutbox(): List<OpenEntries>

    /** Outbox PENDING + the message's status (QUEUED or SENDING). */
    suspend fun markPending(messageId: ByteArray, status: String)

    /** Outbox IN_FLIGHT + message SENDING: written to a link, no hop ack yet (ADR-028). */
    suspend fun markInFlight(messageId: ByteArray)

    /** Message SENT: the next phone acknowledged it (hop ack, ADR-028). The Outbox entry stays IN_FLIGHT. */
    suspend fun markSent(messageId: ByteArray)

    /**
     * Outbox DONE + message DELIVERED. Idempotent. A voice note and its parts are entries of their own: the note is
     * DELIVERED by the ack that leaves none of them open ([messageId] is the note or one of its parts). [atMs]: when
     * the ack came, also when it is stored later: a read mark on a later message that came after it covers this one, so
     * it becomes READ. Returns the edit that waited for this message: it goes now. With the id of an edit, its message
     * waits for no ack any more.
     */
    suspend fun markDelivered(messageId: ByteArray, atMs: Long): EventEntry?

    /**
     * Replaces the text of an own message, atomically with its EDIT event for the chat's peer (ADR-048 §3). No event
     * when the message was never tried. [allowed] decides by the time it was sent. [nextVersion] as in
     * [setOwnReactions]; [encode] also gets the text.
     */
    suspend fun editOwn(
        edit: OwnEdit,
        allowed: (sentAtMs: Long) -> Boolean,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long, text: String) -> ByteArray,
    ): OwnEditResult

    /**
     * A peer's EDIT, atomically with the ack it is owed: always, so that the peer stops sending it. The text changes
     * only when the target is a text or a photo that peer wrote in its private chat, the text is valid for it and the
     * version is above the stored one; true then.
     */
    suspend fun applyPeerEdit(edit: PeerEdit): Boolean

    suspend fun pendingAcks(peer: ByteArray): List<ByteArray>

    suspend fun deletePendingAcks(peer: ByteArray, messageIds: List<ByteArray>)

    /** An Outbox event entry still to send (its recipient and payload), or null. */
    suspend fun eventToSend(eventId: ByteArray): EventToSend?

    /**
     * Replaces this phone's reactions on [OwnReactions.target] and queues their event, atomically. [nextVersion]
     * computes the new version from the stored set's version (null when none) inside the transaction, keeping
     * read-modify-write atomic while leaving the version policy to the caller in `:core:messaging`. [encode] builds the
     * payload from that version.
     */
    suspend fun setOwnReactions(
        set: OwnReactions,
        nextVersion: (lastVersion: Long?) -> Long,
        encode: (version: Long) -> ByteArray,
    ): OwnReactionsResult

    /**
     * A peer's set, atomically with the ack it is owed ([oweAck]: always, so a resend stops even when the set is not
     * used; false when the set was acked already, on an earlier try). Used only for a message in that peer's private
     * chat and a version above the one stored. [PeerReactionsResult.NoMessage]: the target is not on this phone and was
     * not deleted here, so the caller may try again once it arrives.
     */
    suspend fun applyPeerReactions(set: PeerReactions, oweAck: Boolean = true): PeerReactionsResult

    /**
     * Deletes this phone's own messages on both phones, atomically: the rows and their reactions go, open Outbox
     * entries close, and DELETE events naming every target that may have left this phone are queued. [encode] builds an
     * event's payload from its id and targets (at most [MAX_DELETE_TARGETS]). A target already gone is skipped.
     */
    suspend fun deleteForEveryone(
        delete: OwnDelete,
        encode: (eventId: ByteArray, targets: List<ByteArray>) -> ByteArray,
    ): DeleteResult

    /**
     * Deletes messages on this phone only. An own message's open Outbox entry closes (it is not sent); a peer's message
     * is remembered so a resend of it is not shown again. The peer is told about one thing only, with [files]: a file
     * that one of the two still waits for ends with its row ([DeleteResult.Committed.fileEvents]).
     */
    suspend fun deleteOnThisPhone(
        messageIds: List<ByteArray>,
        nowMs: Long,
        files: FileEventSource? = null,
    ): DeleteResult

    /**
     * A peer's DELETE, atomically with the ack it is owed. Only messages that peer wrote in its chat are removed and
     * remembered as deleted; this phone's own messages and other peers' are left alone. A target that is not here is
     * remembered too (up to [MAX_TOMBSTONES_PER_SENDER] for that peer), so one that arrives later is acked and not
     * shown. [DeleteResult.Committed.cancelled] holds this phone's reaction events on them that were still open.
     */
    suspend fun applyPeerDelete(delete: PeerDelete): DeleteResult.Committed

    /** Forgets deletions made before [beforeMs]. */
    suspend fun purgeDeleted(beforeMs: Long)

    /**
     * The messages of [chatId] up to and with [messageId], in display order, were on the screen, one transaction: none
     * of them is unread. With [tellPeer] the read mark moves on (never owed to a blocked peer), to a message before
     * every one still unread, and is owed to the peer until a packet carrying it is hop-acked. Returns the peer when a
     * new mark is owed. A [messageId] that is gone or this phone's own changes nothing.
     */
    suspend fun markReadUpTo(chatId: Long, messageId: ByteArray, tellPeer: Boolean, nowMs: Long): ByteArray?

    /** The read mark still owed to [peer], or null. */
    suspend fun owedReadMark(peer: ByteArray): ByteArray?

    /** A packet carrying [mark] to [peer] was hop-acked: the mark is no longer owed, unless a newer one was set. */
    suspend fun readMarkSent(peer: ByteArray, mark: ByteArray)

    /**
     * Read receipts were turned off: stores [value] under [setting] and, in the same transaction, no read mark is owed
     * to anyone any more.
     */
    suspend fun dropOwedReadMarks(setting: String, value: String)

    /**
     * [peer] read up to [mark], an own message in its private chat: it and the delivered own messages sent before it
     * become READ. A marked voice note with parts still open keeps the mark's time and its status; it becomes READ when
     * its last part is acked ([markDelivered]). A mark that is not such a message changes nothing.
     */
    suspend fun applyPeerRead(peer: ByteArray, mark: ByteArray, atMs: Long): PeerReadResult
}
