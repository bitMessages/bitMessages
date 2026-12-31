package com.yet1other.bit.domain.live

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
