package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.transport.PeerId

/**
 * The neighbors that hand over sound with wrong signatures. They check each one before they pass it on, so a wrong one
 * is theirs, and after [CallLimits.LIVE_BAD_SIGNATURES] in a row we ask others for a while.
 */
internal class Distrust {
    private class Record(var wrong: Int, var untilMs: Long)

    private val records = LinkedHashMap<PeerId, Record>()

    fun onRight(neighbor: PeerId) {
        records.remove(neighbor)
    }

    /** True: that was one too many. */
    fun onWrong(neighbor: PeerId, now: Long): Boolean {
        if (neighbor !in records && records.size >= MAX) records.remove(records.keys.first())
        val record = records.getOrPut(neighbor) { Record(0, now) }
        record.wrong++
        if (record.wrong < CallLimits.LIVE_BAD_SIGNATURES) return false
        record.wrong = 0
        record.untilMs = now + CallLimits.LIVE_DISTRUST_MS
        return true
    }

    fun isIgnored(neighbor: PeerId, now: Long): Boolean = records[neighbor]?.let { now < it.untilMs } == true

    private companion object {
        const val MAX = 64
    }
}
