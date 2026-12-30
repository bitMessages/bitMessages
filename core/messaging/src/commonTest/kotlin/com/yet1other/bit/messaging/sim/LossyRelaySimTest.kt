package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A and B reach each other only through R, which acks what it takes and then may lose it (Ruslan's request). */
class LossyRelaySimTest {
    /** A directed packet that R passes on: not the announces and live texts it relays (HAS_RECIPIENT, 05 §5.2). */
    private fun forwarded(frame: ByteArray, cls: TrafficClass) =
        cls == TrafficClass.Relay && frame[3].toInt() and 1 != 0

    @Test
    fun aReadThatTheRelayAckedAndLostReachesTheSenderAfterAll() =
        runTest(timeout = 5.minutes) {
            // Review 3.5 finding 14: B's READ gets R's custody ack (epoch 0) and goes no further. It must not stay
            // "on the way": B sends it again on the end-to-end timeout, and A shows READ.
            val air = SimAir(backgroundScope, 11) { testScheduler.currentTime }
            var lose = false
            var lost = 0
            val a = SimNode("A", air, this, 11L * 31 + 1).also { it.start() }
            val r =
                SimNode(
                        "R",
                        air,
                        this,
                        11L * 31 + 3,
                        wrapLinks = { real ->
                            object : LinkManager by real {
                                // A forward is lost after R took it (and acked it with epoch 0); "written" is never
                                // called.
                                override fun send(
                                    link: LinkId,
                                    channel: Channel,
                                    frame: ByteArray,
                                    cls: TrafficClass,
                                    onWritten: (() -> Unit)?,
                                ): SendResult =
                                    if (lose && forwarded(frame, cls)) SendResult.Queued.also { lost++ }
                                    else real.send(link, channel, frame, cls, onWritten)
                            }
                        },
                    )
                    .also { it.start() }
            val b = SimNode("B", air, this, 11L * 31 + 2).also { it.start() }
            awaitUntil("A and B have a session", maxMs = 60_000) {
                b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
            }
            air.setInRange("A", "B", false) // as in RelaySimTest: a peer counts as reachable over R for 3 min
            awaitUntil("A and B only through R", maxMs = 60_000) {
                b.self !in a.runtime.nearby.value &&
                    r.self in a.runtime.nearby.value &&
                    r.self in b.runtime.nearby.value
            }
            a.send(a.chatWith(b), "hi")
            awaitUntil("delivered through R", maxMs = 120_000) { a.sentStatus()["hi"] == "DELIVERED" }
            advanceTimeBy(2_000)

            lose = true
            b.look(b.chatWith(a))
            awaitUntil("R took the READ and lost it", maxMs = 5_000) { lost > 0 }
            advanceTimeBy(25_000) // R's own resends are lost too
            runCurrent()
            assertEquals("DELIVERED", a.sentStatus()["hi"], "the READ never came")
            lose = false
            awaitUntil("A shows READ", maxMs = 40_000) { a.sentStatus()["hi"] == "READ" }
            assertTrue(b.runtime.diagnostics().inbox.acksResentUnconfirmed >= 1)
            advanceTimeBy(120_000)
            runCurrent()
            assertTrue(
                b.runtime.diagnostics().inbox.acksResentUnconfirmed <= 2 * 2,
                "bounded: at most 2 per ack or READ",
            )
        }

    @Test
    fun aDeliveryAckLostWithBothResendsEndsAtDeliveredWithTheSendersNextCopy() =
        runTest(timeout = 5.minutes) {
            // ADR-030 amendment 2, item 8: R acks B's DELIVERY_ACK (epoch 0) and loses it, and both of B's resends too.
            // B
            // then counts it as done and its row goes. A's copy after its end-to-end timeout, same id, gets a fresh
            // ack.
            // A's copies are lost too while B gives up: a duplicate that came while the row was still there would start
            // a new ack of its own, and the test would no longer show the answer to one that comes after.
            val air = SimAir(backgroundScope, 13) { testScheduler.currentTime }
            lateinit var a: SimNode
            var lose = false
            var loseToB = false
            var lost = 0
            a = SimNode("A", air, this, 13L * 31 + 1).also { it.start() }
            val r =
                SimNode(
                        "R",
                        air,
                        this,
                        13L * 31 + 3,
                        wrapLinks = { real ->
                            object : LinkManager by real {
                                // What R forwards toward A, and toward B once B has the message.
                                override fun send(
                                    link: LinkId,
                                    channel: Channel,
                                    frame: ByteArray,
                                    cls: TrafficClass,
                                    onWritten: (() -> Unit)?,
                                ): SendResult {
                                    val toA = real.links.value[link]?.neighborHint == a.self
                                    return if (forwarded(frame, cls) && (lose && toA || loseToB && !toA))
                                        SendResult.Queued.also { if (toA) lost++ }
                                    else real.send(link, channel, frame, cls, onWritten)
                                }
                            }
                        },
                    )
                    .also { it.start() }
            val b = SimNode("B", air, this, 13L * 31 + 2).also { it.start() }
            awaitUntil("A and B have a session", maxMs = 60_000) {
                b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
            }
            air.setInRange("A", "B", false)
            awaitUntil("A and B only through R", maxMs = 60_000) {
                b.self !in a.runtime.nearby.value &&
                    r.self in a.runtime.nearby.value &&
                    r.self in b.runtime.nearby.value
            }

            lose = true
            a.send(a.chatWith(b), "hi")
            awaitUntil("B has it", maxMs = 30_000) { b.received() == listOf("hi") }
            loseToB = true
            awaitUntil("B gave its ack up after two resends", maxMs = 150_000) {
                b.runtime.diagnostics().inbox.acksGivenUp >= 1 && b.owedAcks(a) == 0
            }
            // At least, for a link that goes adds sends that the two do not count, and R sends its own copies again.
            val acks = b.runtime.diagnostics().inbox
            assertTrue(acks.acksResentUnconfirmed >= 2, "both resends went out: $acks")
            assertTrue(lost >= acks.acksSent, "everything B sent was lost at R: $lost of $acks")
            assertTrue(
                acks.acksResentOnLinkDrop <= 10 && acks.acksSent <= 3 * (1 + acks.acksResentOnLinkDrop),
                "bounded: $acks",
            )
            assertEquals(0L, b.runtime.diagnostics().inbox.duplicateMessagesReceived, "no copy of A came meanwhile")
            assertTrue(a.sentStatus()["hi"] != "DELIVERED", "A never got an ack")
            lose = false
            loseToB = false
            awaitUntil("A's next copy ends at Delivered", maxMs = 330_000) { a.sentStatus()["hi"] == "DELIVERED" }
            assertEquals(listOf("hi"), b.received(), "stored once")
            assertTrue(b.runtime.diagnostics().inbox.duplicateMessagesReceived >= 1, "it came as a duplicate")
        }

    @Test
    fun aReadGivenUpAfterBothResendsIsCoveredByTheNextRead() =
        runTest(timeout = 5.minutes) {
            // ADR-030 amendment 2, item 8: B's READ and both resends are lost at R, and B counts it as done. READ is
            // cumulative (readUpTo): the next one, for a later message, makes the first message READ on A too.
            val air = SimAir(backgroundScope, 17) { testScheduler.currentTime }
            lateinit var a: SimNode
            var lose = false
            a = SimNode("A", air, this, 17L * 31 + 1).also { it.start() }
            val r =
                SimNode(
                        "R",
                        air,
                        this,
                        17L * 31 + 3,
                        wrapLinks = { real ->
                            object : LinkManager by real {
                                override fun send(
                                    link: LinkId,
                                    channel: Channel,
                                    frame: ByteArray,
                                    cls: TrafficClass,
                                    onWritten: (() -> Unit)?,
                                ): SendResult =
                                    if (lose && forwarded(frame, cls) && real.links.value[link]?.neighborHint == a.self)
                                        SendResult.Queued
                                    else real.send(link, channel, frame, cls, onWritten)
                            }
                        },
                    )
                    .also { it.start() }
            val b = SimNode("B", air, this, 17L * 31 + 2).also { it.start() }
            awaitUntil("A and B have a session", maxMs = 60_000) {
                b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
            }
            air.setInRange("A", "B", false)
            awaitUntil("A and B only through R", maxMs = 60_000) {
                b.self !in a.runtime.nearby.value &&
                    r.self in a.runtime.nearby.value &&
                    r.self in b.runtime.nearby.value
            }
            a.send(a.chatWith(b), "one")
            awaitUntil("delivered through R", maxMs = 120_000) { a.sentStatus()["one"] == "DELIVERED" }
            // Over R the DELIVERY_ACK of "one" is given up after its resends too: let that end first, so that what
            // follows counts only the READ (item 8 review, point 5: deltas, not totals).
            awaitUntil("B's ack of one is done", maxMs = 120_000) { b.owedAcks(a) == 0 }
            advanceTimeBy(1_000)
            val before = b.runtime.diagnostics().inbox

            lose = true
            b.look(b.chatWith(a))
            awaitUntil("B gave its READ up after two resends", maxMs = 150_000) {
                b.runtime.diagnostics().inbox.acksGivenUp > before.acksGivenUp
            }
            val after = b.runtime.diagnostics().inbox
            assertEquals(3L, after.readsSent - before.readsSent, "the READ and its two resends")
            assertEquals(1L, after.acksGivenUp - before.acksGivenUp, "given up once")
            assertEquals(2L, after.acksResentUnconfirmed - before.acksResentUnconfirmed, "after its two resends")
            assertEquals("DELIVERED", a.sentStatus()["one"], "the READ was lost")
            lose = false

            a.send(a.chatWith(b), "two")
            awaitUntil("B has the second", maxMs = 60_000) { b.received() == listOf("one", "two") }
            b.look(b.chatWith(a))
            awaitUntil("both READ on A", maxMs = 60_000) { a.sentStatus() == mapOf("one" to "READ", "two" to "READ") }
        }
}
