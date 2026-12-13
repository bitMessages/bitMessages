package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.mesh.PacketSigner
import com.yet1other.bit.mesh.PacketVerifier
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

/** Checks packet signatures and the keys of announces. Never throws on bytes from the air. */
object IdentityPacketVerifier : PacketVerifier {
    override fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray): Boolean =
        hasPacketLabel(signed) && Ed25519.verify(signingKey, signed, signature)

    override fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray): PeerId =
        PeerId(Fingerprint.peerId(Fingerprint.of(noiseStaticKey, signingKey)))
}

private val LABEL = PacketCodec.SIGNATURE_LABEL

private fun hasPacketLabel(bytes: ByteArray): Boolean =
    bytes.size > LABEL.size && LABEL.indices.all { bytes[it] == LABEL[it] }
