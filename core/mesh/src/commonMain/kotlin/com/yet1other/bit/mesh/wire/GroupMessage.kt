package com.yet1other.bit.mesh.wire

/**
 * The payload of a GROUP_MESSAGE (docs/architecture/05-group-packets.md §1): [tag] (8), [head] (12, masked),
 * [ciphertext]. Only members can read any of it. The whole packet has one of [SIZES], so relays learn little from its
 * size.
 */
class GroupMessage(val tag: ByteArray, val head: ByteArray, val ciphertext: ByteArray) {
    init {
        require(tag.size == TAG_SIZE && head.size == HEAD_SIZE) { "tag $TAG_SIZE B, head $HEAD_SIZE B" }
        require(ciphertext.size + OUTSIDE in SIZES) { "a packet of $SIZES B" }
    }

    fun encode(): ByteArray = tag + head + ciphertext

    override fun toString(): String = "GroupMessage(${ciphertext.size} B)"

    companion object {
        const val TAG_SIZE = 8
        const val HEAD_SIZE = 12
        val SIZES = listOf(256, 512, MeshPacket.MAX_SIZE)
        private const val OUTSIDE = MeshPacket.BROADCAST_HEADER + MeshPacket.SIGNATURE_SIZE + TAG_SIZE + HEAD_SIZE

        /** The sizes a ciphertext can have. */
        val CIPHERTEXTS = SIZES.map { it - OUTSIDE }

        /** All that a phone can check without knowing the sender: type, flags, no recipient, size. */
        fun isShape(packet: MeshPacket): Boolean =
            packet.type == PacketType.GroupMessage &&
                packet.recipient == null &&
                packet.signature != null &&
                packet.padded &&
                !packet.fragmentOfSigned &&
                packet.encodedSize in SIZES

        /** Of a packet that [isShape]. */
        fun of(packet: MeshPacket): GroupMessage {
            val payload = packet.payload
            return GroupMessage(
                payload.copyOf(TAG_SIZE),
                payload.copyOfRange(TAG_SIZE, TAG_SIZE + HEAD_SIZE),
                payload.copyOfRange(TAG_SIZE + HEAD_SIZE, payload.size),
            )
        }
    }
}
