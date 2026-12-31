package com.yet1other.bit.data.live

import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.domain.settings.model.LiveHistory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class LiveRetentionTest {

    private val dao = FakeLiveDao()
    private val retention = LiveRetention(dao, FakeSettingDao())

    private suspend fun insert(n: Int, atMs: Long) {
        dao.insert(
            NewLiveEntry(ByteArray(16) { n.toByte() }, null, null, LiveKind.TEXT, "text $n", null, atMs, null),
            atMs,
        )
    }

    private suspend fun bodies() = dao.entries().first().map { it.body }

    @Test
    fun theDefaultIsClearOnLeave() = runTest {
        assertEquals(LiveHistory.ClearOnLeave, retention.history.first())
    }

    @Test
    fun theSweepDropsWhatIsOlderThanOneDay() = runTest {
        val now = 10 * LiveRetention.KEEP_MS
        insert(1, now - LiveRetention.KEEP_MS - 1)
        insert(2, now - LiveRetention.KEEP_MS)
        insert(3, now)

        retention.sweep(now)

        assertEquals(listOf("text 2", "text 3"), bodies())
    }

    @Test
    fun theSweepForgetsSeenIdsAfter30MinutesOnly() = runTest {
        val now = 10 * LiveRetention.KEEP_MS
        insert(1, now - LiveRetention.SEEN_MS - 1)
        insert(2, now - LiveRetention.SEEN_MS)

        retention.sweep(now)

        assertEquals(1, dao.seen.size, "the id seen exactly 30 min ago stays")
    }

    @Test
    fun clearOnLeaveClearsWhenAnAreaStartsAfterMoreThan5MinutesOut() = runTest {
        insert(1, 1)

        retention.markLeft(0)

        retention.onAreaEntered(nowMs = LiveRetention.CLEAR_AFTER_OUT_MS)
        assertEquals(listOf("text 1"), bodies(), "exactly 5 min out keeps it")

        retention.onAreaEntered(nowMs = LiveRetention.CLEAR_AFTER_OUT_MS + 1)
        assertEquals(emptyList(), bodies())
    }

    @Test
    fun theNewerMarkCountsAndNoMarkClearsNothing() = runTest {
        insert(1, 1)
        retention.onAreaEntered(nowMs = LiveRetention.KEEP_MS)
        assertEquals(listOf("text 1"), bodies(), "no mark: nothing known")

        retention.markLeft(0)
        retention.markInArea(LiveRetention.KEEP_MS - 60_000)
        retention.onAreaEntered(nowMs = LiveRetention.KEEP_MS)
        assertEquals(listOf("text 1"), bodies(), "in the area a minute ago")
    }

    @Test
    fun oneDayKeepsTheHistoryAcrossAreas() = runTest {
        retention.setHistory(LiveHistory.OneDay)
        insert(1, 1)

        retention.markLeft(0)
        retention.onAreaEntered(nowMs = LiveRetention.KEEP_MS)

        assertEquals(listOf("text 1"), bodies())
        assertEquals(LiveHistory.OneDay, retention.history.first())
    }

    @Test
    fun switchingToClearOnLeaveKeepsTheHistoryUntilTheNextArea() = runTest {
        retention.setHistory(LiveHistory.OneDay)
        insert(1, 1)
        retention.markLeft(0)

        retention.setHistory(LiveHistory.ClearOnLeave)
        assertEquals(listOf("text 1"), bodies(), "the switch itself deletes nothing")

        retention.onAreaEntered(nowMs = LiveRetention.CLEAR_AFTER_OUT_MS + 1)
        assertEquals(emptyList(), bodies(), "the next entry after a while out clears it")
    }
}
