package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.crypto.noiseNonce

/**
 * Who writes in which epoch: part of the additional data of every message, so that a ciphertext opens in one place
 * only.
 */
class GroupSender(groupId: ByteArray, epoch: Long, index: Int, fingerprint: ByteArray) {
    init {
        require(
            groupId.size == GroupEpochKeys.GROUP_ID_SIZE &&
                fingerprint.size == GroupEpochKeys.FINGERPRINT_SIZE &&
                index in 0..GroupEpochKeys.MAX_INDEX,
        )
    }

    private val start =
        "bitmessage/group-msg/1".encodeToByteArray() + groupId + int(epoch) + index.toByte() + fingerprint
    private val idStart = "bitmessage/group-id/1".encodeToByteArray() + groupId + int(epoch) + fingerprint

    fun seal(chain: GroupChain, key: ChainKey, plaintext: ByteArray): ByteArray = key.withMessageKey {
        ChaChaPoly.seal(it, noiseNonce(key.counter), start + chain.code.toByte() + int(key.counter), plaintext)
    }

    /** Null when it does not open. */
    fun open(chain: GroupChain, key: ChainKey, ciphertext: ByteArray): ByteArray? = key.withMessageKey {
        ChaChaPoly.open(it, noiseNonce(key.counter), start + chain.code.toByte() + int(key.counter), ciphertext)
    }

    /**
     * The id of the message whose first part has [counter]: the same on every phone, and nobody can take another one's.
     */
    fun messageId(counter: Long): ByteArray = Sha256.hash(idStart + int(counter)).copyOf(MESSAGE_ID_SIZE)

    override fun toString(): String = "GroupSender(***)"

    private companion object {
        const val MESSAGE_ID_SIZE = 16
    }
}
