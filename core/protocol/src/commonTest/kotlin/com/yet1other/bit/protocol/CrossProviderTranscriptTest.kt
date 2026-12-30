package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.IdentityProof
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.OpenResult
import com.yet1other.bit.crypto.TransportCipher
import com.yet1other.bit.crypto.X25519
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Cross-provider transcript (M2 exit criterion): a handshake with fixed keys, recorded on the JVM (JDK + BouncyCastle)
 * on 2026-12-01. On every platform the same inputs must give the same bytes, and the signatures of either provider must
 * verify on both. CryptoKit randomizes Ed25519 signatures, so the writers here use the recorded signatures;
 * [IOS_SIGNATURE] was made by CryptoKit on the iOS simulator.
 */
class CrossProviderTranscriptTest {
    private val initiatorStatic = X25519.keyPair(ByteArray(32) { (it + 1).toByte() })
    private val responderStatic = X25519.keyPair(ByteArray(32) { (it + 101).toByte() })
    private val initiatorSigning = Ed25519.keyPair(ByteArray(32) { (it + 51).toByte() })
    private val responderSigning = Ed25519.keyPair(ByteArray(32) { (it + 151).toByte() })
    private val initiatorEphemeral = X25519.keyPair(ByteArray(32) { (it + 201).toByte() })
    private val responderEphemeral = X25519.keyPair(ByteArray(32) { (it * 3 + 7).toByte() })

    @Test
    fun theRecordedHandshakeAndTransportAreReproducedAndVerified() {
        val initiator = NoiseXxHandshake(NoiseRole.Initiator, initiatorStatic, SessionManager.PROLOGUE)
        val responder = NoiseXxHandshake(NoiseRole.Responder, responderStatic, SessionManager.PROLOGUE)

        val m1 = assertIs<HandshakeStep.Write>(initiator.writeMessage(initiatorEphemeral) { ByteArray(0) })
        assertEquals(M1, m1.message.hex())
        assertIs<HandshakeStep.Read>(responder.readMessage(m1.message))

        val m2 =
            assertIs<HandshakeStep.Write>(
                responder.writeMessage(responderEphemeral) {
                    HandshakePayload(1, responderSigning.publicKey, R_SIG.unhex()).encode()
                },
            )
        assertEquals(M2, m2.message.hex())
        val r2 = assertIs<HandshakeStep.Read>(initiator.readMessage(m2.message))
        assertTrue(
            IdentityProof.verify(responderSigning.publicKey, r2.hashBeforePayload, R_SIG.unhex()),
            "JVM signature here",
        )

        val m3 =
            assertIs<HandshakeStep.Write>(
                initiator.writeMessage(initiatorEphemeral) {
                    HandshakePayload(1, initiatorSigning.publicKey, I_SIG.unhex()).encode()
                },
            )
        assertEquals(M3, m3.message.hex())
        val r3 = assertIs<HandshakeStep.Read>(responder.readMessage(m3.message))
        assertTrue(IdentityProof.verify(initiatorSigning.publicKey, r3.hashBeforePayload, I_SIG.unhex()))
        assertEquals(HANDSHAKE_HASH, m3.result!!.handshakeHash.hex())
        assertEquals(HANDSHAKE_HASH, r3.result!!.handshakeHash.hex())

        val t1 = TransportCipher(m3.result!!.keys).seal(TransportPadding.pad("hello".encodeToByteArray()).first)
        val t2 = TransportCipher(r3.result!!.keys).seal(TransportPadding.pad("hi back".encodeToByteArray()).first)
        assertEquals(T1, t1.hex())
        assertEquals(T2, t2.hex())
        val opened = assertIs<OpenResult.Ok>(TransportCipher(r3.result!!.keys).open(T1.unhex()))
        assertEquals("hello", TransportPadding.unpad(opened.plaintext)!!.decodeToString())
    }

    @Test
    fun signaturesOfEitherProviderVerifyHere() {
        val data = "bitmessage/bind/1".encodeToByteArray() + ByteArray(32) { 9 }
        assertTrue(Ed25519.verify(responderSigning.publicKey, data, JVM_SIGNATURE.unhex()), "JDK + BouncyCastle")
        assertTrue(Ed25519.verify(responderSigning.publicKey, data, IOS_SIGNATURE.unhex()), "CryptoKit")
        assertTrue(!Ed25519.verify(initiatorSigning.publicKey, data, IOS_SIGNATURE.unhex()))
    }

    private companion object {
        const val M1 = "4c29f4996985e80d247e80b70303824592ff9fbad74904ea7c3d2bda24e51c12"
        const val M2 =
            "5dcf0d8a6a6141364cb5fd97e47c753e6f3fc72acc1550ed38a51cd9274a8d37cd6139e6da80be30673baa35670c121135c0c8692d782903b3654e93ca35e705eb397c66495547a8edec0fd8230c6c21c8d1e11b03ac5949c7965042b813462711f92222d28f557de48332d929ee0e118842ef422ed4a590e4968626e0a5953212953767e3a6fe227368908aa4ac9cec540e688ce10f8994197bda44e0b404f34caecd176476accd0147d30e6b8288b981f1d137c93e2a680425850eecc473b3b5b4dbebd730bf"
        const val M3 =
            "86268190bd4fad40ad3171ff27f46ead9ffd32246bbd47f0d7f224efade74d5db366872d0bb8e3865f1248206cc9f18e467e9aa83a8255a29638b1e67664ba0b0fb6bddc547bcf56a05ce8c76ccd6ca1716a150950a631d5f9e1f2040604ebf70272db918f820f3822ca738413e52ae4ed60fd53960e5efeab81e3ab44b47eeb32c3d9af0fa03d626e515f23ac1e6ce148f4b0190ec6e467596721f96fc7fa9a09aa139192d817"
        const val R_SIG =
            "67f7c0d74a652068c00c8d80fb6bdb924a96f332c98e84feb334245e2dbc2fc37516334f3f83d960f00014ef10a26a6a96b82608a3e8423f104c81e9ed961104"
        const val I_SIG =
            "b3a885d0bb65d83a3bf12fa5d837dbdc189aa3a1545a05462d3662688f93002583cdbc24ee2ab64277593f41924e567b7178aa734eccb409152361c980ef860f"
        const val HANDSHAKE_HASH = "2913a82ec97a2d49900317fe1279ffdae5011e045e8dce54c8940bf623177f3f"
        const val T1 =
            "000000000000000061b17483ca738702abb83c97e5be76146d38de6145c9de8a950273f07b2c04967d5614b28727fa561bb42be501360b3c5c9a687f4be370ea79778757496a11fc341987788cc83d95960abd813612113f4a1749348708e33aa5579798e3493565546043feada28b8e9d60ebec1ffd6a090010486027e43ec5415356f49f10e6ba3a79fb6cf50ca581067701525d90906b0d6c74eb42c9a3f21288b779524c09d53b4e3407675ad86b2dd0e7ec6a8d421e1f31f97faedca56d95ae7a74bbc9979da0fca0f3965fdd9abeb04242ee0ec05717c9"
        const val T2 =
            "0000000000000000239e734b6589cfe203c974101c9488165ba37c36bb54967fa03fa9d3d9cc2d5b8b38de981b75acece6d9a970ba4119c0708e974a83db46d72e4585853237aa6f2d4d4b7b9b6bc2adbc43026f3349aea29c57519e0c4c44e6fe4f965b2466d1481a997596953fa865fe3492371a98969ddf4152b8598ee8e8377024192147adcba4a303f0151a4949fa225472ce06e04adc559439bcea732c2e017ae9aeb2e5b769747c5d860db3c84999a21894c7ea4397ebbaab21ae76167f2fdf79214b852c50fe163e86c824ee184ab1fc8da8d7f7efcf"

        /** IdentityProof.sign(responder signing key, 32 × 0x09), JDK + BouncyCastle. */
        const val JVM_SIGNATURE =
            "1a49afdbb820cd7a6eca439af4da09ebbf6a11c9a3cf07d2ec3588b911b1b0c8e45de1e7af5408c8a59e82a3c4858d161b57b779d7bfd98032c65b2c06f4d408"

        /** The same, made by CryptoKit on the iOS simulator (randomized: differs from the JVM one). */
        const val IOS_SIGNATURE =
            "5d4c4eed731c3707339bf5bc2565976a734ffe4790b9bfafb2d7c74ffaee6d9d9b7d149c1e65648f554f8a5b817262d4a1efc856e507334518a5cfc2725ef703"

        fun ByteArray.hex() = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

        fun String.unhex() = ByteArray(length / 2) { i -> substring(2 * i, 2 * i + 2).toInt(16).toByte() }
    }
}
