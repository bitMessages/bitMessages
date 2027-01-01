package com.yet1other.bit.messaging.inner

/** The key that an encoded inner payload can carry: of an epoch of a group, of one direction of a call. */
internal object KeyInPayload {
    private const val SIZE = 32

    /** Where the value of TLV [type], is in an encoded payload; null: nowhere, or broken. */
    fun at(bytes: ByteArray, type: Int): Int? {
        fun u8(index: Int) = bytes[index].toInt() and 0xFF
        var next = 1
        while (next + 2 < bytes.size) {
            val found = u8(next)
            var length = u8(next + 1)
            next += 2
            if (length and 0x80 != 0) length = (length and 0x7F) or (u8(next++) shl 7)
            if (found == type) return next.takeIf { length == SIZE && next + length <= bytes.size }
            next += length
        }
        return null
    }

    /**
     * The key in [bytes], and the payload with zeros in its place: the buffers that decode it go back to a pool with
     * what was in them. Changes nothing in [bytes].
     */
    fun apart(bytes: ByteArray): Pair<ByteArray, ByteArray?> {
        val at = GroupPayload.keyAt(bytes) ?: CallPayload.keyAt(bytes) ?: return bytes to null
        val key = bytes.copyOfRange(at, at + SIZE)
        return bytes.copyOf().also { it.fill(0, at, at + key.size) } to key
    }

    /** Zeroes an encoded payload that can have a key in it, also a broken one. */
    fun forget(bytes: ByteArray) {
        GroupPayload.forget(bytes)
        CallPayload.forget(bytes)
    }
}
