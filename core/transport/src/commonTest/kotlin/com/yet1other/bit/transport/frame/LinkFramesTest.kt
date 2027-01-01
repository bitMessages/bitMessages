package com.yet1other.bit.transport.frame

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkFramesTest {

    @Test
    fun aSmallFrameIsOneSegmentWithTheGoldenHeader() {
        val segments = Segments.split(Channel.Mesh, byteArrayOf(0x0A, 0x0B), maxSegment = 20, firstSeq = 5)

        assertEquals(listOf("c5" + "01" + "0002" + "0a0b"), segments.map { it.toHex() })
    }

    @Test
    fun aLargeFrameSplitsAtTheSegmentSizeAndComesBack() {
        val frame = Random(1).nextBytes(1_000)
        val segments = Segments.split(Channel.Mesh, frame, maxSegment = 182, firstSeq = 62)

        segments.forEach { assertTrue(it.size <= 182) }
        assertEquals("be", byteArrayOf(segments[0][0]).toHex(), "first, seq 62")
        assertEquals(listOf(62, 63, 0, 1), segments.take(4).map { it[0].toInt() and 0x3F }, "6-bit sequence wraps")
        val r = SegmentReassembler()
        val frames = segments.mapNotNull(r::add)
        assertEquals(1, frames.size)
        assertEquals(Channel.Mesh, frames[0].channel)
        assertContentEquals(frame, frames[0].bytes)
    }

    @Test
    fun theSequenceWrapsAcrossFrames() {
        val r = SegmentReassembler()
        var seq = 60
        repeat(10) { i ->
            val frame = ByteArray(50) { i.toByte() }
            val segments = Segments.split(Channel.Control, frame, 20, seq)
            seq = (seq + segments.size) and 0x3F
            assertContentEquals(frame, segments.mapNotNull(r::add).single().bytes)
        }
        assertEquals(0, r.dropped)
    }

    @Test
    fun aLostSegmentDropsOnlyThatFrame() {
        val r = SegmentReassembler()
        val first = Segments.split(Channel.Mesh, ByteArray(100) { 1 }, 20, 0)
        val second = Segments.split(Channel.Mesh, ByteArray(30) { 2 }, 20, first.size)

        val out = (first.filterIndexed { i, _ -> i != 2 } + second).mapNotNull(r::add)

        assertEquals(1, out.size)
        assertContentEquals(ByteArray(30) { 2 }, out[0].bytes)
        assertEquals(1, r.dropped)
    }

    @Test
    fun garbageNeverThrows() {
        val r = SegmentReassembler()
        val random = Random(7)
        repeat(20_000) { r.add(random.nextBytes(random.nextInt(0, 30))) }
    }

    @Test
    fun aFrameLongerThanDeclaredIsDropped() {
        val r = SegmentReassembler()
        val segments = Segments.split(Channel.Mesh, ByteArray(40), 20, 0).toMutableList()
        segments[segments.lastIndex] = segments.last() + byteArrayOf(9)

        assertNull(segments.mapNotNull(r::add).firstOrNull())
    }

    @Test
    fun helloRoundTripsAndHas31Bytes() {
        val hello = ControlFrame.Hello(1, 1, PeerId(42), ByteArray(16) { it.toByte() }, 0, 2048)
        val bytes = ControlFrame.encode(hello)

        assertEquals(31, bytes.size)
        assertEquals(hello, (ControlFrame.decode(bytes) as Decoded.Ok).value)
        assertEquals(ControlFrame.KeepAlive, (ControlFrame.decode(byteArrayOf(2)) as Decoded.Ok).value)
        assertEquals(
            ControlFrame.Close(CloseReason.Duplicate),
            (ControlFrame.decode(byteArrayOf(4, 1)) as Decoded.Ok).value,
        )
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes.copyOf(20)))
    }

    @Test
    fun speechWantNamesTheTalkAndOnOrOff() {
        val bytes = ControlFrame.encode(ControlFrame.SpeechWant(0x0102_0304_0506_0708, on = true))
        assertEquals("07" + "0102030405060708" + "01", bytes.toHex())
        for (on in listOf(true, false)) {
            val frame = ControlFrame.SpeechWant(-1, on)
            assertEquals(Decoded.Ok(frame), ControlFrame.decode(ControlFrame.encode(frame)))
        }
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes.copyOf().also { it[9] = 2 }))
    }

    @Test
    fun linkCreditIsAnUnsignedTotalOfFourBytes() {
        val bytes = ControlFrame.encode(ControlFrame.Credit(0x0102_0304))
        assertEquals("03" + "01020304", bytes.toHex())
        for (total in listOf(0L, 1L, 16_384L, 0x8000_0000L, 0xFFFF_FFFFL)) {
            val frame = ControlFrame.Credit(total)
            assertEquals(frame, (ControlFrame.decode(ControlFrame.encode(frame)) as Decoded.Ok).value)
        }
        assertIs<Decoded.Malformed>(ControlFrame.decode(byteArrayOf(3)), "no total")
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes.copyOf(4)), "short")
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes + byteArrayOf(0)), "trailing byte")
        assertFailsWith<IllegalArgumentException> { ControlFrame.Credit(0x1_0000_0000L) }
        assertFailsWith<IllegalArgumentException> { ControlFrame.Credit(-1) }
    }

    @Test
    fun linkAckRoundTripsAndRejectsBadCounts() {
        val ack = ControlFrame.Ack(epoch = 0x0A0B0C0D, packetIds = listOf(1L, -1L, 0x0102030405060708L))
        val bytes = ControlFrame.encode(ack)

        assertEquals(
            "05" + "0a0b0c0d" + "03" + "0000000000000001" + "ffffffffffffffff" + "0102030405060708",
            bytes.toHex(),
        )
        assertEquals(ack, (ControlFrame.decode(bytes) as Decoded.Ok).value)
        assertIs<Decoded.Malformed>(ControlFrame.decode(byteArrayOf(5, 0, 0, 0, 1, 0)), "count 0")
        assertIs<Decoded.Malformed>(ControlFrame.decode(byteArrayOf(5, 0, 0, 0, 1, 33) + ByteArray(33 * 8)), "count 33")
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes.copyOf(bytes.size - 1)), "short")
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes + byteArrayOf(0)), "trailing byte")
        assertEquals(32, ControlFrame.MAX_ACK_IDS)
    }

    @Test
    fun announceRequestRoundTrips() {
        val request = ControlFrame.AnnounceRequest(PeerId(0x0102030405060708))
        val bytes = ControlFrame.encode(request)

        assertEquals("06" + "0102030405060708", bytes.toHex())
        assertEquals(request, (ControlFrame.decode(bytes) as Decoded.Ok).value)
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes.copyOf(8)), "short")
        assertIs<Decoded.Malformed>(ControlFrame.decode(bytes + byteArrayOf(0)), "trailing byte")
    }
}
