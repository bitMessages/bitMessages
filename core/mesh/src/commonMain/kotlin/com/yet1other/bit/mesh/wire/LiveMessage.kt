package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.mesh.wire.Tlv.readAll

/**
 * The payload of a LIVE_MESSAGE packet (architecture §5.5, ADR-011): public, signed, not encrypted.
 *
 * TLV: 0x81 messageId (16), 0x82 text (1..500 B UTF-8), 0x03 replyTo (16, optional). The text fits one packet (§5.8),
 * so a live message is never fragmented. An empty text is malformed: no sender produces one (`LiveText.normalize`).
 */
class LiveMessage(
    val messageId: ByteArray,
    val text: String,
    val replyTo: ByteArray?,
) : SignedBroadcast {
    override val type: PacketType
        get() = PacketType.LiveMessage

    init {
        require(messageId.size == ID_SIZE) { "message id is $ID_SIZE bytes" }
        require(text.isNotEmpty() && text.encodeToByteArray().size <= MAX_TEXT_BYTES) { "text is 1..$MAX_TEXT_BYTES B" }
        require(replyTo == null || replyTo.size == ID_SIZE) { "replyTo is $ID_SIZE bytes" }
    }

    override fun encode(): ByteArray =
        Tlv.Writer()
            .apply {
                put(MESSAGE_ID, messageId)
                put(TEXT, text.encodeToByteArray())
                replyTo?.let { put(REPLY_TO, it) }
            }
            .toByteArray()

    override fun equals(other: Any?): Boolean =
        other is LiveMessage &&
            messageId.contentEquals(other.messageId) &&
            text == other.text &&
            (replyTo?.contentEquals(other.replyTo ?: return false) ?: (other.replyTo == null))

    override fun hashCode(): Int = messageId.contentHashCode()

    /** No text: logs may print it. */
    override fun toString(): String = "LiveMessage(text=${text.length} chars, reply=${replyTo != null})"

    companion object {
        const val MESSAGE_ID = 0x81
        const val TEXT = 0x82
        const val REPLY_TO = 0x03

        const val ID_SIZE = 16
        const val MAX_TEXT_BYTES = 500

        private val LIMITS = mapOf(MESSAGE_ID to ID_SIZE, TEXT to MAX_TEXT_BYTES, REPLY_TO to ID_SIZE)

        fun decode(bytes: ByteArray): Decoded<LiveMessage> =
            decodeTotal(bytes) {
                val tlv = readAll(LIMITS)
                val id = tlv[MESSAGE_ID] ?: malformed("missing message id")
                val text = tlv[TEXT] ?: malformed("missing text")
                if (text.isEmpty()) malformed("empty text")
                LiveMessage(
                    messageId = id.exactly(ID_SIZE, "message id"),
                    text = utf8(text, "text"),
                    replyTo = tlv[REPLY_TO]?.exactly(ID_SIZE, "replyTo"),
                )
            }
    }
}
