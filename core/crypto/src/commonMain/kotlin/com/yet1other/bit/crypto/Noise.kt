package com.yet1other.bit.crypto

/** Noise HKDF with two outputs (HMAC-SHA256). */
internal fun hkdf2(chainingKey: ByteArray, inputKeyMaterial: ByteArray): Pair<ByteArray, ByteArray> {
    val temp = Sha256.hmac(chainingKey, inputKeyMaterial)
    val out1 = Sha256.hmac(temp, byteArrayOf(1))
    val second = out1 + byteArrayOf(2)
    val out2 = Sha256.hmac(temp, second)
    temp.fill(0)
    second.fill(0)
    return out1 to out2
}

/** ChaChaPoly nonce in Noise: 32 bits of zeros, then the 64-bit counter little-endian. */
internal fun noiseNonce(n: Long): ByteArray =
    ByteArray(12).also { nonce ->
        for (i in 0 until 8) nonce[4 + i] = (n ushr (8 * i)).toByte()
    }
