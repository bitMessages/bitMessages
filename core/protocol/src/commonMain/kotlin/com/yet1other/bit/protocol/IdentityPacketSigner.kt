package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.mesh.PacketSigner
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys

/**
 * Signs our broadcasts with the identity signing key of the vault. Only messages that start with
 * [PacketCodec.SIGNATURE_LABEL] (ADR-032): anything else is refused, so it is not a signing oracle.
 */
class IdentityPacketSigner(private val identity: IdentityKeys) : PacketSigner {
    override val self: PeerId = PeerId.of(identity.peerId)

    override fun sign(bytes: ByteArray): ByteArray {
        require(hasPacketLabel(bytes)) { "ADR-032: only packets are signed" }
        return Ed25519.sign(identity.signing.privateKey, bytes)
    }
}
