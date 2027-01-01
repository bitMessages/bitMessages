package com.yet1other.bit.messaging.call.sound

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class TalkPacketTest {
    @Test
    fun itIs92BytesAndComesBack() {
        val frames = List(3) { frame -> ByteArray(30) { (frame * 30 + it).toByte() } }
        val bytes = TalkPacket(0b101, frames).encode()
        assertEquals(92, bytes.size)
        assertEquals(listOf<Byte>(5, 0, 0, 1), bytes.take(4))
        val back = TalkPacket.decode(bytes)
        assertEquals(0b101, back.speaking)
        frames.zip(back.frames).forEach { (one, other) -> assertContentEquals(one, other) }
    }
}
