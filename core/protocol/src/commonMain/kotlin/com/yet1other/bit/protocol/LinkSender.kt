package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.MeshSendResult
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

/**
 * Sends a directed packet on one given link only: an answer to a handshake request goes back the way the request came,
 * never on every link. [SessionManager]'s default is `MeshRouter.sendDirected(..., via)`, which answers NoRoute when
 * [via] is no longer Ready; tests put a fake mesh here.
 */
fun interface LinkSender {
    fun send(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId): MeshSendResult
}
