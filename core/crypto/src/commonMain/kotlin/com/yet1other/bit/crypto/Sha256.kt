package com.yet1other.bit.crypto

import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.SHA256

/** SHA-256 and HMAC-SHA256. */
object Sha256 {
    const val SIZE = 32

    fun hash(data: ByteArray): ByteArray = platformProvider.get(SHA256).hasher().hashBlocking(data)

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        platformProvider
            .get(HMAC)
            .keyDecoder(SHA256)
            .decodeFromByteArrayBlocking(HMAC.Key.Format.RAW, key)
            .signatureGenerator()
            .generateSignatureBlocking(data)
}
