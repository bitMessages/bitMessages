package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.PeerId

/** What the header of a packet will say: the masked part inside depends on it. */
class GroupStamp(val sender: PeerId, val timestampMs: Long, val packetId: PacketId)
