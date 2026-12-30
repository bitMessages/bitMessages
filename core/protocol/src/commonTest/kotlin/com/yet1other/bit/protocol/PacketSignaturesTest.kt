package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.IdentityProof
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The known answers were made outside this code (Python `cryptography` 46, OpenSSL): the identity with the Ed25519 seed
 * 00..1f and the X25519 private key 20..3f, and its signatures over one ANNOUNCE without an avatar and one with it (TLV
 * 0x05, ADR-055).
 */
class PacketSignaturesTest {
    private val keys =
        IdentityKeys(
            noiseStatic = X25519.keyPair(ByteArray(32) { (32 + it).toByte() }),
            signing = Ed25519.keyPair(ByteArray(32) { it.toByte() }),
        )
    private val signer = IdentityPacketSigner(keys)
    private val verifier = IdentityPacketVerifier
    private val signed = signedAnnounce(avatarSeed = null)

    private fun signedAnnounce(avatarSeed: Int?) =
        PacketCodec.signedBytes(
            MeshPacket(
                type = PacketType.Announce,
                initialTtl = 7,
                hops = 0,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = 1_800_000_000_000,
                packetId = PacketId(0x0102030405060708),
                sender = PeerId.of(keys.peerId),
                recipient = null,
                payload = Announce("Alex", keys.noiseStatic.publicKey, keys.signing.publicKey, 7, avatarSeed).encode(),
                signature = null,
            ),
        )

    private val signature = KNOWN_SIGNATURE.hexToByteArray()

    private fun verify(key: ByteArray = keys.signing.publicKey, bytes: ByteArray = signed, sig: ByteArray = signature) =
        verifier.verify(key, bytes, sig)

    @Test
    fun theKnownAnswer() {
        assertEquals(KNOWN_SIGNED, signed.toHexString())
        assertTrue(verify())
        assertEquals("6a3fd3365aa5e8dd", signer.self.toBytes().toHexString())
        assertEquals(signer.self, verifier.peerIdOf(keys.noiseStatic.publicKey, keys.signing.publicKey))
    }

    @Test
    fun theKnownAnswerWithAnAvatar() {
        val withAvatar = signedAnnounce(avatarSeed = 0x100501)
        assertEquals(
            KNOWN_SIGNED.replace("6a3fd3365aa5e8dd0050", "6a3fd3365aa5e8dd0055") + "0503100501",
            withAvatar.toHexString(),
        )
        assertTrue(verify(bytes = withAvatar, sig = KNOWN_AVATAR_SIGNATURE.hexToByteArray()))
        assertFalse(verify(bytes = withAvatar), "the signature without it")
        assertFalse(
            verify(bytes = signedAnnounce(0x100502), sig = KNOWN_AVATAR_SIGNATURE.hexToByteArray()),
            "another avatar",
        )
    }

    @Test
    fun whatTheSignerSignsVerifies() {
        // CryptoKit's Ed25519 is randomized, so the signature bytes are not compared on iOS.
        val made = signer.sign(signed)
        assertEquals(64, made.size)
        assertTrue(verify(sig = made))
    }

    @Test
    fun theSignerRefusesAnythingWithoutThePacketLabel() {
        val label = PacketCodec.SIGNATURE_LABEL
        val refused =
            listOf(
                ByteArray(0),
                label,
                label.copyOf(label.size - 1),
                signed.copyOfRange(label.size, signed.size),
                byteArrayOf(0) + signed,
                signed.flip(0),
                signed.flip(label.size - 1),
                "bitmessage/pkt/2".encodeToByteArray() + ByteArray(40),
                "bitmessage/bind/1".encodeToByteArray() + ByteArray(32),
            )
        for (bytes in refused) assertFailsWith<IllegalArgumentException> { signer.sign(bytes) }
    }

    @Test
    fun aForgedOrAlteredPacketDoesNotVerify() {
        for (at in signed.indices) assertFalse(verify(bytes = signed.flip(at)), "byte $at")
        for (at in signature.indices) assertFalse(verify(sig = signature.flip(at)), "signature byte $at")
        assertFalse(verify(bytes = signed.copyOf(signed.size - 1)), "truncated packet")
        assertFalse(verify(key = Ed25519.generate().publicKey), "another key")
    }

    @Test
    fun badSizesAreFalseNotAnException() {
        assertFalse(verify(sig = ByteArray(0)))
        assertFalse(verify(sig = signature.copyOf(63)))
        assertFalse(verify(sig = signature + 0))
        assertFalse(verify(key = ByteArray(31)))
        assertFalse(verify(key = ByteArray(32)))
    }

    @Test
    fun aSignatureOfAnotherKindIsNotAPacketSignature() {
        val hash = ByteArray(32) { 9 }
        val bind = IdentityProof.sign(keys.signing.privateKey, hash)
        assertFalse(
            verify(bytes = "bitmessage/bind/1".encodeToByteArray() + hash, sig = bind),
            "valid, but not a packet",
        )
        assertFalse(verify(bytes = PacketCodec.SIGNATURE_LABEL + hash, sig = bind))
        assertFalse(IdentityProof.verify(keys.signing.publicKey, signed, signature))
    }

    @Test
    fun otherKeysNameAnotherPeer() {
        val other = X25519.generate().publicKey
        assertFalse(verifier.peerIdOf(other, keys.signing.publicKey) == signer.self)
        assertFalse(verifier.peerIdOf(keys.noiseStatic.publicKey, other) == signer.self)
        assertContentEquals(keys.peerId, signer.self.toBytes())
    }

    private companion object {
        const val KNOWN_SIGNED =
            "6269746d6573736167652f706b742f31010102000001a3185c500001020304050607086a3fd3365aa5e8dd0050" +
                "0104416c65788220358072d6365880d1aeea329adf9121383851ed21a28e3b75e965d0d2cd166254" +
                "832003a107bff3ce10be1d70dd18e74bc09967e4d6309ba50d5f1ddc8664125531b8040400000007"
        const val KNOWN_AVATAR_SIGNATURE =
            "10576a22b501b9140440b19f024286291c4922d3f53cfa5e81f87efdbc4f0e7a" +
                "e5a7f3eb1bd5f03c5192518b800f9cc1636210cf07582ba542679d82b6dc7507"
        const val KNOWN_SIGNATURE =
            "48f1c5e0e60c58d1a52110df7090e3c8dadf4e9aea8c6faec4d2150238e08528" +
                "2692f4e0805b4ac35c456333cfa85bd44974006cf0e2cb54845de651df1a360e"
    }
}
