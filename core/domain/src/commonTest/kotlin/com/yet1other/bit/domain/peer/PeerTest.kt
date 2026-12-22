package com.yet1other.bit.domain.peer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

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
        val peer = Peer(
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

    @Test
    fun aCodeAtTheEndOfANicknameIsCut() {
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A"))
        assertEquals("Alex", NicknameTail.cut("Alex#3f2a "))
        assertEquals("Alex", NicknameTail.cut("Alex #1111 #2222"))
        assertEquals("Alex", NicknameTail.cut("Alex \uFF033F2A"))
        assertNull(NicknameTail.cut("#3F2A"))
    }

    @Test
    fun anInvisibleCharacterDoesNotHideACode() {
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A\u200B"))
        assertEquals("Alex", NicknameTail.cut("Alex #3F\u200B2A"))
        assertEquals("Alex", NicknameTail.cut("Alex \u2060#\uFE0F3F2A \u200E"))
        assertEquals("Alex", NicknameTail.cut("Alex #3F2A\uDB40\uDC01"))
        assertNull(NicknameTail.cut("#3F2A\u200B"))
        // Without a code the name stays as typed: the joiner holds this emoji together.
        assertEquals("Ann \uD83D\uDC69\u200D\uD83D\uDCBB", NicknameTail.cut("Ann \uD83D\uDC69\u200D\uD83D\uDCBB"))
        assertEquals("\uD83D\uDC69\u200D\uD83D\uDCBB", NicknameTail.cut("\uD83D\uDC69\u200D\uD83D\uDCBB #3F2A"))
    }

    @Test
    fun otherNicknamesStay() {
        for (name in listOf("Alex", "C#", "#1", "Alex #3F2", "Alex #3F2AB", "#3F2A Alex", "Room #zzzz")) {
            assertEquals(name, NicknameTail.cut(name))
        }
    }
}
