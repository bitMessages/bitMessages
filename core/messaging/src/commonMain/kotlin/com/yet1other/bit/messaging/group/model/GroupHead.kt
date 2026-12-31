package com.yet1other.bit.messaging.group.model

import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.messaging.group.u32
import com.yet1other.bit.messaging.group.u32At

/** The masked part of the packet. [lacks]: who a repeat is for, up to [MAX_LACKS]. */
internal class GroupHead(val chain: GroupChain, val counter: Long, val lacks: List<Int> = emptyList()) {
    init {
        require(counter in 1..ChainKey.MAX_COUNTER && lacks.size <= MAX_LACKS)
    }

    fun encode(): ByteArray =
        byteArrayOf(chain.code.toByte()) +
            u32(counter) +
            ByteArray(MAX_LACKS) { (lacks.getOrNull(it) ?: NOBODY).toByte() }

    companion object {
        const val MAX_LACKS = 7
        private const val NOBODY = 0xFF

        /** Null: a chain this version does not know, or no counter. */
        fun decode(bytes: ByteArray): GroupHead? {
            require(bytes.size == GroupOuter.HEAD_SIZE)
            val chain = GroupChain.of(bytes[0].toInt() and 0xFF) ?: return null
            val counter = bytes.u32At(1).takeIf { it > 0 } ?: return null
            return GroupHead(
                chain,
                counter,
                (5 until bytes.size).map { bytes[it].toInt() and 0xFF }.filter { it != NOBODY },
            )
        }
    }
}
