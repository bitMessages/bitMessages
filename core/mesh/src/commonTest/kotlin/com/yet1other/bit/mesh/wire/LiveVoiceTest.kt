package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LiveVoiceTest {
    private val sound = ByteArray(LiveVoice.SOUND_SIZE) { it.toByte() }

    private fun read(voice: LiveVoice) = assertIs<Decoded.Ok<LiveVoice>>(LiveVoice.decode(voice.encode())).value

    @Test
    fun allKindsComeBack() {
        assertEquals(1, assertIs<LiveVoice.Start>(read(LiveVoice.Start(-7, LiveVoice.OPUS))).codec)
        val back = assertIs<LiveVoice.Sound>(read(LiveVoice.Sound(-7, 999, sound)))
        assertEquals(999, back.number)
        assertEquals(-7, back.talkId)
        assertContentEquals(sound, back.sound)
        assertEquals(-7, assertIs<LiveVoice.End>(read(LiveVoice.End(-7))).talkId)
    }

    @Test
    fun aPacketOfSoundFitsOneSegment() {
        val packet =
            MeshPacket(
                type = PacketType.LiveVoice,
                initialTtl = 7,
                hops = 0,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = 0,
                packetId = PacketId(1),
                sender = PeerId(1),
                recipient = null,
                payload = LiveVoice.Sound(1, 0, sound).encode(),
                signature = ByteArray(MeshPacket.SIGNATURE_SIZE),
            )
        assertEquals(178, PacketCodec.encode(packet).size)
        assertTrue(LiveVoice.isSound(packet))
    }

    @Test
    fun wrongBytesAreRefused() {
        val good = LiveVoice.Sound(1, 5, sound).encode()
        val wrong =
            listOf(
                ByteArray(0),
                good.copyOf(11),
                good.copyOf(good.size - 1),
                good + 0,
                good.copyOf().also { it[8] = 0 },
                good.copyOf().also { it[8] = 4 },
                // Number 1 000 of a turn that has 1 000 packets, from 0.
                good.copyOf().also {
                    it[10] = 3
                    it[11] = 0xE8.toByte()
                },
                LiveVoice.End(1).encode().also { it[11] = 1 },
                LiveVoice.Start(1, 1).encode().copyOf(12),
            )
        wrong.forEachIndexed { i, bytes -> assertIs<Decoded.Malformed>(LiveVoice.decode(bytes), "case $i") }
        assertFailsWith<IllegalArgumentException> { LiveVoice.Sound(1, LiveVoice.PACKETS, sound) }
    }
}
