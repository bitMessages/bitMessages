package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ANNOUNCE TLV 0x05 (ADR-055 §4). The numbers are written out: they are the protocol. */
class AnnounceAvatarTest {
    private val noise = ByteArray(32) { 0x11 }
    private val signing = ByteArray(32) { 0x22 }
    private val without =
        "0104" + "416c6578" + "8220" + "11".repeat(32) + "8320" + "22".repeat(32) + "0404" + "01020304"

    private fun announce(seed: Int?, nickname: String = "Alex") = Announce(nickname, noise, signing, 0x01020304, seed)

    private fun decode(hex: String) = Announce.decode(hex.hexToByteArray())

    private fun seedOf(hex: String) = (decode(hex) as Decoded.Ok).value.avatarSeed

    @Test
    fun theGoldenBytes() {
        // The fox of the ADR, a seed that starts with zeros, and all bits set.
        for ((seed, hex) in mapOf(0x100501 to "100501", 0x000C03 to "000c03", 0xFFFFFF to "ffffff")) {
            assertEquals(without + "0503" + hex, announce(seed).encode().toHex())
            assertEquals(announce(seed), (decode(without + "0503" + hex) as Decoded.Ok).value)
        }
        assertEquals(without, announce(null).encode().toHex(), "without a seed: the bytes of a build before 0x05")
        assertNull(seedOf(without))
    }

    @Test
    fun anotherLengthIsNoChoiceAndTheAnnounceIsAccepted() {
        // The length as it is on the wire (LEB128). 16 383 is the largest there is.
        for ((size, length) in mapOf(0 to "00", 1 to "01", 2 to "02", 4 to "04", 200 to "c801", 16_383 to "ff7f")) {
            assertEquals(
                announce(null),
                (decode(without + "05" + length + "10".repeat(size)) as Decoded.Ok).value,
                "$size bytes",
            )
        }
    }

    @Test
    fun aRepeatedOrTruncatedSeedIsMalformed() {
        assertEquals(Decoded.Malformed("duplicate tlv 5"), decode(without + "0503100501" + "0503100501"))
        assertEquals(
            Decoded.Malformed("duplicate tlv 5"),
            decode(without + "0503100501" + "0500"),
            "also when the second one is no seed",
        )
        assertEquals(Decoded.Malformed("short tlv 5"), decode(without + "05031005"))
    }

    /** What a build before 0x05 does: [Tlv] with the four types it knew. */
    @Test
    fun anOlderBuildSkipsIt() {
        val known = mapOf(0x01 to 32, 0x82 to 32, 0x83 to 32, 0x04 to 4)

        val read = (Tlv.decode(announce(0x100501).encode(), known) as Decoded.Ok).value

        assertEquals(known.keys, read.keys)
        assertEquals("Alex", read.getValue(0x01).decodeToString())
    }

    /** The other tests compare whole announces. */
    @Test
    fun announcesWithAnotherSeedAreNotEqual() {
        assertEquals(announce(0x100501), announce(0x100501))
        assertNotEquals(announce(0x100501), announce(0x100502))
        assertNotEquals(announce(0x100501), announce(null))
    }

    @Test
    fun aSeedIsThreeBytes() {
        assertFailsWith<IllegalArgumentException> { announce(0x1000000) }
        assertFailsWith<IllegalArgumentException> { announce(-1) }
    }

    @Test
    fun theLargestAnnounceFitsOnePacket() {
        val payload = announce(0xFFFFFF, nickname = "a".repeat(32)).encode()
        assertEquals(34 + 34 + 34 + 6 + 5, payload.size)

        val packet =
            MeshPacket(
                PacketType.Announce,
                initialTtl = 7,
                hops = 0,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = 0,
                packetId = PacketId(1),
                sender = PeerId(1),
                recipient = null,
                payload = payload,
                signature = ByteArray(64),
            )
        assertEquals(packet.encodedSize, PacketCodec.encode(packet).size)
        assertTrue(packet.encodedSize <= MeshPacket.MAX_SIZE, "${packet.encodedSize} B")
    }
}
