package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

data class ReceivedPacket(
    val type: PacketType,
    val sender: PeerId,
    val packetId: PacketId,
    /** 0 = came straight from the sender (nearby). */
    val hops: Int,
    val ingress: LinkId,
    val payload: ByteArray,
    val sentAtEpochMs: Long,
    /** The packet id of every packet that carried it (its fragments; itself when not fragmented). */
    val parts: List<PacketId> = listOf(packetId),
)
