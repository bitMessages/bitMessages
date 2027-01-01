package com.yet1other.bit.mesh.live

import com.yet1other.bit.mesh.FakeCrypto
import com.yet1other.bit.mesh.wire.LiveVoice
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TalkOrderTest {
    private val order = TalkOrder(FakeCrypto::digest)

    private fun talk(id: Long, startedMs: Long): KnownTalk {
        val payload = LiveVoice.Start(id, LiveVoice.OPUS).encode()
        val start =
            MeshPacket(
                PacketType.LiveVoice,
                7,
                0,
                false,
                false,
                startedMs,
                PacketId(id),
                PeerId(id),
                null,
                payload,
                null,
            )
        return KnownTalk(id, start, payload, ByteArray(32), sinceMs = 0, untilMs = 60_000)
    }

    @Test
    fun theEarlierOneGoesFirst() {
        assertNull(order.first(emptyList()))
        assertEquals(1, order.first(listOf(talk(2, 5_000), talk(1, 4_000)))?.id)
    }

    @Test
    fun ofTwoThatStartedTogetherEachWinsAboutHalfTheTime() {
        val won = (1L..200L).count { order.first(listOf(talk(it, 999), talk(-it, 0)))?.id == it }
        assertTrue(won in 70..130, "$won of 200")
    }

    @Test
    fun theOrderInWhichTheyAreHeardDoesNotMatter() {
        for (i in 1L..50L) {
            val talks = listOf(talk(i, 10), talk(-i, 20), talk(i * 1_000, 900), talk(i * 77_777, 5_000))
            assertEquals(1, List(6) { order.first(talks.shuffled())?.id }.toSet().size)
        }
    }
}
