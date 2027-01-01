package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.call.ReplayWindow
import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.PeerId

/**
 * Encrypts what this phone says to [peer] in the call [talkId], and opens what it hears (ADR-047 §4). Each direction
 * has its own random key, used in this call only, so the number of a frame is its nonce and never comes again. The keys
 * belong to this object: [close] zeroes them.
 */
internal class TalkCipher(
    private val talkId: Long,
    private val self: PeerId,
    private val peer: PeerId,
    private val ownKey: ByteArray,
    private val theirKey: ByteArray,
) {
    private var next = 0L
    private val window = ReplayWindow()
    private var closed = false

    /** Null after the last number, or after [close]. */
    fun seal(plain: ByteArray): TalkFrame? {
        if (closed || next > LAST) return null
        val seq = next++
        return TalkFrame(talkId, seq.toInt(), ChaChaPoly.seal(ownKey, nonce(seq), ad(self, peer, seq), plain))
    }

    /** Null: not of this call, not from [peer], changed on the way, or heard before. */
    fun open(frame: TalkFrame): ByteArray? {
        val seq = frame.seq.toUInt().toLong()
        if (closed || frame.talkId != talkId || !window.isNew(seq)) return null
        val plain = ChaChaPoly.open(theirKey, nonce(seq), ad(peer, self, seq), frame.sealed) ?: return null
        // Only a frame that is really from the peer moves the window.
        window.add(seq)
        return plain
    }

    fun close() {
        closed = true
        ownKey.fill(0)
        theirKey.fill(0)
    }

    private fun nonce(seq: Long) = ByteArray(NONCE - Long.SIZE_BYTES) + seq.toBytes()

    private fun ad(from: PeerId, to: PeerId, seq: Long) =
        from.toBytes() + to.toBytes() + talkId.toBytes() + seq.toBytes().copyOfRange(4, 8)

    private companion object {
        const val NONCE = 12
        const val LAST = 0xFFFF_FFFFL
    }
}
