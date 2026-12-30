package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.crypto.noiseNonce

/**
 * The two chains a member writes with in an epoch (docs/architecture/05-group-packets.md §1): texts, and "what I have".
 */
enum class GroupChain(val code: Int, internal val label: String) {
    Content(0, "content"),
    State(1, "state");

    companion object {
        fun of(code: Int): GroupChain? = entries.firstOrNull { it.code == code }
    }
}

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

/**
 * The key of a chain at [counter], 1 for the first message. Nobody computes back from a step to the one before; so the
 * one before must go, by [destroy]. No two keys share an array, and a destroyed one throws when it is used: zeros must
 * never encrypt.
 */
class ChainKey(val counter: Long, private val key: ByteArray) {
    var isDestroyed = false
        private set

    init {
        require(key.size == GroupEpochKeys.KEY_SIZE && counter in 1..MAX_COUNTER)
    }

    /** The key at a later [counter]; [counter] itself gives a copy of this one. The caller bounds the steps. */
    fun at(counter: Long): ChainKey {
        require(counter >= this.counter)
        var at = encoded()
        for (step in this.counter until counter) {
            val next = Sha256.hmac(at, NEXT)
            at.fill(0)
            at = next
        }
        return ChainKey(counter, at)
    }

    /** The key of the message, for [use] only. */
    internal fun <T> withMessageKey(use: (ByteArray) -> T): T {
        check(!isDestroyed) { "destroyed" }
        val message = Sha256.hmac(key, MESSAGE)
        try {
            return use(message)
        } finally {
            message.fill(0)
        }
    }

    /** For the key store. */
    fun encoded(): ByteArray {
        check(!isDestroyed) { "destroyed" }
        return key.copyOf()
    }

    fun destroy() {
        isDestroyed = true
        key.fill(0)
    }

    override fun toString(): String = "ChainKey(***)"

    companion object {
        /** 4 bytes on the wire, and one more must still be a counter. */
        const val MAX_COUNTER = 0xFFFF_FFFFL
        private val MESSAGE = byteArrayOf(1)
        private val NEXT = byteArrayOf(2)
    }
}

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

/** The part of a packet that everybody sees (§1). */
object GroupOuter {
    const val TAG_SIZE = 8
    const val HEAD_SIZE = 12
    private const val DAY_MS = 86_400_000L

    /** By the day of the packet's own time, so a packet names one tag and members on both sides of midnight agree. */
    fun tag(tagKey: ByteArray, timestampMs: Long): ByteArray =
        Sha256.hmac(tagKey, long(timestampMs.floorDiv(DAY_MS))).copyOf(TAG_SIZE)

    /** Masks [head], and takes the mask off again. */
    fun mask(
        headKey: ByteArray,
        sender: ByteArray,
        timestampMs: Long,
        packetId: ByteArray,
        head: ByteArray,
    ): ByteArray {
        require(head.size == HEAD_SIZE && sender.size == ID_SIZE && packetId.size == ID_SIZE)
        val mask = Sha256.hmac(headKey, sender + long(timestampMs) + packetId)
        return ByteArray(HEAD_SIZE) { (head[it].toInt() xor mask[it].toInt()).toByte() }
    }

    private const val ID_SIZE = 8
}

object GroupIds {
    const val NONCE_SIZE = 16

    /** Names its creator: nobody else can sign a list for it, nor make a group with the id of another one (§4). */
    fun groupId(creatorFingerprint: ByteArray, nonce: ByteArray): ByteArray {
        require(creatorFingerprint.size == GroupEpochKeys.FINGERPRINT_SIZE && nonce.size == NONCE_SIZE)
        return Sha256.hash("bitmessage/group-new/1".encodeToByteArray() + creatorFingerprint + nonce)
            .copyOf(GroupEpochKeys.GROUP_ID_SIZE)
    }
}

private fun int(value: Long): ByteArray {
    require(value in 0..ChainKey.MAX_COUNTER)
    return ByteArray(4) { (value ushr (24 - 8 * it)).toByte() }
}

private fun long(value: Long): ByteArray = ByteArray(8) { (value ushr (56 - 8 * it)).toByte() }
