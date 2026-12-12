package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.mesh.wire.Announce
import kotlinx.coroutines.flow.first

/**
 * `announceSeq` (ADR-033 §2): `max(last + 1, seconds since 2026-01-01 UTC)`, stored before the announce that carries it
 * is sent. So it only grows, across restarts and clock changes; a crash in between skips a number. With the stored
 * value lost, the clock still puts it above the old ones. One caller at a time.
 */
internal class AnnounceSequence(private val settings: SettingDao, private val wall: WallClock) {
    private var last: Long? = null

    suspend fun next(): Long {
        val before = last ?: settings.value(KEY).first()?.toLongOrNull() ?: -1
        // A clock before 2026 or past 2162 has no 4-byte value: count on from the last one.
        val now = ((wall.nowEpochMs() - EPOCH_MS) / 1_000).takeIf { it in 0..<Announce.MAX_SEQ } ?: 0
        val next = maxOf(before + 1, now)
        settings.put(KEY, next.toString())
        last = next
        return next
    }

    companion object {
        /** The row of the `setting` table. */
        const val KEY = "announce_seq"

        /** 2026-01-01T00:00:00Z. */
        const val EPOCH_MS = 1_767_225_600_000L
    }
}
