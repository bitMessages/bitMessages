package com.yet1other.bit.domain.outbox

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/** How long an own message tries to arrive. After that it is [DeliveryStatus.Failed] until the user sends it again. */
val OutboxTimeLimit: Duration = 72.hours

/**
 * How old a Failed message may be, counted from its own [OutboxItem.sentAt], to be sent again. The recipient may have
 * had it and deleted it, with the acknowledgement lost. Their phone knows the ids of deleted messages for a limited
 * time, and a message sent again after that would come back there as a new one. So those ids are kept longer than this
 * limit plus [OutboxTimeLimit], the time the last attempt can take.
 */
val SendAgainLimit: Duration = 30.days

/** Whether a Failed message of [sentAt] can still be sent again. A time in the future (the clock was changed) can. */
fun canSendAgain(sentAt: Instant, now: Instant): Boolean = now - sentAt <= SendAgainLimit

/**
 * Own private messages their recipient has not confirmed (C9). A message stays Failed at its time limit: it is never
 * deleted by itself, also one that waited since before the limit was applied to texts.
 *
 * Cancel and Delete are `ChatRepository.deleteMessages(forEveryone = true)`: a message that never left this phone is
 * not sent, one that may have arrived is removed there too.
 */
interface OutboxRepository {
    /**
     * Waiting (Queued, Sending, Sent) and Failed, oldest first; now and after every change. Messages only: a reaction,
     * a read mark or a delete that still waits is not here. One query for all chats.
     */
    val items: Flow<List<OutboxItem>>

    /**
     * Waiting: tries now, with no wait for the next attempt; its time limit stays. Failed: waits again with a new
     * [OutboxTimeLimit], as the same message with its own time and place in the chat, so a recipient who has it does
     * not get it twice; a voice note goes whole, as the recipient may have given up on it. Committed when this returns.
     * A Failed one older than [SendAgainLimit] stays as it is ([SendAgainResult.TooOld]): it can only be deleted.
     */
    suspend fun sendAgain(chat: ChatId, key: MessageKey): SendAgainResult
}

data class OutboxItem(
    val key: MessageKey,
    val chat: ChatId,
    val peer: PeerId,
    /** The recipient is reachable now, as `ChatHeader.nearby`. */
    val nearby: Boolean,
    val content: OutboxContent,
    /** Never Delivered or Read: those have left the Outbox. */
    val status: DeliveryStatus,
    val sentAt: Instant,
    /** When it fails, or failed. */
    val expiresAt: Instant,
) {
    /** No text and no id: logs may print it. */
    override fun toString(): String = "OutboxItem($status)"
}

sealed interface OutboxContent {
    data class Text(val text: String) : OutboxContent {
        override fun toString(): String = "Text(***)"
    }

    data class Voice(val duration: Duration) : OutboxContent

    /** [caption] is often empty. */
    data class Photo(val caption: String) : OutboxContent {
        override fun toString(): String = "Photo(***)"
    }

    /** The offer of a file; its bytes go only when the peer asks (ADR-049). [caption] is often empty. */
    data class File(val name: String, val caption: String) : OutboxContent {
        override fun toString(): String = "File(***)"
    }
}

enum class SendAgainResult {
    Queued,

    /** Delivered meanwhile, deleted, not an own message, or no message of this chat. Nothing changed. */
    NotInOutbox,

    /** Failed and older than [SendAgainLimit]. Nothing changed. */
    TooOld,
}
