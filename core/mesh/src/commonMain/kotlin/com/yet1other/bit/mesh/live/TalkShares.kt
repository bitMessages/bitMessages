package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.transport.PeerId

/** How long each phone talked lately, so that one does not hold the floor: this phone's own turns too. */
internal class TalkShares {
    private class Turn(val fromMs: Long, val toMs: Long)

    /** Least recently heard first. */
    private val turns = LinkedHashMap<PeerId, List<Turn>>()

    fun add(speaker: PeerId, fromMs: Long, toMs: Long) {
        val before = turns.remove(speaker).orEmpty().filter { it.toMs + CallLimits.LIVE_SHARE_WINDOW_MS > toMs }
        if (turns.size >= MAX_SPEAKERS) turns.remove(turns.keys.first())
        turns[speaker] = before + Turn(fromMs, toMs)
    }

    fun left(speaker: PeerId, now: Long): Long =
        CallLimits.LIVE_SHARE_MS -
            turns[speaker]
                .orEmpty()
                .filter { it.toMs + CallLimits.LIVE_SHARE_WINDOW_MS > now }
                .sumOf {
                    it.toMs - it.fromMs
                }

    /** From when [speaker] may talk again: after the pause, and with at least a second of the share left. */
    fun freeAt(speaker: PeerId): Long {
        val all = turns[speaker].orEmpty()
        val afterPause = (all.lastOrNull() ?: return 0).toMs + CallLimits.LIVE_PAUSE_MS
        if (left(speaker, afterPause) >= LEAST_MS) return afterPause
        return all.map { it.toMs + CallLimits.LIVE_SHARE_WINDOW_MS }.first { left(speaker, it) >= LEAST_MS }
    }

    private companion object {
        const val MAX_SPEAKERS = 256
        const val LEAST_MS = 1_000L
    }
}
