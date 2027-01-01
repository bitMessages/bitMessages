package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId

/** Makes the packets that start at this phone. Any thread. */
internal class PacketMaker(
    private val self: PeerId,
    private val wall: WallClock,
    private val random: RandomBytes,
    /** Null = this phone cannot broadcast. */
    private val signer: PacketSigner?,
) {
    fun newId(): Long = random.next(Long.SIZE_BYTES).readLongAt(0)

    fun directed(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean = false) =
        MeshPacket(
            type = type,
            initialTtl = MeshPacket.MAX_TTL,
            hops = 0,
            padded = padded,
            fragmentOfSigned = false,
            timestampMs = wall.nowEpochMs(),
            packetId = PacketId(newId()),
            sender = self,
            recipient = to,
            payload = payload,
            signature = null,
        )

    /** A broadcast of what [payload] makes, signed. */
    fun signed(type: PacketType, padded: Boolean = false, payload: (GroupStamp) -> ByteArray): MeshPacket {
        val signer = checkNotNull(signer) { "this router was made without a PacketSigner" }
        val stamp = GroupStamp(self, wall.nowEpochMs(), PacketId(newId()))
        val unsigned =
            MeshPacket(
                type = type,
                initialTtl = MeshPacket.MAX_TTL,
                hops = 0,
                padded = padded,
                fragmentOfSigned = false,
                timestampMs = stamp.timestampMs,
                packetId = stamp.packetId,
                sender = self,
                recipient = null,
                payload = payload(stamp),
                signature = null,
            )
        return unsigned.withSignature(signer.sign(PacketCodec.signedBytes(unsigned)))
    }
}
