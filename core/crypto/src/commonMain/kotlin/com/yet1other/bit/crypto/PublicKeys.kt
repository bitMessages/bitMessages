package com.yet1other.bit.crypto

/** The two public keys that are a person (ADR-018). */
class PublicKeys(val noiseKey: ByteArray, val signingKey: ByteArray) {
    val fingerprint: ByteArray = Fingerprint.of(noiseKey, signingKey)
}
