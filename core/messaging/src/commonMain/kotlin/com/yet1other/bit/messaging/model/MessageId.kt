package com.yet1other.bit.messaging.model

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.toBytes

/** The 16-byte end-to-end message id, stable across retries (ADR-009). Never logged. */
data class MessageId(val hi: Long, val lo: Long) {
    fun toBytes(): ByteArray = hi.toBytes() + lo.toBytes()

    companion object {
        const val SIZE = 16

        fun of(bytes: ByteArray): MessageId {
            require(bytes.size == SIZE) { "message id is 16 bytes" }
            return MessageId(bytes.readLongAt(0), bytes.readLongAt(8))
        }
    }
}
