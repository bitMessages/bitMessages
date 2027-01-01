package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkNonces
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlinx.coroutines.CoroutineScope

/** Builds the session layer of one runtime run, for the identity the vault returned. */
fun interface SessionLayerFactory {
    fun create(identity: IdentityKeys, mesh: MeshRouter, scope: CoroutineScope): SessionLayer

    /**
     * [directory]: who can be reached, so when a session ends. [known]: the user wrote to this peer (any thread), so
     * strangers never take its place. [nonces]: those of a Ready link, null while it is not one. [own]: what this phone
     * tells every peer that it can. A factory without this one has sessions with neighbors only.
     */
    fun create(
        identity: IdentityKeys,
        mesh: MeshRouter,
        scope: CoroutineScope,
        directory: PeerDirectory,
        known: (PeerId) -> Boolean,
        nonces: (LinkId) -> LinkNonces?,
        own: PeerCapabilities,
    ): SessionLayer = create(identity, mesh, scope)
}
