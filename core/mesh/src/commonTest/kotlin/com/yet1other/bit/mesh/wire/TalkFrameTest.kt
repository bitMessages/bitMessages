package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TalkFrameTest {
    private val frame = TalkFrame(0x0102030405060708, -2, ByteArray(TalkFrame.SEALED_SIZE) { 9 })

    private fun packet(
        payload: ByteArray = frame.encode(),
        type: PacketType = PacketType.TalkFrame,
        hops: Int = 0,
        padded: Boolean = false,
        recipient: PeerId? = PeerId(2),
        signature: ByteArray? = null,
    ) = MeshPacket(type, 7, hops, padded, false, 1, PacketId(1), PeerId(1), recipient, payload, signature)

    @Test
    fun aPacketIs158BytesAndComesBack() {
        val bytes = PacketCodec.encode(packet())

        assertEquals(158, bytes.size)
        assertEquals("0102030405060708" + "fffffffe" + "0909", frame.encode().copyOf(14).toHex())
        val back = assertNotNull(TalkFrame.of((PacketCodec.decode(bytes) as Decoded.Ok).value))
        assertEquals(frame.talkId, back.talkId)
        assertEquals(frame.seq, back.seq)
        assertContentEquals(frame.sealed, back.sealed)
    }

    @Test
    fun anythingElseIsNotOne() {
        assertNull(TalkFrame.of(packet(payload = frame.encode().copyOf(119))))
        assertNull(TalkFrame.of(packet(payload = frame.encode().copyOf(121))))
        assertNull(TalkFrame.of(packet(type = PacketType.NoiseTransport)))
        assertNull(TalkFrame.of(packet(hops = 1)))
        assertNull(TalkFrame.of(packet(padded = true)))
        assertNull(TalkFrame.of(packet(recipient = null)))
        assertNull(TalkFrame.of(packet(signature = ByteArray(64))))
    }
}
