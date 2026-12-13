package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.isReachable
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

/**
 * The peer directory of one hop, until the mesh has the real one (M3 step 3.4): Nearby with a Ready link, out of range
 * without. It keeps the last [MAX_GONE] peers that left.
 */
class LinkPeerDirectory(
    neighborLinks: StateFlow<Map<PeerId, LinkId>>,
    scope: CoroutineScope,
    nowEpochMs: () -> Long,
) : PeerDirectory {
    override val reachability: StateFlow<Map<PeerId, Reachability>> =
        neighborLinks.runningFold(emptyMap<PeerId, Reachability>()) { before, links ->
            val gone = LinkedHashMap<PeerId, Reachability>()
            before.forEach { (peer, was) -> if (!was.isReachable && peer !in links) gone[peer] = was }
            before.forEach { (peer, was) ->
                if (was.isReachable && peer !in links) gone[peer] = Reachability.OutOfRange(nowEpochMs())
            }
            gone.keys.take((gone.size - MAX_GONE).coerceAtLeast(0)).forEach(gone::remove)
            gone + links.mapValues { Reachability.Nearby }
        }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    companion object {
        const val MAX_GONE = 256
    }
}
