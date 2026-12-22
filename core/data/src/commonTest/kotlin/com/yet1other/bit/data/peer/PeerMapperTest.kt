package com.yet1other.bit.data.peer

import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.transport.PeerId as TransportPeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeerMapperTest {
    private val id = PeerId(0x3F2A_9C1E_77B0_D45A)

    /** `00220F` of ADR-055 §3. */
    private val default = Avatar.Shape(0x22, 0x0F)

    @Test
    fun bothPeerIdsAreTheSameEightBytes() {
        val transport = TransportPeerId.of(byteArrayOf(0x3F, 0x2A, 0x9C.toByte(), 0x1E, 0x77, 0xB0.toByte(), 0xD4.toByte(), 0x5A))
        assertEquals(id, transport.toDomain())
        assertContentEquals(transport.toBytes(), id.toTransport().toBytes())
        assertEquals(transport.shortCode(), transport.toDomain().code)
        assertEquals(PeerId(-1), PeerId(-1).toTransport().toDomain())
    }

    @Test
    fun aReceivedAvatarIsDrawnWhenThisBuildCan() {
        assertEquals(Avatar.Shape(12, 3), avatarOf(id, 0x000C03, null))
        assertEquals(Avatar.Emoji(5, 1), avatarOf(id, 0x100501, null))
        assertEquals(Avatar.Letter(18), avatarOf(id, 0x200012, "Alex"))
    }

    @Test
    fun elseItIsTheDefaultOfTheKey() {
        assertEquals(default, avatarOf(id, null, "Alex"), "none received")
        assertEquals(default, avatarOf(id, 0x400C03, "Alex"), "a later version")
        assertEquals(default, avatarOf(id, 0x005003, "Alex"), "a shape this build does not know")
        assertEquals(default, avatarOf(id, 0x200012, null), "a letter without a nickname")
        assertEquals(default, avatarOf(id, 0x1000000, "Alex"), "no 3 bytes")
        assertEquals(default, avatarOf(id, -1, "Alex"), "no 3 bytes")
    }

    @Test
    fun aStoredNicknameIsSafeToShow() {
        assertEquals("Alex", shownNickname(" Al\u202Eex\u0007 "))
        assertEquals("Alex", shownNickname("Alex #3F2A"))
        assertEquals("Alex", shownNickname("Alex #3F\u00072A"), "the control character goes first")
        assertNull(shownNickname(null))
        assertNull(shownNickname("#3F2A"))
        assertNull(shownNickname("\u200B"))
        assertNull(shownNickname("\u200B #3F2A"), "only the tail was visible")
    }
}
