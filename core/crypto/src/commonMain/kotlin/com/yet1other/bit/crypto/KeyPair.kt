package com.yet1other.bit.crypto

/** A raw key pair: 32-byte private and public keys (X25519 or Ed25519). */
class KeyPair(val privateKey: ByteArray, val publicKey: ByteArray) {
    init {
        require(privateKey.size == KEY_SIZE && publicKey.size == KEY_SIZE) { "keys are 32 bytes" }
    }

    /** Never prints key material (architecture §9.2). */
    override fun toString(): String = "KeyPair(***)"

    companion object {
        const val KEY_SIZE = 32
    }
}
