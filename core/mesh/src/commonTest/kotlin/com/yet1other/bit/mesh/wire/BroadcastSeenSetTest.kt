package com.yet1other.bit.mesh.wire

import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BroadcastSeenSetTest {

    @Test
    fun anEntryLasts30Minutes() {
        val seen = BroadcastSeenSet()
        seen.record(PeerId(1), PacketId(9), inRange = false, nowMs = 0, timestampMs = 0)

        assertTrue(
            seen.contains(PeerId(1), PacketId(9), nowMs = 30 * 60_000L),
            "a packet stamped 15 min ahead still passes the clock check",
        )
        assertFalse(seen.contains(PeerId(1), PacketId(9), nowMs = 30 * 60_000L + 1))
    }

    @Test
    fun aFullSetRefusesInsteadOfEvicting() {
        val seen = BroadcastSeenSet(capacity = 3, perSender = 3)
        repeat(3) { seen.record(PeerId(it.toLong()), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0) }

        assertFalse(seen.hasRoom(PeerId(7), inRange = false, nowMs = 1))
        assertTrue(seen.contains(PeerId(0), PacketId(1), nowMs = 1), "the oldest entry stays")
        assertTrue(seen.hasRoom(PeerId(7), inRange = false, nowMs = 30 * 60_000L + 1), "room again once entries expire")
    }

    @Test
    fun aSenderOverItsBudgetIsRefusedAndOthersAreNot() {
        val seen = BroadcastSeenSet(capacity = 10, perSender = 2)
        seen.record(PeerId(1), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(1), PacketId(2), inRange = false, nowMs = 0, timestampMs = 0)

        assertFalse(seen.hasRoom(PeerId(1), inRange = false, nowMs = 1))
        assertTrue(seen.hasRoom(PeerId(2), inRange = false, nowMs = 1))
        assertEquals(2, seen.size)
        assertTrue(seen.hasRoom(PeerId(1), inRange = false, nowMs = 30 * 60_000L + 1), "the budget frees with expiry")
    }

    @Test
    fun theInRangePoolIsApartFromTheSharedOne() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2)
        seen.record(PeerId(1), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(2), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0)

        assertFalse(seen.hasRoom(PeerId(3), inRange = false, nowMs = 1), "the shared pool is full")
        assertTrue(seen.hasRoom(PeerId(3), inRange = true, nowMs = 1), "a neighbour still has room")
        seen.record(PeerId(3), PacketId(1), inRange = true, nowMs = 1, timestampMs = 0)
        seen.record(PeerId(4), PacketId(1), inRange = true, nowMs = 1, timestampMs = 0)
        assertFalse(seen.hasRoom(PeerId(5), inRange = true, nowMs = 2), "the in-range pool has its own cap")
        assertTrue(
            seen.hasRoom(PeerId(5), inRange = true, nowMs = 30 * 60_000L + 2),
            "the in-range pool frees with expiry",
        )
    }

    @Test
    fun aSenderInRangeIsStillBoundedByItsBudget() {
        val seen = BroadcastSeenSet(capacity = 10, perSender = 2)
        seen.record(PeerId(1), PacketId(1), inRange = true, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(1), PacketId(2), inRange = true, nowMs = 0, timestampMs = 0)

        assertFalse(seen.hasRoom(PeerId(1), inRange = true, nowMs = 1))
        assertTrue(seen.hasRoom(PeerId(2), inRange = true, nowMs = 1))
    }

    @Test
    fun aSenderThatLeftRangeMovesToTheSharedPoolAndIsStillKept() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 4)
        seen.record(PeerId(1), PacketId(1), inRange = true, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(1), PacketId(2), inRange = true, nowMs = 0, timestampMs = 0)
        assertFalse(seen.hasRoom(PeerId(2), inRange = true, nowMs = 1))

        seen.leftRange(setOf(PeerId(1)))

        assertTrue(seen.hasRoom(PeerId(2), inRange = true, nowMs = 1), "the in-range pool is free")
        assertFalse(seen.hasRoom(PeerId(2), inRange = false, nowMs = 1), "the shared pool took the entries")
        assertTrue(seen.contains(PeerId(1), PacketId(1), nowMs = 1), "still kept: a replay is a duplicate")
    }

    @Test
    fun aSenderBackInRangeRecordsIntoTheInRangePoolAgain() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 4)
        seen.record(PeerId(1), PacketId(1), inRange = true, nowMs = 0, timestampMs = 0)
        seen.leftRange(setOf(PeerId(1)))
        seen.record(PeerId(1), PacketId(2), inRange = true, nowMs = 1, timestampMs = 0)
        seen.record(PeerId(1), PacketId(3), inRange = true, nowMs = 1, timestampMs = 0)

        assertFalse(seen.hasRoom(PeerId(2), inRange = true, nowMs = 2), "two new entries in the in-range pool")
        assertTrue(seen.hasRoom(PeerId(2), inRange = false, nowMs = 2), "one moved entry in the shared pool")
        assertTrue(seen.hasRoom(PeerId(2), inRange = true, nowMs = 30 * 60_000L + 3), "the count drops on expiry")
    }

    @Test
    fun movesIntoTheSharedPoolStopAtTheHardCapOfTheWholeSet() {
        // Review 1.2, T1: each sender that leaves range moves its entries to the shared pool; the set stops at maxSize.
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2, maxSize = 4)
        for (s in 1L..2L) {
            seen.record(PeerId(s), PacketId(1), inRange = true, nowMs = 0, timestampMs = 0)
            seen.record(PeerId(s), PacketId(2), inRange = true, nowMs = 0, timestampMs = 0)
            seen.leftRange(setOf(PeerId(s)))
        }
        assertEquals(4, seen.size)
        assertTrue(seen.isFull(nowMs = 1))
        assertFalse(
            seen.hasRoom(PeerId(9), inRange = true, nowMs = 1),
            "the in-range pool is empty, but the set is full",
        )
        assertFalse(seen.hasRoom(PeerId(9), inRange = false, nowMs = 1))
        assertTrue(seen.contains(PeerId(1), PacketId(1), nowMs = 1), "nothing evicted: a replay is a duplicate")
        assertFalse(seen.isFull(nowMs = 30 * 60_000L + 1), "free again once the entries expire")
    }

    // Eviction of whole senders (Ruslan's rule after review 1.2 S2/T1).

    private val nobody: (PeerId) -> Boolean = { false }

    /** A shared pool of 4 filled by senders 1, 2 (first seen in that order), 2 entries each, stamped 100 and 200. */
    private fun fullShared(maxMarks: Int = 4_096) =
        BroadcastSeenSet(capacity = 4, perSender = 2, maxMarks = maxMarks).apply {
            for (s in 1L..2L) {
                record(PeerId(s), PacketId(1), inRange = false, nowMs = 0, timestampMs = 100)
                record(PeerId(s), PacketId(2), inRange = false, nowMs = 0, timestampMs = 200)
            }
        }

    @Test
    fun aFullPoolEvictsTheNewestFirstSeenSenderWhole() {
        val seen = fullShared()

        assertEquals(1, seen.makeRoom(PeerId(3), inRange = false, nowMs = 1, nobody))
        assertTrue(seen.contains(PeerId(1), PacketId(1), nowMs = 1), "the older sender stays")
        assertFalse(seen.contains(PeerId(2), PacketId(1), nowMs = 1))
        assertFalse(seen.contains(PeerId(2), PacketId(2), nowMs = 1), "both of its entries went")
        assertEquals(0, seen.makeRoom(PeerId(3), inRange = false, nowMs = 1, nobody), "room now: nothing more evicted")
    }

    @Test
    fun aReplayAfterEvictionIsRefusedAndANewerPacketPasses() {
        val seen = fullShared()
        seen.makeRoom(PeerId(3), inRange = false, nowMs = 1, nobody)

        assertTrue(seen.evictedReplay(PeerId(2), timestampMs = 200, nowMs = 1), "its newest packet replayed")
        assertTrue(seen.evictedReplay(PeerId(2), timestampMs = 100, nowMs = 1), "an older one replayed")
        assertFalse(seen.evictedReplay(PeerId(2), timestampMs = 201, nowMs = 1), "a newer packet is not a replay")
        assertFalse(seen.evictedReplay(PeerId(1), timestampMs = 100, nowMs = 1), "a sender not evicted has no mark")
    }

    @Test
    fun marksExpireAfter30Minutes() {
        val seen = fullShared()
        seen.makeRoom(PeerId(3), inRange = false, nowMs = 1, nobody)

        assertTrue(seen.evictedReplay(PeerId(2), timestampMs = 200, nowMs = 30 * 60_000L + 1))
        assertFalse(seen.evictedReplay(PeerId(2), timestampMs = 200, nowMs = 30 * 60_000L + 2))
    }

    @Test
    fun aFullMarksTableRefusesInsteadOfEvicting() {
        val seen = fullShared(maxMarks = 1)
        assertEquals(1, seen.makeRoom(PeerId(3), inRange = false, nowMs = 1, nobody)) // the one mark: sender 2
        seen.record(PeerId(3), PacketId(1), inRange = false, nowMs = 1, timestampMs = 300)
        seen.record(PeerId(3), PacketId(2), inRange = false, nowMs = 1, timestampMs = 300)

        assertFalse(seen.canMakeRoom(PeerId(4), inRange = false, nowMs = 2, nobody))
        assertEquals(BroadcastSeenSet.NO_ROOM, seen.makeRoom(PeerId(4), inRange = false, nowMs = 2, nobody))
        assertTrue(seen.contains(PeerId(3), PacketId(1), nowMs = 2), "nothing evicted without a mark")
    }

    @Test
    fun neitherTheIncomingSenderNorAProtectedOneIsEvicted() {
        val seen = fullShared()

        assertEquals(BroadcastSeenSet.NO_ROOM, seen.makeRoom(PeerId(2), inRange = false, nowMs = 1) { it == PeerId(1) })
        assertTrue(seen.contains(PeerId(1), PacketId(1), nowMs = 1))
        assertTrue(seen.contains(PeerId(2), PacketId(1), nowMs = 1))
        assertEquals(1, seen.makeRoom(PeerId(3), inRange = false, nowMs = 1) { it == PeerId(2) }, "the older one goes")
        assertFalse(seen.contains(PeerId(1), PacketId(1), nowMs = 1))
    }

    @Test
    fun aFullInRangePoolEvictsOnlyASenderWithEntriesThere() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2)
        seen.record(PeerId(1), PacketId(1), inRange = true, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(1), PacketId(2), inRange = true, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(2), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0) // newer, shared only

        assertEquals(1, seen.makeRoom(PeerId(3), inRange = true, nowMs = 1, nobody))
        assertTrue(seen.contains(PeerId(2), PacketId(1), nowMs = 1), "evicting it would free nothing in range")
        assertFalse(seen.contains(PeerId(1), PacketId(1), nowMs = 1))
    }

    @Test
    fun theHardCapStillHoldsWithEviction() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2, maxSize = 4)
        for (s in 1L..10L) { // each sender in range, then gone: its entries move to the shared pool
            for (id in 1L..2L) {
                assertTrue(seen.makeRoom(PeerId(s), inRange = true, nowMs = 0, nobody) >= 0)
                seen.record(PeerId(s), PacketId(id), inRange = true, nowMs = 0, timestampMs = id)
                assertTrue(seen.size <= 4)
            }
            seen.leftRange(setOf(PeerId(s)))
        }
        assertEquals(4, seen.size)
    }

    @Test
    fun aSenderWhoseEntriesExpiredIsFirstSeenAgain() {
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2)
        seen.record(PeerId(1), PacketId(1), inRange = false, nowMs = 0, timestampMs = 0)
        seen.record(PeerId(2), PacketId(1), inRange = false, nowMs = 10, timestampMs = 0)
        val later = 30 * 60_000L + 5 // sender 1 expired, sender 2 not
        seen.record(PeerId(1), PacketId(2), inRange = false, nowMs = later, timestampMs = 1)

        assertEquals(1, seen.makeRoom(PeerId(3), inRange = false, nowMs = later, nobody))
        assertFalse(seen.contains(PeerId(1), PacketId(2), nowMs = later), "sender 1 is the newest first-seen now")
    }

    @Test
    fun anEntryAndAMarkStayWhileTheirTimestampStillPassesTheClockCheck() {
        // R5 (b): our wall clock was set back, so age alone is not enough.
        var oldest = 50L
        val seen = BroadcastSeenSet(capacity = 2, perSender = 2, oldestAcceptedMs = { oldest })
        seen.record(PeerId(1), PacketId(1), inRange = false, nowMs = 0, timestampMs = 100)
        seen.record(PeerId(2), PacketId(1), inRange = false, nowMs = 0, timestampMs = 10)
        seen.record(PeerId(2), PacketId(2), inRange = false, nowMs = 0, timestampMs = 100)
        assertEquals(1, seen.makeRoom(PeerId(3), inRange = false, nowMs = 0, nobody)) // a mark for sender 2, up to 100
        val later = 40 * 60_000L
        assertTrue(seen.contains(PeerId(1), PacketId(1), later))
        assertTrue(seen.evictedReplay(PeerId(2), timestampMs = 100, nowMs = later))

        oldest = 101
        assertTrue(seen.contains(PeerId(1), PacketId(1), later + 1), "for a whole lifetime more")
        assertFalse(seen.contains(PeerId(1), PacketId(1), 2 * later))
        assertFalse(seen.evictedReplay(PeerId(2), timestampMs = 100, nowMs = 2 * later))
        assertEquals(0, seen.size)
    }
}
