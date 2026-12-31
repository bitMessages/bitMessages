package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PeerTest {
    @Test
    fun theCodeIsTheFirstTwoBytesInUpperCase() {
        assertEquals("3F2A", PeerId(0x3F2A_1234_5678_9ABCL).code)
        assertEquals("00FF", PeerId(0x00FF_1234_5678_9ABCL).code)
        assertEquals("FFFF", PeerId(-1).code)
    }

    @Test
    fun theColorIsTheFirstByteModuloEight() {
        assertEquals(7, PeerId(-1).colorIndex)
        assertEquals(0, PeerId(Long.MIN_VALUE).colorIndex)
        assertEquals(7, PeerId(0x3F2A_1234_5678_9ABCL).colorIndex)
    }

    @Test
    fun printingAPeerTellsNothingAboutThem() {
        val peer =
            Peer(
                id = PeerId(0x3F2A_1234_5678_9ABCL),
                nickname = "Alex",
                avatar = Avatar.Letter(0),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = false,
            )
        val printed = "$peer ${peer.id}"
        assertFalse("Alex" in printed)
        assertFalse("3F2A" in printed)
        assertFalse(peer.id.value.toString() in printed)
    }
}
