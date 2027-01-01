package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechSendResult
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** TALK_FRAME at the router: only between two phones, over the link that the other one proved to be at. */
@OptIn(ExperimentalCoroutinesApi::class)
class TalkFramesTest {
    private val me = PeerId(1)
    private val anna = PeerId(2)
    private val bob = PeerId(3)
    private val links = FakeLinks(me)
    private val toAnna = links.ready(1, anna)
    private val toBob = links.ready(2, bob)
    private val got = mutableListOf<ReceivedTalkFrame>()
    private val frame = TalkFrame(7, 0, ByteArray(TalkFrame.SEALED_SIZE) { 9 })

    private fun TestScope.router(): DefaultMeshRouter {
        val router =
            DefaultMeshRouter(
                me,
                links,
                backgroundScope,
                { currentTime },
                { NOW + currentTime },
                RandomBytes { size -> ByteArray(size) { 100 } },
            )
        router.setBound(mapOf(anna to toAnna))
        backgroundScope.launch { router.talkFrames.collect { got += it } }
        return router
    }

    private fun packet(from: PeerId = anna, to: PeerId = me, hops: Int = 0, payload: ByteArray = frame.encode()) =
        PacketCodec.encode(
            MeshPacket(PacketType.TalkFrame, 7, hops, false, false, NOW, PacketId(1), from, to, payload, null),
        )

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    @Test
    fun aFrameGoesOverTheProvedLinkAlone() = test {
        val router = router()

        assertEquals(SpeechSendResult.Queued, router.sendTalkFrame(anna, frame))
        assertEquals(SpeechSendResult.LinkGone, router.sendTalkFrame(bob, frame), "a link, but not proved")

        val sent = links.speech.single()
        assertEquals(toAnna, sent.link)
        assertEquals(7, sent.talk)
        assertEquals(158, sent.bytes.size)
        assertTrue(links.sent.isEmpty())
    }

    @Test
    fun framesAreHandedOverAlsoTwiceTheSame() = test {
        router()

        repeat(2) { links.deliver(toAnna, packet()) }

        assertEquals(listOf(anna, anna), got.map { it.from })
        assertContentEquals(frame.sealed, got.first().frame.sealed)
        assertTrue(links.hopAcksSent.isEmpty())
    }

    @Test
    fun nothingElseIsTakenOrPassedOn() = test {
        val router = router()

        links.deliver(toBob, packet())
        links.deliver(toAnna, packet(from = bob))
        links.deliver(toBob, packet(from = bob))
        links.deliver(toAnna, packet(to = bob))
        links.deliver(toAnna, packet(hops = 1))
        links.deliver(toAnna, packet(payload = ByteArray(10)))

        assertTrue(got.isEmpty())
        assertTrue(links.sent.isEmpty() && links.speech.isEmpty())
        assertEquals(6, router.counters.value.talkFrameDrops)
    }
}
