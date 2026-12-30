package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.Sha256

/**
 * What the 32 random bytes of an epoch give (§2, HKDF-SHA256). [tagKey] and [headKey] stay for the epoch; the first
 * chain keys are taken once for each member, and then this object is [destroy]ed and the epoch's key goes. [keyCheck]
 * is public: the creator signs it with the list.
 */
class GroupEpochKeys private constructor(private val prk: ByteArray) {
    private var isDestroyed = false
    val tagKey: ByteArray = expand("tag".encodeToByteArray())
    val headKey: ByteArray = expand("head".encodeToByteArray())
    val keyCheck: ByteArray = expand("check".encodeToByteArray()).copyOf(KEY_CHECK_SIZE)

    fun firstKey(chain: GroupChain, index: Int, fingerprint: ByteArray): ChainKey {
        check(!isDestroyed) { "destroyed" }
        require(index in 0..MAX_INDEX && fingerprint.size == FINGERPRINT_SIZE)
        return ChainKey(1, expand(chain.label.encodeToByteArray() + index.toByte() + fingerprint))
    }

    /** One block of HKDF-Expand. */
    private fun expand(info: ByteArray): ByteArray = Sha256.hmac(prk, info + 1)

    /** Zeroes what every key of the epoch comes from. [tagKey] and [headKey] stay: the epoch uses them. */
    fun destroy() {
        isDestroyed = true
        prk.fill(0)
    }

    override fun toString(): String = "GroupEpochKeys(***)"

    companion object {
        const val KEY_SIZE = 32
        const val GROUP_ID_SIZE = 16
        const val FINGERPRINT_SIZE = 32
        const val KEY_CHECK_SIZE = 8
        const val MAX_INDEX = 254

        fun of(groupId: ByteArray, epoch: Long, key: ByteArray): GroupEpochKeys {
            require(groupId.size == GROUP_ID_SIZE && key.size == KEY_SIZE)
            return GroupEpochKeys(Sha256.hmac("bitmessage/group/1".encodeToByteArray() + groupId + int(epoch), key))
        }
    }
}

internal fun int(value: Long): ByteArray {
    require(value in 0..ChainKey.MAX_COUNTER)
    return ByteArray(4) { (value ushr (24 - 8 * it)).toByte() }
}
