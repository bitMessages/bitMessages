package com.yet1other.bit.database.message.model

/** A place in the display order of a chat (§6.3). It holds also when its message is gone. */
class MessagePlace(val sortKey: Long, val senderSeq: Long, val messageId: ByteArray) {
    companion object {
        /** Before every message, and after every message. A message id has 16 bytes. */
        val FIRST = MessagePlace(Long.MIN_VALUE, Long.MIN_VALUE, ByteArray(0))
        val LAST = MessagePlace(Long.MAX_VALUE, Long.MAX_VALUE, ByteArray(17) { -1 })
    }
}
