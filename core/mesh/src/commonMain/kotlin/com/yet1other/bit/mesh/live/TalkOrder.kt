package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.call.CallLimits

/**
 * Which of several talks goes first. Every phone comes to the same answer, because it only looks at what the starts
 * say: the earlier one; of those that started together ([CallLimits.LIVE_TOGETHER_MS] from the first) a lot decides,
 * the smallest [digest] of all their ids, sorted, and the own one. So nobody wins each time.
 */
internal class TalkOrder(private val digest: (ByteArray) -> ByteArray) {
    fun first(talks: Collection<KnownTalk>): KnownTalk? {
        val earliest = talks.minOfOrNull { it.start.timestampMs } ?: return null
        val together = talks.filter { it.start.timestampMs - earliest < CallLimits.LIVE_TOGETHER_MS }
        if (together.size == 1) return together.single()
        val ids =
            together.map { it.id.toULong() }.sorted().fold(ByteArray(0)) { all, id -> all + id.toLong().toBytes() }
        return together
            .associateWith { digest(ids + it.id.toBytes()) }
            .entries
            .reduce { a, b ->
                if (isLess(a.value, b.value)) a else b
            }
            .key
    }

    private fun isLess(a: ByteArray, b: ByteArray): Boolean {
        val at = a.indices.firstOrNull { a[it] != b[it] } ?: return true
        return a[at].toUByte() < b[at].toUByte()
    }
}
