package com.yet1other.bit.messaging.inner

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.domain.chat.MessageReactions
import com.yet1other.bit.domain.chat.ReactionEmoji
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.mesh.wire.Tlv.readAll
import com.yet1other.bit.messaging.MessageId
import com.yet1other.bit.protocol.PeerCapabilities
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * Inner payloads (architecture §5.5): a code byte, then TLV. In M2 this is the Noise plaintext; in M1 raw
 * mode it travels as is (ADR-027). M1 has PRIVATE_MESSAGE and DELIVERY_ACK.
 *
 * TLV types (critical ≥ 0x80): PRIVATE_MESSAGE 0x81 messageId(16), 0x82 senderSeq(4), 0x83 sentAt(8),
 * 0x84 text (UTF-8, ≤ 4 096 B), 0x05 replyTo(16, optional), 0x06 readUpTo(16, optional); DELIVERY_ACK 0x81 messageIds
 * (16 × 1..32), 0x06 readUpTo(16, optional).
 *
 * Chat extensions (ADR draft 2026-12-11), sent only to a peer whose handshake announced the feature:
 * READ 0x81 readUpTo(16); TYPING 0x81 state(1: typing, 0: stopped); REACTIONS 0x81 eventId(16), 0x82 target(16), 0x83 version(8), 0x84 emoji list (count(1), then per emoji
 * length(1) + UTF-8; 0..8 distinct, each 1..32 B); DELETE 0x81 eventId(16), 0x82 targets (16 × 1..32). An event
 * id is acked by DELIVERY_ACK like a message id.
 */
sealed interface InnerPayload {
    data class PrivateMessage(
        val messageId: MessageId,
        val senderSeq: Long,
        val sentAtMs: Long,
        val text: String,
        val replyTo: MessageId? = null,
        /** The reader's read mark riding along (see [Read]); null when none is owed. */
        val readUpTo: MessageId? = null,
    ) : InnerPayload

    /**
     * Read receipt: [readUpTo] is the newest message from the receiver that the sender has seen in their chat, so
     * every message of the receiver up to it is read. Not acked end to end: a lost mark is repaired by the next.
     */
    data class Read(val readUpTo: MessageId) : InnerPayload

    /** Typing indicator, direct link only, never stored or resent. [typing] false: the composer was cleared. */
    data class Typing(val typing: Boolean) : InnerPayload

    /**
     * The sender's whole reaction set on [target] (empty: removes them all). The receiver keeps the set with the
     * highest [version] per (target, sender); a lower or equal one is acked and dropped.
     * [skipped]: entries a decoded set had that this build does not know as emoji (ADR-035 amendment); never sent.
     */
    data class Reactions(
        val eventId: MessageId,
        val target: MessageId,
        val version: Long,
        val emoji: List<String>,
        val skipped: Int = 0,
    ) : InnerPayload {
        init {
            require(emoji.size <= MAX_REACTIONS) { "at most $MAX_REACTIONS emoji" }
            require(emoji.distinct().size == emoji.size) { "duplicate emoji" }
            require(emoji.all(ReactionEmoji::isValid)) { "not a reaction emoji" }
        }
    }

    /**
     * Delete for everyone: the sender asks the receiver to remove [targets], messages the sender wrote. The receiver
     * removes only messages it holds from that sender, and remembers the rest so they are not shown if they arrive later.
     */
    data class Delete(val eventId: MessageId, val targets: List<MessageId>) : InnerPayload {
        init {
            require(targets.size in 1..MAX_DELETE_IDS) { "1..32 targets per delete" }
            require(targets.distinct().size == targets.size) { "duplicate target" }
        }
    }

    data class DeliveryAck(val messageIds: List<MessageId>, val readUpTo: MessageId? = null) : InnerPayload {
        init {
            require(messageIds.size in 1..MAX_ACK_IDS) { "1..32 ids per ack" }
        }
    }

    companion object {
        const val PRIVATE_MESSAGE = 0x01
        const val DELIVERY_ACK = 0x02
        const val READ = 0x03
        const val REACTIONS = 0x04
        const val DELETE = 0x09
        const val TYPING = 0x0A
        const val MAX_DELETE_IDS = 32
        /** One rule with the domain: [MessageReactions.MAX_PER_PERSON]. */
        const val MAX_REACTIONS = MessageReactions.MAX_PER_PERSON

        /** The receiver's bound per emoji entry: room for emoji longer than the sender's [ReactionEmoji.MAX_BYTES]. */
        const val MAX_REACTION_ENTRY_BYTES = 64
        const val MAX_TEXT_BYTES = 4_096
        const val MAX_ACK_IDS = 32

        private const val T_ID = 0x81
        private const val T_SEQ = 0x82
        private const val T_SENT_AT = 0x83
        private const val T_TEXT = 0x84
        private const val T_REPLY_TO = 0x05
        private const val T_READ_UP_TO = 0x06
        private const val T_MARK = 0x81
        private const val T_STATE = 0x81
        private const val T_IDS = 0x81
        private const val T_EVENT = 0x81
        private const val T_TARGET = 0x82
        private const val T_VERSION = 0x83
        private const val T_EMOJI = 0x84

        private val messageLimits = mapOf(T_ID to 16, T_SEQ to 4, T_SENT_AT to 8, T_TEXT to MAX_TEXT_BYTES, T_REPLY_TO to 16, T_READ_UP_TO to 16)
        private val ackLimits = mapOf(T_IDS to 16 * MAX_ACK_IDS, T_READ_UP_TO to 16)
        private val readLimits = mapOf(T_MARK to 16)
        private val typingLimits = mapOf(T_STATE to 1)
        private val reactionLimits = mapOf(
            T_EVENT to 16,
            T_TARGET to 16,
            T_VERSION to 8,
            T_EMOJI to 1 + MAX_REACTIONS * (1 + MAX_REACTION_ENTRY_BYTES),
        )
        private val deleteLimits = mapOf(T_EVENT to 16, T_TARGET to 16 * MAX_DELETE_IDS)

        /**
         * The peer capability (handshake CAPABILITIES) an encoded payload needs before it may be sent, or null for one
         * every peer understands or this build does not send as an event.
         */
        fun featureOf(encoded: ByteArray): Int? = when (encoded.firstOrNull()?.toInt()?.and(0xFF)) {
            REACTIONS -> PeerCapabilities.REACTIONS
            DELETE -> PeerCapabilities.DELETE
            READ -> PeerCapabilities.READ
            TYPING -> PeerCapabilities.TYPING
            else -> null
        }

        fun encode(payload: InnerPayload): ByteArray = when (payload) {
            is PrivateMessage -> {
                val text = payload.text.encodeToByteArray()
                require(text.size <= MAX_TEXT_BYTES) { "text over $MAX_TEXT_BYTES B" }
                val tlv = Tlv.Writer()
                    .put(T_ID, payload.messageId.toBytes())
                    .put(T_SEQ, payload.senderSeq.toInt().let { byteArrayOf((it ushr 24).toByte(), (it ushr 16).toByte(), (it ushr 8).toByte(), it.toByte()) })
                    .put(T_SENT_AT, payload.sentAtMs.toBytes())
                    .put(T_TEXT, text)
                payload.replyTo?.let { tlv.put(T_REPLY_TO, it.toBytes()) }
                payload.readUpTo?.let { tlv.put(T_READ_UP_TO, it.toBytes()) }
                byteArrayOf(PRIVATE_MESSAGE.toByte()) + tlv.toByteArray()
            }
            is DeliveryAck -> {
                val ids = Buffer().apply { payload.messageIds.forEach { write(it.toBytes()) } }.readByteArray()
                val tlv = Tlv.Writer().put(T_IDS, ids)
                payload.readUpTo?.let { tlv.put(T_READ_UP_TO, it.toBytes()) }
                byteArrayOf(DELIVERY_ACK.toByte()) + tlv.toByteArray()
            }
            is Read -> byteArrayOf(READ.toByte()) + Tlv.Writer().put(T_MARK, payload.readUpTo.toBytes()).toByteArray()
            is Typing -> byteArrayOf(TYPING.toByte()) +
                Tlv.Writer().put(T_STATE, byteArrayOf(if (payload.typing) 1 else 0)).toByteArray()
            is Reactions -> {
                val list = Buffer().apply {
                    writeByte(payload.emoji.size.toByte())
                    for (emoji in payload.emoji) {
                        val bytes = emoji.encodeToByteArray()
                        writeByte(bytes.size.toByte())
                        write(bytes)
                    }
                }.readByteArray()
                byteArrayOf(REACTIONS.toByte()) + Tlv.Writer()
                    .put(T_EVENT, payload.eventId.toBytes())
                    .put(T_TARGET, payload.target.toBytes())
                    .put(T_VERSION, payload.version.toBytes())
                    .put(T_EMOJI, list)
                    .toByteArray()
            }
            is Delete -> {
                val ids = Buffer().apply { payload.targets.forEach { write(it.toBytes()) } }.readByteArray()
                byteArrayOf(DELETE.toByte()) + Tlv.Writer()
                    .put(T_EVENT, payload.eventId.toBytes())
                    .put(T_TARGET, ids)
                    .toByteArray()
            }
        }

        /** Unknown codes are [Decoded.Malformed]; the caller drops and counts them. */
        fun decode(bytes: ByteArray): Decoded<InnerPayload> = decodeTotal(bytes) {
            when (u8("inner code")) {
                PRIVATE_MESSAGE -> {
                    val fields = readAll(messageLimits)
                    val id = fields.exact(T_ID, 16)
                    val seq = fields.exact(T_SEQ, 4)
                    val sentAt = fields.exact(T_SENT_AT, 8)
                    val text = fields[T_TEXT] ?: malformed("no text")
                    val replyTo = fields[T_REPLY_TO]?.also { if (it.size != 16) malformed("replyTo size") }
                    val readUpTo = fields[T_READ_UP_TO]?.also { if (it.size != 16) malformed("readUpTo size") }
                    val textString = text.decodeToString()
                    if (!textString.encodeToByteArray().contentEquals(text)) malformed("text not UTF-8")
                    PrivateMessage(
                        messageId = MessageId.of(id),
                        senderSeq = ((seq[0].toLong() and 0xFF) shl 24) or ((seq[1].toLong() and 0xFF) shl 16) or
                            ((seq[2].toLong() and 0xFF) shl 8) or (seq[3].toLong() and 0xFF),
                        sentAtMs = sentAt.readLongAt(0),
                        text = textString,
                        replyTo = replyTo?.let(MessageId::of),
                        readUpTo = readUpTo?.let(MessageId::of),
                    )
                }
                DELIVERY_ACK -> {
                    val fields = readAll(ackLimits)
                    val ids = fields[T_IDS] ?: malformed("no ids")
                    if (ids.isEmpty() || ids.size % 16 != 0) malformed("ids size")
                    val readUpTo = fields[T_READ_UP_TO]?.also { if (it.size != 16) malformed("readUpTo size") }
                    DeliveryAck(
                        (0 until ids.size / 16).map { MessageId.of(ids.copyOfRange(it * 16, it * 16 + 16)) },
                        readUpTo?.let(MessageId::of),
                    )
                }
                READ -> Read(MessageId.of(readAll(readLimits).exact(T_MARK, 16)))
                TYPING -> when (readAll(typingLimits).exact(T_STATE, 1)[0].toInt()) {
                    1 -> Typing(true)
                    0 -> Typing(false)
                    else -> malformed("typing state")
                }
                REACTIONS -> {
                    val fields = readAll(reactionLimits)
                    val event = fields.exact(T_EVENT, 16)
                    val target = fields.exact(T_TARGET, 16)
                    val version = fields.exact(T_VERSION, 8).readLongAt(0)
                    val entries = emojiList(fields[T_EMOJI] ?: malformed("no emoji list"))
                    if (entries.size > MAX_REACTIONS || entries.distinct().size != entries.size) malformed("emoji list")
                    // A newer build may know more emoji: the rest of its set counts, and the event is acked.
                    val emoji = entries.filter(ReactionEmoji::isValid)
                    Reactions(MessageId.of(event), MessageId.of(target), version, emoji, skipped = entries.size - emoji.size)
                }
                DELETE -> {
                    val fields = readAll(deleteLimits)
                    val event = fields.exact(T_EVENT, 16)
                    val ids = fields[T_TARGET] ?: malformed("no targets")
                    if (ids.isEmpty() || ids.size % 16 != 0) malformed("targets size")
                    val targets = (0 until ids.size / 16).map { MessageId.of(ids.copyOfRange(it * 16, it * 16 + 16)) }
                    if (targets.distinct().size != targets.size) malformed("duplicate target")
                    Delete(MessageId.of(event), targets)
                }
                else -> malformed("inner code")
            }
        }

        /** count(1), then count × (length(1) + UTF-8), nothing after. */
        private fun emojiList(bytes: ByteArray): List<String> {
            if (bytes.isEmpty()) malformed("emoji count")
            val count = bytes[0].toInt() and 0xFF
            val out = ArrayList<String>(count)
            var at = 1
            repeat(count) {
                if (at >= bytes.size) malformed("emoji cut")
                val length = bytes[at].toInt() and 0xFF
                if (length !in 1..MAX_REACTION_ENTRY_BYTES || at + 1 + length > bytes.size) malformed("emoji length")
                val raw = bytes.copyOfRange(at + 1, at + 1 + length)
                val text = raw.decodeToString()
                if (!text.encodeToByteArray().contentEquals(raw)) malformed("emoji not UTF-8")
                out += text
                at += 1 + length
            }
            if (at != bytes.size) malformed("emoji list trailing bytes")
            return out
        }

        private fun Map<Int, ByteArray>.exact(type: Int, size: Int): ByteArray {
            val value = this[type] ?: malformed("missing tlv $type")
            if (value.size != size) malformed("tlv $type size")
            return value
        }
    }
}
