package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.EdDSA

/** Ed25519 (RFC 8032) signing keys: the identity signing key of ADR-018. */
object Ed25519 {
    const val SIGNATURE_SIZE = 64
    private val eddsa
        get() = platformProvider.get(EdDSA)

    fun generate(): KeyPair {
        val pair = eddsa.keyPairGenerator(EdDSA.Curve.Ed25519).generateKeyBlocking()
        return KeyPair(
            pair.privateKey.encodeToByteArrayBlocking(EdDSA.PrivateKey.Format.RAW),
            pair.publicKey.encodeToByteArrayBlocking(EdDSA.PublicKey.Format.RAW),
        )
    }

    fun keyPair(privateKey: ByteArray): KeyPair {
        val private =
            eddsa
                .privateKeyDecoder(EdDSA.Curve.Ed25519)
                .decodeFromByteArrayBlocking(EdDSA.PrivateKey.Format.RAW, privateKey)
        return KeyPair(privateKey, private.getPublicKeyBlocking().encodeToByteArrayBlocking(EdDSA.PublicKey.Format.RAW))
    }

    fun sign(privateKey: ByteArray, data: ByteArray): ByteArray =
        eddsa
            .privateKeyDecoder(EdDSA.Curve.Ed25519)
            .decodeFromByteArrayBlocking(EdDSA.PrivateKey.Format.RAW, privateKey)
            .signatureGenerator()
            .generateSignatureBlocking(data)

    /** False for a bad signature or a key that does not decode. Never throws. */
    fun verify(publicKey: ByteArray, data: ByteArray, signature: ByteArray): Boolean = runCatching {
        if (publicKey.size != KeyPair.KEY_SIZE || signature.size != SIGNATURE_SIZE) return false
        eddsa
            .publicKeyDecoder(EdDSA.Curve.Ed25519)
            .decodeFromByteArrayBlocking(EdDSA.PublicKey.Format.RAW, publicKey)
            .signatureVerifier()
            .tryVerifySignatureBlocking(data, signature)
    }
        .getOrDefault(false)
}
