package com.yet1other.bit.mesh

import com.yet1other.bit.transport.PeerId

/**
 * Hands mesh the local identity for signed broadcasts without exposing the private key (architecture §2.2). Implemented
 * on the protocol side over the identity signing key (Ed25519). Called on the caller's thread of
 * [MeshRouter.broadcast]; must not block for long and must not suspend.
 */
interface PacketSigner {
    /** Our `PeerId`: the first 8 bytes of our fingerprint (ADR-018). Every packet we sign names it as sender. */
    val self: PeerId

    /**
     * A 64-byte Ed25519 signature over [bytes] ([com.yet1other.bit.mesh.wire.PacketCodec.signedBytes]). ADR-032:
     * [bytes] always start with `"bitmessage/pkt/1"`; the implementation refuses (throws) anything else, so this is not
     * a general signing oracle on the identity key.
     */
    fun sign(bytes: ByteArray): ByteArray
}
