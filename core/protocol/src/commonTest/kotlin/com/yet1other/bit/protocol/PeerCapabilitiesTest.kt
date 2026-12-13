package com.yet1other.bit.protocol

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PeerCapabilitiesTest {

    private val all = PeerCapabilities(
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
            PeerCapabilities.decode(byteArrayOf(0x01, 0x01, 0x05, 0x02, 0x02, 0x00, 0x00)),
            "an unknown optional field from a later build is skipped",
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
        assertEquals(PeerCapabilities.NONE, assertNotNull(HandshakePayload.decode(broken)).capabilities, "the session still forms")
    }

    @Test
    fun eachSideLearnsWhatTheOtherUnderstands() = runTest {
        val p = sessionPair(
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
}
