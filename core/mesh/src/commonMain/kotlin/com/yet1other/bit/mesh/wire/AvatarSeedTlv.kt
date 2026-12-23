package com.yet1other.bit.mesh.wire

/**
 * The ANNOUNCE TLV 0x05 (ADR-055 §4): the avatar of the sender, 3 bytes, here in the low 24 bits of an Int. The mesh does
 * not look into them. Optional: absent or of another length means "no choice", never a malformed announce, so a later
 * build may send more.
 */
internal object AvatarSeedTlv {
    const val TYPE = 0x05

    /** [Tlv] rejects the payload when a value is over its limit, so [decode] checks the length afterwards. */
    const val LIMIT = Tlv.MAX_LENGTH

    private const val SIZE = 3

    fun isSeed(bits: Int): Boolean = bits in 0..0xFF_FFFF

    fun encode(bits: Int): ByteArray = ByteArray(SIZE) { i -> (bits ushr (16 - 8 * i)).toByte() }

    fun decode(value: ByteArray?): Int? =
        value?.takeIf { it.size == SIZE }?.fold(0) { acc, byte -> (acc shl 8) or (byte.toInt() and 0xFF) }
}
