package com.yet1other.bit.data.time

import com.yet1other.bit.database.setting.SettingDao
import kotlinx.coroutines.flow.first

/** Up to so much between two sweeps is no jump. */
internal const val STEADY_MS = 2L * 24 * 60 * 60 * 1000

/**
 * Whether the clock moved by at most [STEADY_MS], forward or back, since the last sweep, whose time is under [lastKey].
 * More is a jump: the clock was wrong before or is wrong now, and a stored time cannot be compared with it, however
 * long it then stays. A phone that was off as long looks the same. So does a stored time that cannot be read. The first
 * sweep of all has nothing to compare: there is nothing from before.
 */
internal suspend fun SettingDao.steadySince(lastKey: String, nowMs: Long): Boolean {
    val stored = value(lastKey).first() ?: return true
    val last = stored.toLongOrNull() ?: return false
    return last in nowMs - STEADY_MS..nowMs + STEADY_MS
}
