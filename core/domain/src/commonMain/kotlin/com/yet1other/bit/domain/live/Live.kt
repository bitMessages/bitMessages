package com.yet1other.bit.domain.live

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.MessageKey
import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * A peer as the Live area knows them: the hex of the fingerprint of the key that signs their LIVE_MESSAGEs
 * (ADR-011, ADR-018). Opaque to the UI.
 */
@Serializable
@JvmInline
value class PeerKey(val value: String)

/**
 * Who wrote a Live entry, from the sender's signed ANNOUNCE. [colorIndex]: fingerprint[0] mod 8, as for your own
 * identity (C1). [fingerprintSuffix]: the first 4 hex digits of the fingerprint, upper case ("B71C"); the UI
 * decides when to show it. Verified comes with M5.
 */
data class LiveAuthor(
    val peer: PeerKey,
    val nickname: String,
    val colorIndex: Int,
    val fingerprintSuffix: String,
)

/** One line of the Live area, oldest first. [key] is unique across messages and events. */
sealed interface LiveEntry {
    val key: MessageKey
    val at: Instant

    /** A Live message. [author] null = you. A broadcast has no delivery status. */
    data class Message(
        override val key: MessageKey,
        override val at: Instant,
        val author: LiveAuthor?,
        val text: String,
        val replyTo: MessageKey?,
    ) : LiveEntry

    /** "Alex joined the area": the first announce from a peer after they were out of the area. */
    data class Joined(
        override val key: MessageKey,
        override val at: Instant,
        val author: LiveAuthor,
    ) : LiveEntry

    /** "You left the area at 14:40": the in-area count fell to 0. */
    data class YouLeft(
        override val key: MessageKey,
        override val at: Instant,
    ) : LiveEntry
}

/** [inArea]: other phones in the area now (M3 phase 1: direct links only). 0 = out of the area, sending off. */
data class LiveArea(val inArea: Int)

/**
 * The Live area beside its chat, as [com.yet1other.bit.domain.saved.SavedMessagesRepository] for Saved messages. Its lines
 * and sending go through [com.yet1other.bit.domain.chat.ChatRepository] with [chat]'s id (ADR-044 §8). It replaces
 * [LiveRepository], [LiveEntry], [LiveAuthor] and [PeerKey], which go with `feature:live`.
 */
interface LiveAreaRepository {
    /** The Live area's chat; made on first use. */
    suspend fun chat(): ChatId

    /** For the row on Chats. */
    val area: Flow<LiveArea>
}

sealed interface LiveSendResult {
    /** Signed and handed to the mesh; it is in [LiveRepository.entries] then. Never in the Outbox (ADR-011). */
    data object Sent : LiveSendResult

    /** Empty, or over [LiveText.MAX_BYTES]. */
    data object Invalid : LiveSendResult

    /** No link took the message: [LiveArea.inArea] is 0, or still counts a peer whose link was lost under 10 s ago. */
    data object OutOfArea : LiveSendResult
}

/** The public Live area (C5): signed, not encrypted (ADR-011). History per the "Live area history" setting. */
interface LiveRepository {
    val area: Flow<LiveArea>

    /** The kept history, oldest first; emits again after every change. */
    fun entries(): Flow<List<LiveEntry>>

    suspend fun send(text: String, replyTo: MessageKey?): LiveSendResult
}

/** Live text rules shared by the composer (enable Send) and the sender (reject). §5.8: one packet, 500 B UTF-8. */
object LiveText {
    const val MAX_BYTES = 500

    /** The text to send, or null when there is nothing to send or it is too long. */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.encodeToByteArray().size > MAX_BYTES) return null
        return text
    }
}
