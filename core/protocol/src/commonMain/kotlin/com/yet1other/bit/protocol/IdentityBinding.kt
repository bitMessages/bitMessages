package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.IdentityProof
import com.yet1other.bit.transport.PeerId

/**
 * ADR-029: the payload of handshake message 2 or 3 proves the sender's `PeerId`.
 * 1. The bind signature, made with the payload's signing key over `"bitmessage/bind/1" ‖ h` (h = the handshake hash
 *    right before this payload), verifies: the signer took part in this very handshake. h already contains the sender's
 *    static key (the `s` token hashes it), so the signature covers it.
 * 2. SHA-256(`"bitmessage/fp/1"` ‖ static key ‖ signing key) starts with the claimed `PeerId`.
 */
internal object IdentityBinding {
    fun prove(
        sender: PeerId,
        remoteStatic: ByteArray,
        payloadBytes: ByteArray,
        hashBeforePayload: ByteArray,
    ): EstablishedPeer? {
        val payload = HandshakePayload.decode(payloadBytes) ?: return null
        if (payload.protocolVersion != SessionManager.PROTOCOL_VERSION) return null
        if (!IdentityProof.verify(payload.signingKey, hashBeforePayload, payload.bindSignature)) return null
        val fingerprint = Fingerprint.of(remoteStatic, payload.signingKey)
        if (PeerId(Fingerprint.peerId(fingerprint)) != sender) return null
        return EstablishedPeer(
            sender,
            fingerprint,
            remoteStatic,
            payload.signingKey,
            capabilities = payload.capabilities,
        )
    }
}
