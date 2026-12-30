package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatCapabilities

/** Text rules shared by the composer (enable Send) and the sender (reject). Architecture §5.8: 4 096 B UTF-8. */
object MessageText {
    const val MAX_BYTES = 4_096

    /**
     * The text to send, or null when there is nothing to send or it is over [maxBytes]
     * ([ChatCapabilities.maxTextBytes]).
     */
    fun normalize(raw: String, maxBytes: Int = MAX_BYTES): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.encodeToByteArray().size > maxBytes) return null
        return text
    }
}
