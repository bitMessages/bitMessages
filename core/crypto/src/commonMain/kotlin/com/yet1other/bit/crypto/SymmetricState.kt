package com.yet1other.bit.crypto

/**
 * Each state owns the arrays of its keys: they are zeroed as soon as the next ones come. The hash is no secret: a
 * [copy] shares it, as it is replaced and never written to.
 */
internal class SymmetricState
private constructor(
    private val cipher: CipherState,
    private var chainingKey: ByteArray,
    private var hash: ByteArray,
) {
    constructor(protocolName: String) : this(CipherState(), initialHash(protocolName), initialHash(protocolName))

    fun copy(): SymmetricState = SymmetricState(cipher.copy(), chainingKey.copyOf(), hash)

    fun destroy() {
        chainingKey.fill(0)
        cipher.destroy()
    }

    val secrets: List<ByteArray>
        get() = listOfNotNull(chainingKey, cipher.key)

    fun handshakeHash(): ByteArray = hash.copyOf()

    /** The result of a Diffie-Hellman goes with the step. */
    fun mixDh(own: KeyPair, theirs: ByteArray) {
        val shared = X25519.dh(own.privateKey, theirs)
        mixKey(shared)
        shared.fill(0)
    }

    private fun mixKey(inputKeyMaterial: ByteArray) {
        val (ck, tempK) = hkdf2(chainingKey, inputKeyMaterial)
        chainingKey.fill(0)
        chainingKey = ck
        cipher.initializeKey(tempK)
    }

    fun mixHash(data: ByteArray) {
        hash = Sha256.hash(hash + data)
    }

    fun encryptAndHash(plaintext: ByteArray): ByteArray = cipher.encryptWithAd(hash, plaintext).also { mixHash(it) }

    fun decryptAndHash(ciphertext: ByteArray): ByteArray? =
        cipher.decryptWithAd(hash, ciphertext)?.also { mixHash(ciphertext) }

    /** (initiator → responder, responder → initiator). */
    fun split(): Pair<ByteArray, ByteArray> = hkdf2(chainingKey, ByteArray(0))

    private companion object {
        fun initialHash(protocolName: String): ByteArray {
            val name = protocolName.encodeToByteArray()
            return if (name.size <= Sha256.SIZE) name.copyOf(Sha256.SIZE) else Sha256.hash(name)
        }
    }
}
