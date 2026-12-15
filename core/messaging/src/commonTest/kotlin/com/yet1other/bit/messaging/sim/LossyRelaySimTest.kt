package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** A and B reach each other only through R, which acks what it takes and then may lose it (Ruslan's request). */
class LossyRelaySimTest {
    @Test
    fun aReadThatTheRelayAckedAndLostReachesTheSenderAfterAll() = runTest(timeout = 5.minutes) {
        // Review 3.5 finding 14: B's READ gets R's custody ack (epoch 0) and goes no further. It must not stay
        // "on the way": B sends it again on the end-to-end timeout, and A shows READ.
        val air = SimAir(backgroundScope, 11) { testScheduler.currentTime }
        var lose = false
        var lost = 0
        val a = SimNode("A", air, this, 11L * 31 + 1).also { it.start() }
        val r = SimNode("R", air, this, 11L * 31 + 3, wrapLinks = { real ->
            object : LinkManager by real {
                // A forward is lost after R took it (and acked it with epoch 0); "written" is never called.
                override fun send(link: LinkId, channel: Channel, frame: ByteArray, cls: TrafficClass, onWritten: (() -> Unit)?): SendResult =
                    if (lose && cls == TrafficClass.Relay) SendResult.Queued.also { lost++ } else real.send(link, channel, frame, cls, onWritten)
            }
        }).also { it.start() }
        val b = SimNode("B", air, this, 11L * 31 + 2).also { it.start() }
        awaitUntil("A and B have a session", maxMs = 60_000) { b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value }
        air.setInRange("A", "B", false) // as in RelaySimTest: a peer counts as reachable over R for 3 min
        awaitUntil("A and B only through R", maxMs = 60_000) {
            b.self !in a.runtime.nearby.value && r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
        }
        a.send(a.chatWith(b), "hi")
        awaitUntil("delivered through R", maxMs = 120_000) { a.sentStatus()["hi"] == "DELIVERED" }
        advanceTimeBy(2_000)

        lose = true
        b.markRead(b.chatWith(a))
        awaitUntil("R took the READ and lost it", maxMs = 5_000) { lost > 0 }
        advanceTimeBy(25_000) // R's own resends are lost too
        runCurrent()
        assertEquals("DELIVERED", a.sentStatus()["hi"], "the READ never came")
        lose = false
        awaitUntil("A shows READ", maxMs = 40_000) { a.sentStatus()["hi"] == "READ" }
        assertTrue(b.runtime.diagnostics().inbox.acksResentUnconfirmed >= 1)
        advanceTimeBy(120_000)
        runCurrent()
        assertTrue(b.runtime.diagnostics().inbox.acksResentUnconfirmed <= 2 * 2, "bounded: at most 2 per ack or READ")
    }

    @Test
    fun aDeliveryAckLostWithBothResendsEndsAtDeliveredWithTheSendersNextCopy() = runTest(timeout = 5.minutes) {
        // ADR-030 amendment 2, item 8: R acks B's DELIVERY_ACK (epoch 0) and loses it, and both of B's resends too. B
        // then counts it as done and its row goes. A's copy after its end-to-end timeout, same id, gets a fresh ack.
        // A's copies are lost too while B gives up: a duplicate that came while the row was still there would start
        // a new ack of its own, and the test would no longer show the answer to one that comes after.
        val air = SimAir(backgroundScope, 13) { testScheduler.currentTime }
        lateinit var a: SimNode
        var lose = false
        var loseToB = false
        var lost = 0
        a = SimNode("A", air, this, 13L * 31 + 1).also { it.start() }
        val r = SimNode("R", air, this, 13L * 31 + 3, wrapLinks = { real ->
            object : LinkManager by real {
                // What R forwards toward A, and toward B once B has the message.
                override fun send(link: LinkId, channel: Channel, frame: ByteArray, cls: TrafficClass, onWritten: (() -> Unit)?): SendResult {
                    val toA = real.links.value[link]?.neighborHint == a.self
                    return if (cls == TrafficClass.Relay && (lose && toA || loseToB && !toA)) SendResult.Queued.also { if (toA) lost++ }
                    else real.send(link, channel, frame, cls, onWritten)
                }
            }
        }).also { it.start() }
        val b = SimNode("B", air, this, 13L * 31 + 2).also { it.start() }
        awaitUntil("A and B have a session", maxMs = 60_000) { b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value }
        air.setInRange("A", "B", false)
        awaitUntil("A and B only through R", maxMs = 60_000) {
            b.self !in a.runtime.nearby.value && r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
        }

        lose = true
        a.send(a.chatWith(b), "hi")
        awaitUntil("B has it", maxMs = 30_000) { b.received() == listOf("hi") }
        loseToB = true
        awaitUntil("B gave its ack up after two resends", maxMs = 150_000) {
            b.runtime.diagnostics().inbox.acksGivenUp >= 1 && b.owedAcks(a) == 0
        }
        assertEquals(3, lost, "the ack and both resends, lost")
        assertEquals(0L, b.runtime.diagnostics().inbox.duplicateMessagesReceived, "no copy of A came meanwhile")
        assertTrue(a.sentStatus()["hi"] != "DELIVERED", "A never got an ack")
        lose = false
        loseToB = false
        awaitUntil("A's next copy ends at Delivered", maxMs = 330_000) { a.sentStatus()["hi"] == "DELIVERED" }
        assertEquals(listOf("hi"), b.received(), "stored once")
        assertTrue(b.runtime.diagnostics().inbox.duplicateMessagesReceived >= 1, "it came as a duplicate")
    }
}
