package com.yet1other.bit.mesh.di

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.mesh.AnnounceGate
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.MeshRouterFactory
import com.yet1other.bit.mesh.PacketSigner
import com.yet1other.bit.mesh.PacketVerifier
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope

@Inject
internal class DefaultMeshRouterFactory(
    private val clock: MonotonicClock,
    private val wall: WallClock,
    private val random: RandomBytes,
) : MeshRouterFactory {
    override fun create(self: PeerId, links: LinkManager, scope: CoroutineScope): MeshRouter =
        DefaultMeshRouter(self, links, scope, clock, wall, random)

    override fun createSigned(
        signer: PacketSigner,
        verifier: PacketVerifier,
        gate: AnnounceGate,
        links: LinkManager,
        scope: CoroutineScope,
    ): MeshRouter = DefaultMeshRouter(signer.self, links, scope, clock, wall, random, signer, verifier, gate)
}
