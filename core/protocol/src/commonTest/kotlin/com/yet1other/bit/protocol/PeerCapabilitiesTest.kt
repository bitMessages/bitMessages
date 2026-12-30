package com.yet1other.bit.protocol

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.wire.Tlv
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class PeerCapabilitiesTest {

    private val all =
        PeerCapabilities(
            PeerCapabilities.REACTIONS or PeerCapabilities.DELETE or PeerCapabilities.TYPING or PeerCapabilities.READ,
        )

    @Test
    fun theWireFormatIsANestedTlvWithOneFeatureByte() {
        // 0x01 chatFeatures, length 1, bits 0..3.
        assertContentEquals(byteArrayOf(0x01, 0x01, 0x0F), all.encode())
        assertEquals(all, PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x0F)))
        assertTrue(all.has(PeerCapabilities.TYPING))
        assertFalse(PeerCapabilities(PeerCapabilities.READ).has(PeerCapabilities.REACTIONS))
    }

    @Test
    fun missingOrBrokenCapabilitiesReadAsNoneAndLaterFieldsAreSkipped() {
        assertEquals(PeerCapabilities.NONE, PeerCapabilities.decode(null), "an M2 peer sends none")
        assertEquals(PeerCapabilities.NONE, PeerCapabilities.decode(byteArrayOf(0x01, 0x02, 0x0F, 0x00)), "too long")
        assertEquals(PeerCapabilities.NONE, PeerCapabilities.decode(byteArrayOf(0x01)), "truncated")
        assertEquals(
            PeerCapabilities(0x05),
            PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x05, 0x03, 0x02, 0x00, 0x00)),
            "an unknown optional field from a later build is skipped",
        )
    }

    /** Each bit is a promise to handle the feature end to end. */
    @Test
    fun whatThisBuildAnnounces() {
        // chatFeatures: reactions, delete, typing, read, voice. moreFeatures: edit (bit 0), photo (bit 7), file (bit
        // 8), groups (bit 10), two bytes.
        assertContentEquals(
            byteArrayOf(0x01, 0x01, 0x2F, 0x02, 0x02, 0x81.toByte(), 0x05),
            PeerCapabilities.SUPPORTED.encode(),
        )
    }

    /** 0x02 moreFeatures (ADR-048): 1..8 bytes, bit 0 the lowest bit of the first. */
    @Test
    fun moreFeaturesIsAFieldOfItsOwn() {
        val edits = PeerCapabilities(all.features or PeerCapabilities.EDIT)
        assertContentEquals(byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x01, 0x01), edits.encode())
        assertEquals(edits, PeerCapabilities.decode(edits.encode()))
        assertTrue(edits.has(PeerCapabilities.EDIT) && edits.has(PeerCapabilities.READ))
        assertFalse(all.has(PeerCapabilities.EDIT))

        assertContentEquals(
            byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x01, 0x80.toByte()),
            PeerCapabilities(0x0F or PeerCapabilities.PHOTO).encode(),
            "bit 7",
        )
        assertContentEquals(
            byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x02, 0x00, 0x01),
            PeerCapabilities(0x0F or PeerCapabilities.FILE).encode(),
            "bit 8 is in the second byte",
        )

        val later = PeerCapabilities(0x0F or (0b11 shl 8) or (1 shl 23) or (1 shl 31))
        assertContentEquals(
            byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x03, 0x03, 0x80.toByte(), 0x80.toByte()),
            later.encode(),
        )
        assertEquals(later, PeerCapabilities.decode(later.encode()))
        assertEquals(
            edits,
            PeerCapabilities.decode(
                byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x08, 0x01, 0, 0, 0x7F, 0x7F, 0x7F, 0x7F, 0x7F),
            ),
            "bits this build has no room for are ignored",
        )
    }

    @Test
    fun moreFeaturesOfAWrongSizeCostsOnlyItsOwnBits() {
        val chat = byteArrayOf(0x01, 0x01, 0x0F)
        assertEquals(all, PeerCapabilities.decode(chat + byteArrayOf(0x02, 0x00)), "empty")
        assertEquals(all, PeerCapabilities.decode(chat + byteArrayOf(0x02, 0x09) + ByteArray(9) { 1 }), "nine bytes")
        assertEquals(
            all,
            PeerCapabilities.decode(chat + byteArrayOf(0x02, 0x80.toByte(), 0x02) + ByteArray(256) { 1 }),
            "far too long",
        )
        assertEquals(PeerCapabilities.NONE, PeerCapabilities.decode(chat + byteArrayOf(0x02, 0x02, 0x01)), "truncated")
        assertEquals(
            PeerCapabilities.NONE,
            PeerCapabilities.decode(chat + byteArrayOf(0x02, 0x01, 0x01, 0x02, 0x01, 0x01)),
            "twice",
        )
    }

    /** The builds in use know chatFeatures alone. This is their decoder, word for word. */
    @Test
    fun aBuildWithoutMoreFeaturesSkipsItAndStillReadsChatFeatures() {
        fun before(bytes: ByteArray): Int? {
            val fields = (Tlv.decode(bytes, mapOf(0x01 to 1)) as? Decoded.Ok)?.value ?: return null
            val features = fields[0x01]?.takeIf { it.size == 1 } ?: return null
            return features[0].toInt() and 0xFF
        }

        assertEquals(0x0F, before(PeerCapabilities(all.features or PeerCapabilities.EDIT).encode()))
        assertEquals(0x2F, before(PeerCapabilities.SUPPORTED.encode()), "what this build sends")
        assertEquals(0x0F, before(byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x08) + ByteArray(8) { -1 }))
        assertEquals(
            null,
            before(byteArrayOf(0x01, 0x02, 0x0F, 0x01)),
            "a second byte in chatFeatures would have cost everything",
        )
    }

    @Test
    fun theHandshakePayloadCarriesThemAndAnM2PayloadStillDecodes() {
        val m2 = HandshakePayload(1, ByteArray(32) { 1 }, ByteArray(64) { 2 })
        val withCapabilities = HandshakePayload(1, ByteArray(32) { 1 }, ByteArray(64) { 2 }, all)

        assertContentEquals(m2.encode() + byteArrayOf(0x04, 0x03, 0x01, 0x01, 0x0F), withCapabilities.encode())
        assertEquals(all, HandshakePayload.decode(withCapabilities.encode())!!.capabilities)
        assertEquals(PeerCapabilities.NONE, HandshakePayload.decode(m2.encode())!!.capabilities)
        val broken = m2.encode() + byteArrayOf(0x04, 0x01, 0x7F)
        assertEquals(
            PeerCapabilities.NONE,
            assertNotNull(HandshakePayload.decode(broken)).capabilities,
            "the session still forms",
        )
    }

    @Test
    fun eachSideLearnsWhatTheOtherUnderstands() = runTest {
        val p =
            sessionPair(
                capabilitiesA = PeerCapabilities(PeerCapabilities.REACTIONS),
                capabilitiesB = PeerCapabilities.NONE,
            )
        val seenByA = mutableListOf<EstablishedPeer>()
        val seenByB = mutableListOf<EstablishedPeer>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { p.a.peers.collect { seenByA += it } }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { p.b.peers.collect { seenByB += it } }
        runCurrent()

        assertEquals(PeerCapabilities.NONE, seenByA.single().capabilities, "B is like an M2 build")
        assertEquals(PeerCapabilities(PeerCapabilities.REACTIONS), seenByB.single().capabilities)
        assertEquals(mapOf(p.mb.self to PeerCapabilities.NONE), p.a.capabilities.value)
        assertEquals(mapOf(p.ma.self to PeerCapabilities(PeerCapabilities.REACTIONS)), p.b.capabilities.value)
    }

    @Test
    fun aFileIsKnownFromItsBit() {
        assertTrue(
            PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x02, 0x00, 0x01)).has(PeerCapabilities.FILE),
        )
        assertFalse(
            PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x0F, 0x02, 0x01, 0x01)).has(PeerCapabilities.FILE),
            "bit 0 is edits",
        )
        val beforeFiles = PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x2F, 0x02, 0x01, 0x81.toByte()))
        assertTrue(
            beforeFiles.has(PeerCapabilities.PHOTO) && !beforeFiles.has(PeerCapabilities.FILE),
            "the build before files",
        )
    }
}
