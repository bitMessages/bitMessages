package com.yet1other.bit.data.group

import com.yet1other.bit.data.peer.peerOf
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.database.identity.IdentityDao
import com.yet1other.bit.database.identity.OwnProfile
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** This phone as one of the members of a group: your own name and avatar. Null while the keys cannot be read. */
@Inject
internal class OwnPeer(private val vault: KeyVault, private val identities: IdentityDao) {

    fun changes(): Flow<Peer?> = identities.own().map(::peer)

    suspend fun now(): Peer? = peer(identities.own().first())

    private suspend fun peer(own: OwnProfile?): Peer? {
        val keys = (vault.identity() as? KeyVaultResult.Present)?.value ?: return null
        return peerOf(
            id = PeerId.of(keys.peerId).toDomain(),
            received = own?.nickname,
            seed = own?.avatarSeed?.toLong(),
            lastSeen = null,
            known = false,
            blocked = false,
            verified = false,
        )
    }
}
