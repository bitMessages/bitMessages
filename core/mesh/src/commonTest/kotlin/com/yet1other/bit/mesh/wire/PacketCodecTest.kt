package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PacketCodecTest {

    private val directed =
        MeshPacket(
            type = PacketType(0x1F),
            initialTtl = 7,
            hops = 0,
            padded = false,
            fragmentOfSigned = false,
            timestampMs = 0x0102030405060708,
            packetId = PacketId(0x1112131415161718),
            sender = PeerId(0x2122232425262728),
            recipient = PeerId(0x3132333435363738),
            payload = byteArrayOf(0x0A, 0x0B),
            signature = null,
        )

    @Test
    fun directedPacketMatchesTheGoldenBytes() {
        val golden =
            "01" +
                "1f" +
                "70" +
                "01" +
                "0102030405060708" +
                "1112131415161718" +
                "2122232425262728" +
                "3132333435363738" +
                "0002" +
                "0a0b"

        assertEquals(golden, PacketCodec.encode(directed).toHex())
        assertEquals(MeshPacket.DIRECTED_HEADER + 2, golden.length / 2)
        assertEquals(directed, (PacketCodec.decode(golden.hexToBytes()) as Decoded.Ok).value)
    }

    @Test
    fun broadcastHeaderIs30Bytes() {
        val broadcast =
            MeshPacket(
                PacketType.Announce,
                7,
                3,
                padded = true,
                fragmentOfSigned = false,
                timestampMs = 1,
                packetId = PacketId(2),
                sender = PeerId(3),
                recipient = null,
                payload = ByteArray(0),
                signature = ByteArray(MeshPacket.SIGNATURE_SIZE) { it.toByte() },
            )
        val bytes = PacketCodec.encode(broadcast)

        assertEquals(MeshPacket.BROADCAST_HEADER + MeshPacket.SIGNATURE_SIZE, bytes.size)
        assertEquals("73", byteArrayOf(bytes[2]).toHex(), "high nibble initial TTL, low nibble hops")
        assertEquals("06", byteArrayOf(bytes[3]).toHex(), "SIGNED | PADDED")
        assertEquals(broadcast, (PacketCodec.decode(bytes) as Decoded.Ok).value)
    }

    @Test
    fun anotherMajorVersionIsMalformedWithReasonVersion() {
        val bytes = PacketCodec.encode(directed).also { it[0] = 2 }

        assertEquals(Decoded.Malformed(PacketCodec.VERSION_MISMATCH), PacketCodec.decode(bytes))
    }

    @Test
    fun badHeadersAreMalformed() {
        val ok = PacketCodec.encode(directed)
        fun mutate(index: Int, value: Int) = ok.copyOf().also { it[index] = value.toByte() }

        assertIs<Decoded.Malformed>(PacketCodec.decode(mutate(2, 0x80)), "initial TTL 8")
        assertIs<Decoded.Malformed>(PacketCodec.decode(mutate(2, 0x08)), "initial TTL 0")
        assertIs<Decoded.Malformed>(PacketCodec.decode(mutate(2, 0x34)), "hops above initial")
        assertIs<Decoded.Malformed>(PacketCodec.decode(mutate(3, 0x11)), "reserved flag bit")
        assertIs<Decoded.Malformed>(PacketCodec.decode(ok.copyOf(ok.size - 1)), "short payload")
        assertIs<Decoded.Malformed>(PacketCodec.decode(ok + 0), "trailing byte")
        assertIs<Decoded.Malformed>(PacketCodec.decode(ByteArray(0)), "empty")
    }

    @Test
    fun aDeclaredLengthAboveTheMaximumIsRejectedBeforeReading() {
        val ok = PacketCodec.encode(directed)
        // payloadLength = 0xFFFF in a 40-byte input
        val bytes =
            ok.copyOf().also {
                it[36] = 0xFF.toByte()
                it[37] = 0xFF.toByte()
            }

        assertEquals(Decoded.Malformed("payload length"), PacketCodec.decode(bytes))
    }

    @Test
    fun randomBytesNeverThrow() {
        val random = Random(1234)
        repeat(20_000) {
            val bytes = random.nextBytes(random.nextInt(0, 80))
            if (bytes.isNotEmpty() && random.nextBoolean()) bytes[0] = 1 // reach past the version check
            PacketCodec.decode(bytes)
        }
        assertTrue(true)
    }

    @Test
    fun signedBytesAreTheLabelThenThePacketBeforeTheSignatureWithoutTtlAndWithSignedSet() {
        val unsigned =
            MeshPacket(
                PacketType.LiveMessage,
                7,
                0,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = 0x0102030405060708,
                packetId = PacketId(0x1112131415161718),
                sender = PeerId(0x2122232425262728),
                recipient = null,
                payload = byteArrayOf(0x0A, 0x0B),
                signature = null,
            )
        val signedBytes = PacketCodec.signedBytes(unsigned)

        val label = "6269746d6573736167652f706b742f31" // "bitmessage/pkt/1", ADR-032
        val golden =
            label + "01" + "03" + "02" + "0102030405060708" + "1112131415161718" + "2122232425262728" + "0002" + "0a0b"
        assertEquals(golden, signedBytes.toHex())

        val sent = unsigned.withSignature(ByteArray(MeshPacket.SIGNATURE_SIZE) { 0x55 })
        val wire = PacketCodec.encode(sent)
        val received = (PacketCodec.decode(wire) as Decoded.Ok).value
        assertEquals(golden, PacketCodec.signedBytes(received).toHex(), "same bytes before and after signing")
        assertEquals(
            golden,
            ("bitmessage/pkt/1".encodeToByteArray() + wire.copyOfRange(0, 2) + wire.copyOfRange(3, wire.size - 64))
                .toHex(),
            "the label, then the wire minus ttl and signature",
        )
    }

    @Test
    fun signedBytesDoNotDependOnHops() {
        fun at(hops: Int) =
            MeshPacket(
                PacketType.Announce,
                7,
                hops,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = 1,
                packetId = PacketId(2),
                sender = PeerId(3),
                recipient = null,
                payload = byteArrayOf(1),
                signature = null,
            )

        assertEquals(PacketCodec.signedBytes(at(0)).toHex(), PacketCodec.signedBytes(at(5)).toHex())
    }
}
