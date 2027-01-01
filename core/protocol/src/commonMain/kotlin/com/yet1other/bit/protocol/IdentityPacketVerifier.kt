package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.mesh.PacketVerifier
import com.yet1other.bit.transport.PeerId

/** Checks packet signatures and the keys of announces. Never throws on bytes from the air. */
object IdentityPacketVerifier : PacketVerifier {
    override fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray): Boolean =
        hasPacketLabel(signed) && Ed25519.verify(signingKey, signed, signature)

    override fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray): PeerId =
        PeerId(Fingerprint.peerId(Fingerprint.of(noiseStaticKey, signingKey)))

    override fun digest(bytes: ByteArray): ByteArray = Sha256.hash(bytes)
}
