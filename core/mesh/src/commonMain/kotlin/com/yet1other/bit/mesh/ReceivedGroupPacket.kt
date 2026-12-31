package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.transport.LinkId

/** [frame]: as it came, for whoever hands it on. */
class ReceivedGroupPacket(val packet: MeshPacket, val frame: ByteArray, val ingress: LinkId)
