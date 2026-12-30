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
import com.yet1other.bit.database.block.PeerBlocked
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.block.refuseBlocked
import com.yet1other.bit.database.file.FileEventSource
import com.yet1other.bit.database.file.FileRows
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** The Outbox kind of a part of a photo: its payload does not say that it is not of a voice note. */
const val KIND_PHOTO_PART = "PHOTO_PART"

/** Status values in the `private_message` table (architecture §4.3, M1 states). */
object MessageStatus {
    const val QUEUED = "QUEUED"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val DELIVERED = "DELIVERED"

    /** The peer's read mark reached it. Never goes back. */
    const val READ = "READ"

    /**
     * Not delivered within the Outbox period (ADR-025, 72 h): its open entries were closed. Only [MessageDao.sendAgain]
     * leaves it.
     */
    const val FAILED = "FAILED"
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

/**
 * Content in parts (ADR-040 amendment 1): what the bubble needs, stored with the message. [codec], [durationMs] and
 * [waveform] are set for audio only, [photo] for a photo only.
 */
class NewMedia(
    val mime: String,
    val size: Int,
    val parts: Int,
    val sha256: ByteArray,
    val codec: Int? = null,
    val durationMs: Long? = null,
    val waveform: ByteArray? = null,
    val photo: NewPhoto? = null,
)

/** The shape and the blur of a photo's bubble (ADR-049), and its place in an album when it was sent with others. */
class NewPhoto(val width: Int, val height: Int, val blurhash: String, val album: AlbumPlace? = null)

class AlbumPlace(val albumId: Long, val index: Int, val count: Int)

/** An own message with content in [parts]; its body is the caption. */
class NewOwnPhoto(val message: NewOutgoing, val media: NewMedia, val parts: List<NewPart>)

/** One part of this phone's own content, with the id of its Outbox event. */
class NewPart(val index: Int, val partId: ByteArray, val data: ByteArray)

/** What [MessageDao.sendAgain] did. */
sealed interface SentAgain {
    /** It waits. [entries]: what is left to send, the message first, then its parts in order. */
    class Waits(val recipient: ByteArray, val entries: List<ByteArray>) : SentAgain

    /** No own message of that chat that is waiting or failed, or its peer is blocked. Nothing changed. */
    data object NotInOutbox : SentAgain

    /** Failed, and too old to go again. Nothing changed. */
    data object TooOld : SentAgain
}

/** A part as received from [sender]. */
class PeerPart(
    val partId: ByteArray,
    val messageId: ByteArray,
    val sender: ByteArray,
    val index: Int,
    val data: ByteArray,
    val receivedAtMs: Long,
)

/**
 * What became of a received part. [acked]: the sender is owed an ack. Never for a part that is not here, but for a
 * deleted note.
 */
enum class PartResult(val acked: Boolean) {
    /** Stored; parts are still missing. */
    Stored(true),

    /** The last part: every size and the SHA-256 match, the content is whole. */
    Complete(true),

    /**
     * The last part, but the content does not match its message or is no clean photo of the size it claims: the parts
     * are deleted.
     */
    Broken(false),

    /** A copy of a part already here, or one of a note deleted here or by its sender. */
    Ignored(true),

    /** One that does not fit the message it names. */
    Refused(false),

    /**
     * The note is broken, now or before: its parts are gone, this one is not stored. Only its first message opens it
     * again.
     */
    Late(false),

    /** Its message is not here (yet), so the sender sends it again. */
    NoMessage(false),

    /**
     * A part of a photo while this phone has too little free space (ADR-049 §4): not stored, it waits at the sender.
     */
    NoSpace(false),
}

/** `media_message.state`. */
object MediaState {
    const val RECEIVING = "RECEIVING"
    const val COMPLETE = "COMPLETE"
    const val BROKEN = "BROKEN"

    /** The user let the content go from this phone (ADR-063). It was whole, and it never comes back. */
    const val REMOVED = "REMOVED"
}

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
     * Stored with a new Outbox entry for [recipient]. [replaced]: the earlier set's event, if it was still unacked; its
     * Outbox entry is now DONE and must not be sent (the new set supersedes it).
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

/**
 * The new text of this phone's own message (ADR-048): [text] if it is a text, [caption] if it is a photo ("" takes it
 * away). Null: what the user wrote is not valid as that. [eventId]: of the EDIT event, if one is needed.
 */
class OwnEdit(
    val chatId: Long,
    val target: ByteArray,
    val text: String?,
    val eventId: ByteArray,
    val nowMs: Long,
    val expiresAtMs: Long,
    val caption: String? = null,
)

/**
 * What a peer's read mark did: how many messages became READ, and the edit that waited for the marked one, which goes
 * now.
 */
class PeerReadResult(val read: Long, val edit: EventEntry?)

/** A peer's EDIT, as received: [text] for a text, [caption] for a photo, null when it is not valid as that. */
class PeerEdit(
    val eventId: ByteArray,
    val target: ByteArray,
    val sender: ByteArray,
    val version: Long,
    val text: String?,
    val receivedAtMs: Long,
    val caption: String? = null,
)

/** An Outbox entry of an event for delivery to send. */
class EventEntry(val eventId: ByteArray, val recipient: ByteArray)

sealed interface OwnEditResult {
    /**
     * The row has the new text. [replaced]: the event of an earlier edit, not acked; its entry is DONE and delivery
     * must drop it. [event]: goes now. Null when nobody can have the earlier text, or when the event waits for the
     * message to be DELIVERED ([MessageDao.markDelivered] gives it then).
     */
    class Committed(val replaced: ByteArray?, val event: EventEntry?) : OwnEditResult

    /** The message has this text already: nothing written. */
    data object Unchanged : OwnEditResult

    /** Not this phone's own, a voice note, or too old. */
    data object NotAllowed : OwnEditResult

    /** Not a text, or not a caption, that this message can have. */
    data object Invalid : OwnEditResult

    data object NoSuchMessage : OwnEditResult
}

/** Targets per DELETE event (the inner payload's limit). */
const val MAX_DELETE_TARGETS = 32

/**
 * Deleted messages remembered per sender. A DELETE naming an id that is not here adds a row only below this, so a peer
 * cannot grow the table without end; a real peer names few such ids (a send that crossed its own delete).
 */
const val MAX_TOMBSTONES_PER_SENDER = 1_024L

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

/** A peer's DELETE, as received. */
class PeerDelete(
    val eventId: ByteArray,
    val sender: ByteArray,
    val targets: List<ByteArray>,
    val receivedAtMs: Long,
)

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
