package com.yet1other.bit.crypto

/**
 * The avatar of a peer that picked none (ADR-055 §3): a shape and a color from the `PeerId`, so every phone draws the
 * same one before it has heard an announce. And that of a group whose creator chose none (§9).
 */
object DefaultAvatar {
    private val DOMAIN = "bitmessage/avatar/1".encodeToByteArray()

    private val GROUP_DOMAIN = "bitmessage/avatar/group/1".encodeToByteArray()

    /** Never changes, also when there are more shapes: else everybody's default would change. */
    private const val SHAPES = 80

    /** The first 8 colors are soft, the next 8 the same hues, deep. */
    private const val HUES = 8

    /** Groups take any color; never changes either. */
    private const val GROUP_COLORS = 28

    /** The 3-byte avatar seed of [peerId] (big-endian, as [Fingerprint.peerId] gives it) in the low 24 bits. */
    fun seed(peerId: Long): Int {
        val id = ByteArray(Fingerprint.PEER_ID_SIZE) { i -> (peerId ushr (56 - 8 * i)).toByte() }
        val hash = Sha256.hash(DOMAIN + id)
        val shape = hash.u16(0) % SHAPES
        val color = (id[0].toInt() and 0xFF) % HUES + HUES * (hash[2].toInt() and 1)
        return (shape shl 8) or color
    }

    fun groupSeed(groupId: ByteArray): Int {
        require(groupId.size == GROUP_ID_SIZE) { "a group id is 16 bytes" }
        val hash = Sha256.hash(GROUP_DOMAIN + groupId)
        return ((hash.u16(0) % SHAPES) shl 8) or (hash.u16(2) % GROUP_COLORS)
    }

    private fun ByteArray.u16(at: Int) = (this[at].toInt() and 0xFF) * 256 + (this[at + 1].toInt() and 0xFF)

    private const val GROUP_ID_SIZE = 16
}
