package com.yet1other.bit.mesh

import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope

/**
 * One router per runtime run, for the identity the vault returned. The `scope` of both methods must run one coroutine
 * at a time (a serial dispatcher such as `limitedParallelism(1)`): the router's state is plain maps that only that
 * serialisation protects (see `DefaultMeshRouter`; review 1.2, R6).
 */
interface MeshRouterFactory {
    /** A router without signing: it cannot [MeshRouter.broadcast] and delivers no broadcast (M1, M2). */
    fun create(self: PeerId, links: LinkManager, scope: CoroutineScope): MeshRouter

    /**
     * A router that signs its broadcasts with [signer] (its `self` is [PacketSigner.self]) and delivers only broadcasts
     * that [verifier] checks and whose announce [gate] accepted (M3).
     */
    fun createSigned(
        signer: PacketSigner,
        verifier: PacketVerifier,
        gate: AnnounceGate,
        links: LinkManager,
        scope: CoroutineScope,
    ): MeshRouter
}
