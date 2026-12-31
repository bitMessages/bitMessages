package com.yet1other.bit.messaging

import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.messaging.model.DeleteMessagesResult
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.messaging.model.SendPhotosResult
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.messaging.model.SendVoiceResult
import com.yet1other.bit.messaging.model.SetReactionsResult
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What `:core:data` uses: send a text, see who is nearby. */
interface Messaging {
    /**
     * Peers with an Established Noise session over a Ready link (M2: reachable, "Nearby", lock icon; the peer directory
     * of M3 adds peers further away).
     */
    val nearby: StateFlow<Set<PeerId>>

    /** The peers with a direct link or a session now, also one over relays. */
    val connected: Set<PeerId>
        get() = nearby.value

    /**
     * Commits the message and its Outbox entry in one transaction (ADR-009); the UI shows it only after this returns.
     * Delivery continues in the background, also across restarts. [replyTo] quotes an earlier message of the chat; the
     * peer shows the quote only if it has that message.
     */
    suspend fun sendText(chatId: Long, text: String, replyTo: MessageId? = null): SendTextResult

    /**
     * A voice note (draft ADR-040 amendment 1): commits the message, its parts and their Outbox entries in one
     * transaction, as [sendText] does. The message goes first, then each part as an event of its own, so a lost part is
     * sent again alone. Only a peer whose handshake announced voice notes is sent them; for any other they wait.
     */
    suspend fun sendVoice(chatId: Long, note: VoiceNote, replyTo: MessageId? = null): SendVoiceResult

    /**
     * Sends [photos], 1..[PhotoLimits.MAX_ALBUM], with [caption] on the first (blank: none) and [replyTo] on the first
     * (ADR-049 §2): each is a message with parts as a voice note is, all committed in one transaction. The JPEGs are
     * checked again here. Only a peer whose handshake announced photos is sent them; for any other they wait.
     */
    suspend fun sendPhotos(
        chatId: Long,
        photos: List<Photo>,
        caption: String = "",
        replyTo: MessageId? = null,
    ): SendPhotosResult = SendPhotosResult.Invalid

    /**
     * Offers the file at [path] (ADR-049 §3): keeps an encrypted copy of it and commits the message and its Outbox
     * entry in one transaction. The bytes go only when the peer asks for them. Only a peer whose handshake announced
     * files is sent the offer; for any other it waits.
     */
    suspend fun sendFile(
        chatId: Long,
        path: String,
        name: String,
        caption: String = "",
        replyTo: MessageId? = null,
    ): SendFileResult = SendFileResult.Invalid

    /**
     * Asks for the peer's file [id]; nothing when it is asked for or here already, or its offer is over. With no room
     * the peer is asked once there is.
     */
    suspend fun acceptFile(chatId: Long, id: MessageId) = Unit

    /** Stops the file [id] on both phones, yours or the peer's; what came of it is deleted. */
    suspend fun cancelFile(chatId: Long, id: MessageId) = Unit

    /**
     * The path of a readable copy of the whole file [id] in the app's cache
     * ([com.yet1other.bit.media.file.FileStore.copy]); null when there is none.
     */
    suspend fun openableFile(chatId: Long, id: MessageId): String? = null

    /** The files whose bytes come or go now. */
    val movingFiles: StateFlow<Set<MessageId>>
        get() = MutableStateFlow(emptySet())

    /**
     * Replaces this phone's reactions on [target] with [emoji] (empty removes them) and queues the whole set for the
     * chat's peer, in one transaction. A set not yet acked is superseded and never sent. Only a peer whose handshake
     * announced reactions is sent it; for any other it waits.
     */
    suspend fun setReactions(target: MessageId, emoji: List<String>): SetReactionsResult

    /**
     * Replaces the text of this phone's own message [id], or the caption of its photo (blank takes it away), in the
     * private chat [chatId], up to [ChatMessage.EDIT_TIME] after it was sent (ADR-048). Committed when this returns.
     * The peer is sent an EDIT unless the message certainly never went out: once the message is Delivered, and only
     * when its handshake announced edits. A newer edit supersedes one not yet acked.
     */
    suspend fun editText(chatId: Long, id: MessageId, text: String): EditTextResult = EditTextResult.NotAllowed

    /**
     * Deletes messages, in one transaction. [forEveryone]: this phone's own messages of one chat only; the chat's peer
     * is sent a DELETE for those that may have reached it (one never sent is just cancelled), once its handshake
     * announced delete. Otherwise any messages, on this phone only.
     */
    suspend fun deleteMessages(ids: List<MessageId>, forEveryone: Boolean): DeleteMessagesResult

    /**
     * The peer's messages of [chatId] up to [upTo] were on the screen: none of them is unread, and the peer is told (a
     * read receipt) once its handshake announced read receipts. Cheap to call on every change of the chat: at most one
     * receipt a second goes to a peer, the last mark always does, and nothing goes when the mark did not move.
     */
    suspend fun markReadUpTo(chatId: Long, upTo: MessageId)

    /** Peers typing to this phone now, among [nearby] (typing is told only over a direct link). */
    val typing: StateFlow<Set<PeerId>>

    /**
     * This phone's composer in [chatId] has text ([typing]) or was cleared. Cheap to call on every keystroke: the
     * chat's peer is sent a TYPING only over a direct link (never over a relay) and only when it announced typing, at
     * most once per 10 s while typing goes on, and a stop only after a start the peer still shows (15 s). A sent
     * message ends it at the peer: no stop follows it, and the next start goes at once. Never stored or resent.
     */
    suspend fun setTyping(chatId: Long, typing: Boolean)

    /** The private chat with [peer] (created when missing). */
    suspend fun chatWith(peer: PeerId): Long
}
