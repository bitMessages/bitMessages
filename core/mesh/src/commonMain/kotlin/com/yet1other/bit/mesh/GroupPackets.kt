package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * GROUP_MESSAGE (docs/architecture/05-group-packets.md §1) at the router. It relays them as LIVE_MESSAGEs and knows
 * nothing of groups: a phone that is in none passes them on all the same.
 */
interface GroupPackets {
    /**
     * Those that passed the same checks as a LIVE_MESSAGE ([MeshRouter.broadcasts]), never our own. The router does not
     * wait for a collector: with more than [WAITING] of them behind, one is lost and counted
     * ([MeshCounters.groupPacketsDropped]).
     */
    val groupPackets: Flow<ReceivedGroupPacket>
        get() = emptyFlow()

    /** Signs what [payload] makes and queues it on every Ready link, as [MeshRouter.broadcast]. */
    fun broadcastGroup(payload: (GroupStamp) -> GroupMessage): BroadcastResult = BroadcastResult.NoNeighbors

    companion object {
        const val WAITING = 256
    }
}

/** What the header of a packet will say: the masked part inside depends on it. */
class GroupStamp(val sender: PeerId, val timestampMs: Long, val packetId: PacketId)

/** [frame]: as it came, for whoever hands it on. */
class ReceivedGroupPacket(val packet: MeshPacket, val frame: ByteArray, val ingress: LinkId)

/**
 * The packet that another member handed over in a session. Checked as the router checks one from the air, but for its
 * time and for having been here before. [signingKey]: of the packet's sender, null when that is nobody we know. Null:
 * not one, or not signed by that sender.
 */
fun PacketVerifier.groupPacket(frame: ByteArray, signingKey: (MeshPacket) -> ByteArray?): MeshPacket? {
    val packet = (PacketCodec.decode(frame) as? Decoded.Ok)?.value?.takeIf(GroupMessage::isShape) ?: return null
    val key = signingKey(packet) ?: return null
    return packet.takeIf { isSignedBy(key, it) }
}

/** The one check of a packet's signature. An unsigned packet is signed by nobody. */
fun PacketVerifier.isSignedBy(signingKey: ByteArray, packet: MeshPacket): Boolean =
    packet.signature?.let { verify(signingKey, PacketCodec.signedBytes(packet), it) } == true
