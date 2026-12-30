package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.XDH

/** X25519 (RFC 7748) on the platform provider. Blocking calls only: this module has no coroutines. */
object X25519 {
    private val xdh
        get() = platformProvider.get(XDH)

    /** A new key pair from the provider's secure random. */
    fun generate(): KeyPair {
        val pair = xdh.keyPairGenerator(XDH.Curve.X25519).generateKeyBlocking()
        return KeyPair(
            pair.privateKey.encodeToByteArrayBlocking(XDH.PrivateKey.Format.RAW),
            pair.publicKey.encodeToByteArrayBlocking(XDH.PublicKey.Format.RAW),
        )
    }

    fun keyPair(privateKey: ByteArray): KeyPair {
        val private =
            xdh.privateKeyDecoder(XDH.Curve.X25519).decodeFromByteArrayBlocking(XDH.PrivateKey.Format.RAW, privateKey)
        return KeyPair(privateKey, private.getPublicKeyBlocking().encodeToByteArrayBlocking(XDH.PublicKey.Format.RAW))
    }

    /** DH(private, public). Throws for an invalid or low-order public key; callers treat that as a failure. */
    fun dh(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        require(publicKey.size == KeyPair.KEY_SIZE) { "public key is 32 bytes" }
        val private =
            xdh.privateKeyDecoder(XDH.Curve.X25519).decodeFromByteArrayBlocking(XDH.PrivateKey.Format.RAW, privateKey)
        val public =
            xdh.publicKeyDecoder(XDH.Curve.X25519).decodeFromByteArrayBlocking(XDH.PublicKey.Format.RAW, publicKey)
        val shared = public.sharedSecretGenerator().generateSharedSecretToByteArrayBlocking(private)
        check(shared.any { it.toInt() != 0 }) { "low-order point" }
        return shared
    }
}
