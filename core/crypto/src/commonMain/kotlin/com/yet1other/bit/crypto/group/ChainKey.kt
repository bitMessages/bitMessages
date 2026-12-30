package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.Sha256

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
