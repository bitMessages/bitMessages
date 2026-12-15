package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The peer directory of one hop, until the mesh has the real one (M3 step 3.4): Nearby with a Ready link. A peer whose
 * link went is not named at all: one hop cannot tell "no path" (out of range, Ruslan 2026-12-15) from a path over
 * relays, so [SessionManager] goes by the authenticated packets of the peer instead.
 */
class LinkPeerDirectory(
    neighborLinks: StateFlow<Map<PeerId, LinkId>>,
    scope: CoroutineScope,
) : PeerDirectory {
    override val reachability: StateFlow<Map<PeerId, Reachability>> =
        neighborLinks.map { links -> links.mapValues { Reachability.Nearby } }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())
}
