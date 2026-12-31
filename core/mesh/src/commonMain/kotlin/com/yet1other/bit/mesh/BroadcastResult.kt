package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.LinkId

sealed interface BroadcastResult {
    /** Queued on [links] (every Ready link whose queue took it) as the one packet [packetId]. */
    data class Sent(val packetId: PacketId, val links: List<LinkId>) : BroadcastResult

    /** No Ready link: nobody nearby to hear it. */
    data object NoNeighbors : BroadcastResult

    /** Every Ready link's broadcast queue was full. */
    data object Backpressure : BroadcastResult
}
