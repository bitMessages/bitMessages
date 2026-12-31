package com.yet1other.bit.messaging.group

import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** What one run of the mesh gives the groups. [reachable]: over any number of hops. */
internal class GroupRun(
    val session: SessionLayer,
    val mesh: MeshRouter,
    val reachable: StateFlow<Set<PeerId>>,
    val scope: CoroutineScope,
)
