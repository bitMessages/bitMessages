package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnounceCacheTest {

    private val day = 24 * 60 * 60_000L

    private fun announce(n: Int) = Announce("p$n", ByteArray(32) { n.toByte() }, ByteArray(32) { (n + 1).toByte() }, 1)

    @Test
    fun othersAreAnLruOf256AndNeverEvictAPinnedPeer() {
        val cache = AnnounceCache()
        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 0)
        for (n in 2..1_025) cache.put(PeerId(n.toLong()), announce(n), inRange = false, nowMs = 0)

        assertNotNull(cache[PeerId(1)])
        assertEquals(1, cache.pinnedCount)
        assertEquals(256, cache.othersCount)
        assertNull(cache[PeerId(2)], "the least recently used other is out")
        assertNotNull(cache[PeerId(1_025)])
    }

    @Test
    fun aHitKeepsAnOtherInTheCache() {
        val cache = AnnounceCache(othersCapacity = 2)
        cache.put(PeerId(1), announce(1), inRange = false, nowMs = 0)
        cache.put(PeerId(2), announce(2), inRange = false, nowMs = 0)
        cache[PeerId(1)]
        cache.put(PeerId(3), announce(3), inRange = false, nowMs = 0)

        assertNotNull(cache[PeerId(1)])
        assertNull(cache[PeerId(2)])
    }

    @Test
    fun aPinnedPeerIsUnpinned24HoursAfterItWasLastInRange() {
        val cache = AnnounceCache()
        var inRange = true
        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 0)
        cache.refresh(10_000, { inRange })
        inRange = false

        cache.refresh(10_000 + day - 1, { inRange })
        assertTrue(cache.isPinned(PeerId(1)))
        cache.refresh(10_000 + day, { inRange })
        assertFalse(cache.isPinned(PeerId(1)))
        assertNotNull(cache[PeerId(1)], "unpinned, it moves to the others")
    }

    @Test
    fun aLinkThatJustWentDownCountsAsInRangeUntilNow() {
        val cache = AnnounceCache()
        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 0)

        cache.refresh(day - 1, { false }, wasInRange = setOf(PeerId(1)))
        cache.refresh(2 * day - 2, { false })

        assertTrue(cache.isPinned(PeerId(1)), "the 24 h run from the link loss, not from the first announce")
    }

    @Test
    fun anOtherIsPinnedOnceItsPeerComesInRange() {
        val cache = AnnounceCache()
        cache.put(PeerId(1), announce(1), inRange = false, nowMs = 0)

        cache.refresh(5, { it == PeerId(1) })

        assertTrue(cache.isPinned(PeerId(1)))
        assertEquals(0, cache.othersCount)
    }

    @Test
    fun putAlonePinsASenderInRangeAndMovesItOutOfTheOthers() {
        val cache = AnnounceCache()
        cache.put(PeerId(1), announce(1), inRange = false, nowMs = 0)
        assertFalse(cache.isPinned(PeerId(1)))

        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 1)

        assertTrue(cache.isPinned(PeerId(1)))
        assertEquals(0, cache.othersCount)
    }

    @Test
    fun atThePinCapTheOldestPinOutOfRangeMakesRoomForANewNeighbour() {
        val cache = AnnounceCache()
        // 1 024 pins whose links are gone (they cycled links: connect, announce, disconnect).
        for (n in 1..1_024) cache.put(PeerId(n.toLong()), announce(n), inRange = true, nowMs = n.toLong())
        val neighbour = PeerId(5_000)
        val inRangeNow: (PeerId) -> Boolean = { it == neighbour }

        cache.put(neighbour, announce(5_000), inRange = true, nowMs = 2_000, inRangeNow = inRangeNow)
        assertTrue(cache.isPinned(neighbour))
        assertEquals(1_024, cache.pinnedCount)
        assertFalse(cache.isPinned(PeerId(1)), "the oldest pin out of range made room")

        for (n in 10_000 until 11_024) cache.put(
            PeerId(n.toLong()),
            announce(n),
            inRange = false,
            nowMs = 3_000,
            inRangeNow = inRangeNow,
        )
        assertNotNull(cache[neighbour], "1 024 throwaway announces later")
    }

    @Test
    fun atThePinCapWithEveryPinInRangeANewPeerGoesToTheOthers() {
        val cache = AnnounceCache(pinnedCapacity = 2)
        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 0)
        cache.put(PeerId(2), announce(2), inRange = true, nowMs = 0)

        cache.put(PeerId(3), announce(3), inRange = true, nowMs = 1, inRangeNow = { true })

        assertFalse(cache.isPinned(PeerId(3)))
        assertNotNull(cache[PeerId(3)])
        assertEquals(2, cache.pinnedCount)
    }

    @Test
    fun aRefreshPromotionRespectsTheCapToo() {
        val cache = AnnounceCache(pinnedCapacity = 1)
        cache.put(PeerId(1), announce(1), inRange = true, nowMs = 0)
        cache.put(PeerId(2), announce(2), inRange = false, nowMs = 0)

        cache.refresh(5, { it == PeerId(2) })

        assertTrue(cache.isPinned(PeerId(2)))
        assertFalse(cache.isPinned(PeerId(1)))
        assertEquals(1, cache.pinnedCount)
    }
}
