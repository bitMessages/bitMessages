package com.yet1other.bit.crypto

/** What two people compare (ADR-013). Both are the same on the two phones, whoever is "one". */
object VerifyNumbers {
    /**
     * `PBKDF2-HMAC-SHA512(domain ‖ fpLow ‖ fpHigh, salt = V)`, the first 4 bytes as "A7F3", "09C2". Never sent. Slow on
     * purpose: somebody who photographed the QR code has a minute to search keys that give the same 32 bits. Not on the
     * main thread, and only after every cheap check.
     */
    fun checkCode(oneTimeValue: ByteArray, one: ByteArray, other: ByteArray): List<String> {
        require(oneTimeValue.size == VerifyCode.VALUE_SIZE) { "V is 16 bytes" }
        require(one.size == Sha256.SIZE && other.size == Sha256.SIZE) { "whole fingerprints" }
        val (low, high) = if (isLower(one, other)) one to other else other to one
        return hexGroups(pbkdf2Sha512(CODE_DOMAIN + low + high, oneTimeValue, CODE_ITERATIONS).copyOf(4))
    }

    /**
     * 12 groups of 5 digits: the 30 of each person, the lower fingerprint first. Slow on purpose: not on the main
     * thread.
     */
    fun safetyNumber(one: PublicKeys, other: PublicKeys): List<String> {
        val (low, high) = if (isLower(one.fingerprint, other.fingerprint)) one to other else other to one
        return digitsOf(low) + digitsOf(high)
    }

    /** The first 16 bytes of a fingerprint, 8 groups of 4 hex. */
    fun fingerprint(fingerprint: ByteArray): List<String> = hexGroups(fingerprint.copyOf(Fingerprint.SHOWN_SIZE))

    /**
     * `d = SHA-512(d ‖ keys)`, 5 200 times from `d = version ‖ keys`; then 6 times 5 bytes, big-endian, mod 100 000.
     */
    private fun digitsOf(keys: PublicKeys): List<String> {
        val both = keys.noiseKey + keys.signingKey
        var digest = byteArrayOf(SAFETY_VERSION) + both
        repeat(ITERATIONS) { digest = Sha512.hash(digest + both) }
        return List(6) { group ->
            var value = 0L
            for (i in 0 until 5) value = (value shl 8) or (digest[group * 5 + i].toLong() and 0xFF)
            (value % 100_000).toString().padStart(5, '0')
        }
    }

    private fun hexGroups(bytes: ByteArray): List<String> =
        bytes.toList().chunked(2) { pair ->
            pair.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
        }

    /** By the bytes as unsigned numbers. */
    private fun isLower(one: ByteArray, other: ByteArray): Boolean {
        for (i in one.indices) if (one[i] != other[i]) return (one[i].toInt() and 0xFF) < (other[i].toInt() and 0xFF)
        return true
    }

    private val CODE_DOMAIN = "bitmessage/check-code/1".encodeToByteArray()
    private const val CODE_ITERATIONS = 200_000
    private const val SAFETY_VERSION: Byte = 1
    private const val ITERATIONS = 5_200
}
