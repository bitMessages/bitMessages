package com.yet1other.bit.crypto

/**
 * What the QR code of verification holds (ADR-013): `ver(1) noiseKey(32) signingKey(32) V(16) signature(64)`, as text
 * `BM1:` and Base45. The signature of the signing key covers a domain string of its own and everything before it.
 * [oneTimeValue] is the V of the check code.
 */
class VerifyCode(val noiseKey: ByteArray, val signingKey: ByteArray, val oneTimeValue: ByteArray) {
    val fingerprint: ByteArray = Fingerprint.of(noiseKey, signingKey)

    /** Never in a log: V proves that somebody saw the screen. */
    override fun toString(): String = "VerifyCode(***)"

    companion object {
        const val VALUE_SIZE = 16
        private const val VERSION: Byte = 1
        private const val PREFIX = "BM1:"
        private const val SIGNATURE_SIZE = 64
        private const val SIGNED_SIZE = 1 + 2 * KeyPair.KEY_SIZE + VALUE_SIZE
        private const val SIZE = SIGNED_SIZE + SIGNATURE_SIZE
        private const val TEXT_SIZE = PREFIX.length + SIZE / 2 * 3 + SIZE % 2 * 2
        private val DOMAIN = "bitmessage/verify/1".encodeToByteArray()

        fun text(noiseKey: ByteArray, signing: KeyPair, oneTimeValue: ByteArray): String {
            require(noiseKey.size == KeyPair.KEY_SIZE && oneTimeValue.size == VALUE_SIZE) {
                "a key of 32 bytes and a value of 16"
            }
            val signed = byteArrayOf(VERSION) + noiseKey + signing.publicKey + oneTimeValue
            return PREFIX + Base45.encode(signed + Ed25519.sign(signing.privateKey, DOMAIN + signed))
        }

        /**
         * Null for everything [text] of this version did not make, a signature that does not fit included. Any text is
         * safe to pass.
         */
        fun read(text: String): VerifyCode? {
            // The length first: a scanned text can be long, and nothing of it is worth a look then.
            if (text.length != TEXT_SIZE || !text.startsWith(PREFIX)) return null
            val bytes = Base45.decode(text.substring(PREFIX.length)) ?: return null
            if (bytes.size != SIZE || bytes[0] != VERSION) return null
            val signed = bytes.copyOf(SIGNED_SIZE)
            val noiseKey = signed.copyOfRange(1, 33)
            val signingKey = signed.copyOfRange(33, 65)
            if (!Ed25519.verify(signingKey, DOMAIN + signed, bytes.copyOfRange(SIGNED_SIZE, SIZE))) return null
            return VerifyCode(noiseKey, signingKey, signed.copyOfRange(65, SIGNED_SIZE))
        }
    }
}
