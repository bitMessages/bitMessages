package com.yet1other.bit.domain.peer

import kotlin.test.Test
import kotlin.test.assertEquals

class PeerTest {
    @Test
    fun shortCodeUsesTheFirstTwoBytesInUppercase() {
        val peer = peer(id = PeerId(0x3F2A_1234_5678_9ABCL))

        assertEquals("3F2A", peer.shortCode)
    }

    @Test
    fun colorIndexUsesTheFirstFingerprintByteModuloEight() {
        assertEquals(7, peer(id = PeerId(0xFF2A_1234_5678_9ABCUL.toLong())).colorIndex)
        assertEquals(0, peer(id = PeerId(0x8000_0000_0000_0000UL.toLong())).colorIndex)
    }

    private fun peer(id: PeerId) = Peer(
        id = id,
        nickname = null,
        favorite = false,
        verified = false,
        blocked = false,
    )
}