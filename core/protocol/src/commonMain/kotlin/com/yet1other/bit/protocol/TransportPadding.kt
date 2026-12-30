package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.TransportCipher
import com.yet1other.bit.mesh.wire.MeshPacket

/**
 * NOISE_TRANSPORT padding (ADR-029): plaintext = `length(2) ‖ inner ‖ zeros`, the zeros making the whole mesh packet
 * 256, 512 or 1 024 bytes, the smallest that fits. A payload too large for one packet is not padded.
 */
internal object TransportPadding {
    private val SIZES = intArrayOf(256, 512, MeshPacket.MAX_SIZE)
    private const val LENGTH = 2

    /** Directed header + explicit nonce + tag + length prefix. */
    const val OVERHEAD = MeshPacket.DIRECTED_HEADER + TransportCipher.NONCE_SIZE + ChaChaPoly.TAG_SIZE + LENGTH

    /** (plaintext to seal, whether zeros were added). */
    fun pad(inner: ByteArray): Pair<ByteArray, Boolean> {
        require(inner.size <= 0xFFFF) { "inner payload too large" }
        val target = SIZES.firstOrNull { OVERHEAD + inner.size <= it }
        val padding = if (target == null) 0 else target - OVERHEAD - inner.size
        val out = ByteArray(LENGTH + inner.size + padding)
        out[0] = (inner.size ushr 8).toByte()
        out[1] = inner.size.toByte()
        inner.copyInto(out, LENGTH)
        return out to (padding > 0)
    }

    fun unpad(plaintext: ByteArray): ByteArray? {
        if (plaintext.size < LENGTH) return null
        val length = ((plaintext[0].toInt() and 0xFF) shl 8) or (plaintext[1].toInt() and 0xFF)
        if (length > plaintext.size - LENGTH) return null
        return plaintext.copyOfRange(LENGTH, LENGTH + length)
    }
}
