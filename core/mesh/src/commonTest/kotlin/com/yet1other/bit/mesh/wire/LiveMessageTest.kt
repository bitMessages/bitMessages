package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveMessageTest {

    private val id = ByteArray(16) { it.toByte() }
    private val reply = ByteArray(16) { (0xA0 + it).toByte() }

    private fun decode(bytes: ByteArray) = LiveMessage.decode(bytes)

    @Test
    fun matchesTheGoldenBytesAndRoundTrips() {
        val message = LiveMessage(id, "hi", reply)
        val bytes = message.encode()

        val golden = "8110" + id.toHex() + "8202" + "6869" + "0310" + reply.toHex()
        assertEquals(golden, bytes.toHex())
        assertEquals(message, (decode(bytes) as Decoded.Ok).value)
    }

    @Test
    fun replyToIsOptional() {
        val message = LiveMessage(id, "hi", replyTo = null)

        assertNull((decode(message.encode()) as Decoded.Ok).value.replyTo)
    }

    @Test
    fun aTextOf500BytesPassesAnd501AreRejected() {
        val t500 = "ж".repeat(250) // 2 bytes each
        val message = LiveMessage(id, t500, null)
        assertEquals(t500, (decode(message.encode()) as Decoded.Ok).value.text)

        assertFailsWith<IllegalArgumentException> { LiveMessage(id, t500 + "a", null) }
        val wire501 =
            Tlv.Writer().put(LiveMessage.MESSAGE_ID, id).put(LiveMessage.TEXT, ByteArray(501) { 0x61 }).toByteArray()
        assertIs<Decoded.Malformed>(decode(wire501))
    }

    @Test
    fun theLargestLiveMessageFitsOneSignedBroadcastPacket() {
        val size = LiveMessage(id, "a".repeat(500), reply).encode().size

        assertTrue(MeshPacket.BROADCAST_HEADER + size + MeshPacket.SIGNATURE_SIZE <= MeshPacket.MAX_SIZE)
    }

    @Test
    fun aMissingCriticalTlvIsMalformed() {
        val noText = Tlv.Writer().put(LiveMessage.MESSAGE_ID, id).toByteArray()
        val noId = Tlv.Writer().put(LiveMessage.TEXT, "hi".encodeToByteArray()).toByteArray()

        assertEquals(Decoded.Malformed("missing text"), decode(noText))
        assertEquals(Decoded.Malformed("missing message id"), decode(noId))
    }

    @Test
    fun aDuplicateTlvIsMalformed() {
        val twice =
            LiveMessage(id, "hi", null).encode() +
                Tlv.Writer().put(LiveMessage.TEXT, "yo".encodeToByteArray()).toByteArray()

        assertIs<Decoded.Malformed>(decode(twice))
    }

    @Test
    fun anEmptyOrInvalidTextAndWrongIdSizesAreMalformed() {
        fun with(idBytes: ByteArray, text: ByteArray, replyTo: ByteArray? = null) =
            Tlv.Writer()
                .put(LiveMessage.MESSAGE_ID, idBytes)
                .put(LiveMessage.TEXT, text)
                .apply { replyTo?.let { put(LiveMessage.REPLY_TO, it) } }
                .toByteArray()

        assertIs<Decoded.Malformed>(decode(with(id, ByteArray(0))))
        assertIs<Decoded.Malformed>(decode(with(id, byteArrayOf(0xFF.toByte()))))
        assertIs<Decoded.Malformed>(decode(with(ByteArray(15), "hi".encodeToByteArray())))
        assertIs<Decoded.Malformed>(decode(with(id, "hi".encodeToByteArray(), ByteArray(15))))
        assertIs<Decoded.Malformed>(decode(with(id, "hi".encodeToByteArray(), ByteArray(17))))
    }

    @Test
    fun unknownOptionalTypesAreSkippedAndUnknownCriticalOnesRejected() {
        val message = LiveMessage(id, "hi", null)
        val optional = message.encode() + Tlv.Writer().put(0x04, byteArrayOf(1)).toByteArray()
        val critical = message.encode() + Tlv.Writer().put(0x83, byteArrayOf(1)).toByteArray()

        assertEquals(message, (decode(optional) as Decoded.Ok).value)
        assertIs<Decoded.Malformed>(decode(critical))
    }
}
