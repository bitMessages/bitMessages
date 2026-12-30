package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.Sha256

/** The part of a packet that everybody sees (§1). */
object GroupOuter {
    const val TAG_SIZE = 8
    const val HEAD_SIZE = 12
    private const val DAY_MS = 86_400_000L

    /** By the day of the packet's own time, so a packet names one tag and members on both sides of midnight agree. */
    fun tag(tagKey: ByteArray, timestampMs: Long): ByteArray =
        Sha256.hmac(tagKey, long(timestampMs.floorDiv(DAY_MS))).copyOf(TAG_SIZE)

    /** Masks [head], and takes the mask off again. */
    fun mask(
        headKey: ByteArray,
        sender: ByteArray,
        timestampMs: Long,
        packetId: ByteArray,
        head: ByteArray,
    ): ByteArray {
        require(head.size == HEAD_SIZE && sender.size == ID_SIZE && packetId.size == ID_SIZE)
        val mask = Sha256.hmac(headKey, sender + long(timestampMs) + packetId)
        return ByteArray(HEAD_SIZE) { (head[it].toInt() xor mask[it].toInt()).toByte() }
    }

    private const val ID_SIZE = 8
}

private fun long(value: Long): ByteArray = ByteArray(8) { (value ushr (56 - 8 * it)).toByte() }
