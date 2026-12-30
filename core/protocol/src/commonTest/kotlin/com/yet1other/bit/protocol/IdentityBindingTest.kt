package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.IdentityProof
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** ADR-029: what message 2 must prove, and the forgeries it must refuse. */
class IdentityBindingTest {

    private class Identity(val static: KeyPair = X25519.generate(), val signing: KeyPair = Ed25519.generate()) {
        val peerId = PeerId(Fingerprint.peerId(Fingerprint.of(static.publicKey, signing.publicKey)))
    }

    /** What the initiator reads as message 2, with the responder's payload made from h by [payloadFor]. */
    private class Message2(
        val remoteStatic: ByteArray,
        val payload: ByteArray,
        val hashBeforePayload: ByteArray,
        val writerHash: ByteArray,
    )

    private fun message2(responder: Identity, payloadFor: (ByteArray) -> ByteArray): Message2 {
        val initiator = NoiseXxHandshake(NoiseRole.Initiator, X25519.generate(), SessionManager.PROLOGUE)
        val respond = NoiseXxHandshake(NoiseRole.Responder, responder.static, SessionManager.PROLOGUE)
        respond.readMessage(
            assertIs<HandshakeStep.Write>(initiator.writeMessage(X25519.generate()) { ByteArray(0) }).message,
        )
        var writerHash = ByteArray(0)
        val m2 =
            assertIs<HandshakeStep.Write>(
                respond.writeMessage(X25519.generate()) { h ->
                    writerHash = h
                    payloadFor(h)
                },
            )
        val read = assertIs<HandshakeStep.Read>(initiator.readMessage(m2.message))
        return Message2(initiator.remoteStaticKey!!, read.payload, read.hashBeforePayload, writerHash)
    }

    private fun payload(signing: KeyPair, signature: ByteArray) =
        HandshakePayload(SessionManager.PROTOCOL_VERSION, signing.publicKey, signature).encode()

    @Test
    fun anHonestPayloadProvesThePeerId() {
        val bob = Identity()
        val m = message2(bob) { h -> payload(bob.signing, IdentityProof.sign(bob.signing.privateKey, h)) }

        val proven = assertNotNull(IdentityBinding.prove(bob.peerId, m.remoteStatic, m.payload, m.hashBeforePayload))
        assertEquals(bob.peerId, proven.peer)
    }

    @Test
    fun aValidSignatureByKeyAOverStaticKeyBIsRefused() {
        // Mallory runs the handshake with Bob's static key B but signs with her own key A, claiming Bob's PeerId.
        // The signature is valid (A signed this very handshake), but fingerprint(B, A) is not Bob's PeerId.
        val bob = Identity()
        val malloryKeyA = Ed25519.generate()
        val m = message2(bob) { h -> payload(malloryKeyA, IdentityProof.sign(malloryKeyA.privateKey, h)) }

        assertEquals(
            true,
            IdentityProof.verify(
                malloryKeyA.publicKey,
                m.hashBeforePayload,
                HandshakePayload.decode(m.payload)!!.bindSignature,
            ),
        )
        assertNull(IdentityBinding.prove(bob.peerId, m.remoteStatic, m.payload, m.hashBeforePayload))
    }

    @Test
    fun aPayloadCopiedFromAnotherSessionWithAnotherStaticKeyIsRefused() {
        // Carol's honest payload from her own handshake, replayed by a phone with a different static key
        // that claims Carol's PeerId: the signature covers the other handshake's hash.
        val carol = Identity()
        val carolsPayload =
            message2(carol) { h -> payload(carol.signing, IdentityProof.sign(carol.signing.privateKey, h)) }.payload
        val impostor = Identity()
        val m = message2(impostor) { carolsPayload }

        assertNull(IdentityBinding.prove(carol.peerId, m.remoteStatic, m.payload, m.hashBeforePayload))
        assertNull(IdentityBinding.prove(impostor.peerId, m.remoteStatic, m.payload, m.hashBeforePayload))
    }

    @Test
    fun aSignatureWithoutTheDomainPrefixIsRefused() {
        val bob = Identity()
        val m = message2(bob) { h -> payload(bob.signing, Ed25519.sign(bob.signing.privateKey, h)) }

        assertNull(IdentityBinding.prove(bob.peerId, m.remoteStatic, m.payload, m.hashBeforePayload))
    }
}
