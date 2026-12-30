package com.yet1other.bit.crypto

/**
 * Identity fingerprint (ADR-018): `SHA-256("bitmessage/fp/1" ‖ noiseStaticKey ‖ signingKey)`. The first 8 bytes are the
 * `PeerId`; people see the first 16 bytes as 8 groups of 4 hex digits.
 */
object Fingerprint {
    private val DOMAIN = "bitmessage/fp/1".encodeToByteArray()
    const val PEER_ID_SIZE = 8
    const val SHOWN_SIZE = 16

    fun of(noiseStaticKey: ByteArray, signingKey: ByteArray): ByteArray {
        require(noiseStaticKey.size == KeyPair.KEY_SIZE && signingKey.size == KeyPair.KEY_SIZE) { "keys are 32 bytes" }
        return Sha256.hash(DOMAIN + noiseStaticKey + signingKey)
    }

    /** The `PeerId` as a big-endian long (first 8 bytes). */
    fun peerId(fingerprint: ByteArray): Long {
        var value = 0L
        for (i in 0 until PEER_ID_SIZE) value = (value shl 8) or (fingerprint[i].toLong() and 0xFF)
        return value
    }

    /** "3F2A 9C1E 77B0 D45A 0E8C 21F7 B9A3 6D0C". */
    fun display(fingerprint: ByteArray): String =
        fingerprint.copyOf(SHOWN_SIZE).toList().chunked(2).joinToString(" ") { pair ->
            pair.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
        }
}
