package com.yet1other.bit.messaging.group

import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.mesh.wire.GroupMessage

/** What is encrypted: length(2), the inner bytes and zeros, so that the packet has one of three sizes. */
internal object GroupPadding {
    fun pad(inner: ByteArray): ByteArray {
        val size = GroupMessage.CIPHERTEXTS.map { it - ChaChaPoly.TAG_SIZE }.first { inner.size + 2 <= it }
        val out = ByteArray(size)
        out[0] = (inner.size shr 8).toByte()
        out[1] = inner.size.toByte()
        inner.copyInto(out, 2)
        return out
    }

    fun unpad(plaintext: ByteArray): ByteArray? {
        if (plaintext.size < 2) return null
        val size = ((plaintext[0].toInt() and 0xFF) shl 8) or (plaintext[1].toInt() and 0xFF)
        return if (size <= plaintext.size - 2) plaintext.copyOfRange(2, 2 + size) else null
    }
}
