package com.yet1other.bit.messaging.voice

import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.messaging.inner.InnerPayload

/**
 * A voice note's content in parts (draft ADR-040 amendment 1). The content is Opus frames, each `len(1) ‖ frame`
 * with len 1..255; a part holds whole frames, at most [InnerPayload.MAX_PART_BYTES], so every part plays alone.
 */
object VoiceParts {

    /**
     * How long a voice note is sent: its Outbox period (ADR-025, 72 h). Past it the sender closes the note's open
     * entries and shows it as not delivered. The receiver waits as long for the parts, from its message's arrival;
     * then the note is broken until the sender sends it again, and a part that comes later is not stored and not acked.
     */
    val PERIOD_MS: Long = OutboxTimeLimit.inWholeMilliseconds

    /** How often the runtime closes the texts and notes past their period; it does at each start too. */
    const val EXPIRY_CHECK_MS = 5 * 60_000L

    /**
     * The parts of [content] in order, or null when it is empty, is not whole frames, or needs more than
     * [InnerPayload.MAX_PARTS] parts.
     */
    fun split(content: ByteArray): List<ByteArray>? {
        if (content.isEmpty()) return null
        val parts = mutableListOf<ByteArray>()
        var start = 0
        var at = 0
        while (at < content.size) {
            val len = content[at].toInt() and 0xFF
            if (len == 0 || at + 1 + len > content.size) return null
            val end = at + 1 + len
            if (end - start > InnerPayload.MAX_PART_BYTES) {
                parts += content.copyOfRange(start, at)
                start = at
            }
            at = end
        }
        parts += content.copyOfRange(start, content.size)
        return parts.takeIf { it.size <= InnerPayload.MAX_PARTS }
    }

    /** The frames of a part or of the whole content, or null when it is not whole frames. */
    fun frames(content: ByteArray): List<ByteArray>? {
        val frames = mutableListOf<ByteArray>()
        var at = 0
        while (at < content.size) {
            val len = content[at].toInt() and 0xFF
            if (len == 0 || at + 1 + len > content.size) return null
            frames += content.copyOfRange(at + 1, at + 1 + len)
            at += 1 + len
        }
        return frames
    }
}
