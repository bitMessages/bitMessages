package com.yet1other.bit.messaging.sim

import app.cash.sqldelight.Query
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.inbox.Inbox
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * Replies, reactions, delete for everyone, read receipts and typing between two phones on the simulated air (ADR draft
 * 2026-12-11).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatExtensionsSimTest {

    private class Pair(val a: SimNode, val b: SimNode)

    private suspend fun TestScope.linkedPair(seed: Long): Pair {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = SimNode("A", air, this, seed * 31 + 1).also { it.start() }
        val b = SimNode("B", air, this, seed * 31 + 2).also { it.start() }
        awaitUntil("a Ready link both ways", maxMs = 60_000) {
            a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
        }
        return Pair(a, b)
    }

    @Test
    fun aReplyArrivesWithItsQuote() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 101)
            val question = p.a.send(p.a.chatWith(p.b), "lunch at 1?")
            awaitUntil("the question is delivered") { p.a.sentStatus()["lunch at 1?"] == "DELIVERED" }

            p.b.send(p.b.chatWith(p.a), "yes", replyTo = question)
            awaitUntil("the reply is delivered") { p.b.sentStatus()["yes"] == "DELIVERED" }

            val reply = p.a.chatRows(p.a.chatWith(p.b)).single { it.body == "yes" }
            assertContentEquals(question.toBytes(), reply.reply_to)
            assertEquals("lunch at 1?", reply.reply_body)
            assertEquals(true, reply.reply_mine, "A wrote the quoted message")
        }

    @Test
    fun reactionsArriveAndOnlyTheNewestSetCounts() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 102)
            val lunch = p.a.send(p.a.chatWith(p.b), "lunch at 1?")
            awaitUntil("the message is delivered") { p.a.sentStatus()["lunch at 1?"] == "DELIVERED" }
            val atB = p.b.chatWith(p.a)

            p.b.react(lunch, "👍", "🔥")
            p.b.react(lunch, "🔥") // at once: the first set may be superseded before it goes out
            awaitUntil("A has B's newest set") { p.a.reactions(p.a.chatWith(p.b)) == listOf("peer:🔥") }
            awaitUntil("B sees its set acked") { p.b.reactions(atB) == listOf("me:🔥") }

            p.b.react(lunch)
            awaitUntil("an empty set removes it at A") { p.a.reactions(p.a.chatWith(p.b)).isEmpty() }
            assertEquals(0, p.a.owedAcks(p.b), "every event acked")
        }

    /** The version rule: max(now, last + 1). With the clock alone the peer would drop the second set as older. */
    @Test
    fun aReactionSetAfterTheClockStepsBackStillReplacesTheOneBefore() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 113)
            val atA = p.a.chatWith(p.b)
            val lunch = p.a.send(atA, "lunch at 1?")
            awaitUntil("the message is delivered") { p.a.sentStatus()["lunch at 1?"] == "DELIVERED" }
            p.b.react(lunch, "👍")
            awaitUntil("A has the first set") { p.a.reactions(atA) == listOf("peer:👍") }

            p.b.wallShiftMs = -60_000 // within what the mesh accepts between two phones
            p.b.react(lunch, "🔥")

            awaitUntil("A has the second set") { p.a.reactions(atA) == listOf("peer:🔥") }
        }

    /** A newer build's emoji: the set is applied without it and acked, and the sender is done (ADR-035 amendment). */
    @Test
    fun anUnknownEmojiIsLeftOutAndTheSetIsAcked() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 112)
            val atA = p.a.chatWith(p.b)
            val atB = p.b.chatWith(p.a)
            val targets = listOf("one", "two").map { p.a.send(atA, it) }
            awaitUntil("delivered") { p.a.runtime.diagnostics().openDeliveries == 0 }
            targets.forEach { p.b.react(it, "😂") }
            awaitUntil("A has B's first sets") {
                p.a.reactions(atA) == listOf("peer:😂", "peer:😂") && p.b.runtime.diagnostics().openDeliveries == 0
            }

            p.b.kill()
            p.b.storeReactions(targets[0], "👍", "new-emoji", "🔥")
            p.b.storeReactions(targets[1], "new-emoji")
            p.b.start()

            awaitUntil("both sets acked", maxMs = 60_000) {
                p.a.reactions(atA) == listOf("peer:👍", "peer:🔥") && p.b.runtime.diagnostics().openDeliveries == 0
            }
            assertEquals(0, p.a.owedAcks(p.b))
            val text = p.b.send(atB, "after them")
            awaitUntil("a text goes", maxMs = 5_000) { p.b.sentStatus()["after them"] == "DELIVERED" }
            p.a.react(text, "👍")
            awaitUntil("and reactions work the other way", maxMs = 5_000) { "peer:👍" in p.b.reactions(atB) }
        }

    @Test
    fun aPhoneWithoutReactionsIsNotSentThemUntilItUpdates() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 103) { testScheduler.currentTime }
            val a = SimNode("A", air, this, 103 * 31 + 1).also { it.start() }
            val old = SimNode("B", air, this, 103 * 31 + 2, capabilities = PeerCapabilities.NONE).also { it.start() }
            awaitUntil("a session", maxMs = 60_000) {
                a.runtime.nearby.value.isNotEmpty() && old.runtime.nearby.value.isNotEmpty()
            }
            val hi = old.send(old.chatWith(a), "hi")
            awaitUntil("the text is delivered") { old.sentStatus()["hi"] == "DELIVERED" }

            a.react(hi, "👋")
            advanceTimeBy(2.minutes)
            assertEquals(
                listOf("me:👋?"),
                a.reactions(a.chatWith(old)),
                "held for a phone that does not announce reactions",
            )
            assertEquals(emptyList(), old.reactions(old.chatWith(a)))

            old.kill()
            old.capabilities = PeerCapabilities.SUPPORTED
            old.start()
            awaitUntil("sent once the updated phone's session announces reactions") {
                old.reactions(old.chatWith(a)) == listOf("peer:👋") && a.reactions(a.chatWith(old)) == listOf("me:👋")
            }
        }

    @Test
    fun deleteForEveryoneRemovesTheMessageAndItsReactionsOnBothPhones() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 104)
            val atA = p.a.chatWith(p.b)
            val atB = p.b.chatWith(p.a)
            val oops = p.a.send(atA, "wrong chat, sorry")
            p.a.send(atA, "see you at 1")
            awaitUntil("both delivered") {
                p.a.sentStatus().values.all { it == "DELIVERED" } && p.a.sentStatus().size == 2
            }
            p.b.react(oops, "😂")
            awaitUntil("A sees the reaction") { p.a.reactions(atA) == listOf("peer:😂") }

            p.a.delete(oops)
            assertEquals(listOf("see you at 1"), p.a.chatRows(atA).map { it.body }, "gone here at once")
            awaitUntil("gone at B too") { p.b.chatRows(atB).map { it.body } == listOf("see you at 1") }
            assertEquals(emptyList(), p.b.reactions(atB), "B's reaction on it went with it")
            awaitUntil("the DELETE is acked") { p.a.runtime.diagnostics().openDeliveries == 0 }
            assertEquals(0, p.b.owedAcks(p.a))
        }

    @Test
    fun aMessageDeletedForEveryoneIsNeverSentAgainSoItCannotComeBackAfterTheRecordExpires() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 109)
            val atB = p.b.chatWith(p.a)
            // B's acks never open at A: A keeps resending, B keeps getting the same message.
            p.a.tamper = { packet ->
                if (packet.type != PacketType.NoiseTransport) packet
                else
                    packet.copy(
                        payload =
                            packet.payload.copyOf().also {
                                it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte()
                            },
                    )
            }
            val oops = p.a.send(p.a.chatWith(p.b), "wrong chat")
            awaitUntil("B has it") { p.b.received() == listOf("wrong chat") }
            advanceTimeBy(40_000) // past the 30 s ack timeout: A has sent it again
            assertTrue(p.a.sentStatus()["wrong chat"] != "DELIVERED", "A never heard the ack")

            p.a.delete(oops)
            p.a.tamper = { it }
            awaitUntil("gone at B") { p.b.chatRows(atB).isEmpty() }
            awaitUntil("the DELETE is acked") { p.a.runtime.diagnostics().openDeliveries == 0 }

            // B's record of the delete is forgotten after 96 h; A must not have anything left to send.
            p.b.kill()
            advanceTimeBy(97 * 60 * 60_000L)
            p.b.start()
            awaitUntil("linked again", maxMs = 60_000) {
                p.a.runtime.nearby.value.isNotEmpty() && p.b.runtime.nearby.value.isNotEmpty()
            }
            advanceTimeBy(10 * 60_000L)
            assertEquals(emptyList(), p.b.chatRows(atB).map { it.body }, "not shown again")
            assertEquals(0, p.a.runtime.diagnostics().openDeliveries)
        }

    /** B cannot open A's packets while [blocked] says so (A resends them after its hop-ack timeout). */
    private fun SimNode.dropFromPeerWhile(blocked: () -> Boolean) {
        tamper = { packet ->
            if (packet.type != PacketType.NoiseTransport || !blocked()) packet
            else
                packet.copy(
                    payload =
                        packet.payload.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() },
                )
        }
    }

    @Test
    fun aReactionThatComesBeforeItsMessageIsHeldAndShownWhenTheMessageComes() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 110)
            val atB = p.b.chatWith(p.a)
            var dropped = 0
            p.b.dropFromPeerWhile { dropped++ < 1 } // the message's first copy is lost
            val m = p.a.send(p.a.chatWith(p.b), "look")
            p.a.react(m, "🔥") // A reacts to its own message at once: the reaction overtakes the resend
            awaitUntil("the message came") { p.b.received() == listOf("look") }
            awaitUntil("the reaction shows") { p.b.reactions(atB) == listOf("peer:🔥") }
            val inbox = p.b.runtime.diagnostics().inbox
            assertEquals(
                listOf(1L, 1L, 0L),
                listOf(inbox.earlyReactionsHeld, inbox.earlyReactionsApplied, inbox.earlyReactionsDropped),
            )
        }

    @Test
    fun aReactionThatComesBeforeItsVoiceNoteIsShownWhenTheNoteComes() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 112)
            val atB = p.b.chatWith(p.a)
            var dropped = 0
            p.b.dropFromPeerWhile { dropped++ < 1 } // the note's first copy is lost, its parts wait for it
            val m =
                p.a.sendVoice(
                    p.a.chatWith(p.b),
                    List(20) { byteArrayOf(30) + ByteArray(30) }.reduce(ByteArray::plus),
                    durationMs = 400,
                )
            p.a.react(m, "🔥")
            awaitUntil("the note came whole") { p.b.mediaState(m) == "COMPLETE" }
            advanceTimeBy(5_000)
            assertEquals(1L, p.b.runtime.diagnostics().inbox.earlyReactionsHeld, "the case: the reaction came first")
            assertEquals(listOf("peer:🔥"), p.b.reactions(atB))
        }

    @Test
    fun aReactionWhoseMessageDoesNotComeWithinFiveMinutesIsDropped() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 111)
            val atB = p.b.chatWith(p.a)
            var blocked = true
            var dropped = 0
            p.b.dropFromPeerWhile { blocked && dropped++ < 1 }
            val m = p.a.send(p.a.chatWith(p.b), "late")
            p.a.react(m, "👍")
            awaitUntil("held") { p.b.runtime.diagnostics().inbox.earlyReactionsHeld == 1L }
            p.b.dropFromPeerWhile { blocked } // nothing more gets through for a while
            advanceTimeBy(Inbox.EARLY_REACTION_HOLD_MS + 1_000)
            assertEquals(1L, p.b.runtime.diagnostics().inbox.earlyReactionsDropped)
            blocked = false
            awaitUntil("the message came after all") { p.b.received() == listOf("late") }
            advanceTimeBy(5_000)
            assertEquals(emptyList(), p.b.reactions(atB), "dropped: it does not come back")
        }

    @Test
    fun readingTheChatLaterSendsOneReadThatReadsEveryDeliveredMessage() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 105)
            p.a.send(p.a.chatWith(p.b), "one")
            p.a.send(p.a.chatWith(p.b), "two")
            awaitUntil("both delivered") { p.a.sentStatus() == mapOf("one" to "DELIVERED", "two" to "DELIVERED") }
            advanceTimeBy(5_000)
            assertEquals(0, p.b.runtime.diagnostics().inbox.readsSent, "not read yet")
            // A duplicate link closed at the start can leave one phone without its session for up to 5 s (see the next
            // test).
            awaitUntil("a session on both", maxMs = 10_000) {
                p.a.runtime.nearby.value.isNotEmpty() && p.b.runtime.nearby.value.isNotEmpty()
            }

            p.b.look(p.b.chatWith(p.a))
            awaitUntil("both read at A") { p.a.sentStatus() == mapOf("one" to "READ", "two" to "READ") }
            awaitUntil("the mark is no longer owed") { p.b.owedRead(p.a) == null }
            p.b.look(p.b.chatWith(p.a))
            advanceTimeBy(5_000)
            assertEquals(
                1L,
                p.b.runtime.diagnostics().inbox.readsSent,
                "one READ; reading again with nothing new sends none",
            )
        }

    /** "Read the last message and go back": the screen's scope ends as the write commits. */
    @Test
    fun aReaderWhoLeavesAsTheMarkIsStoredStillSendsTheRead() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 105)
            val id = p.a.send(p.a.chatWith(p.b), "one")
            awaitUntil("delivered") { p.a.sentStatus() == mapOf("one" to "DELIVERED") }
            advanceTimeBy(5_000)
            awaitUntil("a session on both", maxMs = 10_000) {
                p.a.runtime.nearby.value.isNotEmpty() && p.b.runtime.nearby.value.isNotEmpty()
            }
            val chat = p.b.chatWith(p.a)
            var reader: Job? = null
            val leave = Query.Listener { reader?.cancel() }
            p.b.disk.addListener("chat", listener = leave)

            reader = backgroundScope.launch { p.b.runtime.markReadUpTo(chat, id) }
            reader.join()
            p.b.disk.removeListener("chat", listener = leave)

            assertTrue(reader.isCancelled)
            awaitUntil("read at A", maxMs = 5_000) { p.a.sentStatus() == mapOf("one" to "READ") }
        }

    /**
     * B reads while A may have no session: a READ sealed for A's old session is lost and must go again in the new one.
     */
    @Test
    fun aReadSentWhileThePeerHasNoSessionStillArrives() =
        runTest(timeout = 5.minutes) {
            for (waitMs in listOf(5_000L, 3_000L, 2_000L)) {
                val p = linkedPair(seed = 105)
                p.a.send(p.a.chatWith(p.b), "one")
                p.a.send(p.a.chatWith(p.b), "two")
                awaitUntil("delivered") { p.a.sentStatus() == mapOf("one" to "DELIVERED", "two" to "DELIVERED") }
                advanceTimeBy(waitMs)

                p.b.look(p.b.chatWith(p.a))
                awaitUntil("read at A after $waitMs ms", maxMs = 15_000) {
                    p.a.sentStatus() == mapOf("one" to "READ", "two" to "READ")
                }
                awaitUntil("no longer owed", maxMs = 5_000) { p.b.owedRead(p.a) == null }
                val sent = p.b.runtime.diagnostics().inbox.readsSent
                p.b.look(p.b.chatWith(p.a))
                advanceTimeBy(5_000)
                assertEquals(
                    sent,
                    p.b.runtime.diagnostics().inbox.readsSent,
                    "reading again with nothing new sends none",
                )
                p.a.kill()
                p.b.kill()
            }
        }

    @Test
    fun aMessageReadAsItArrivesSendsTheMarkOnItsAck() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 106)
            val atB = p.b.chatWith(p.a)
            p.a.send(p.a.chatWith(p.b), "are you there?")
            // The chat is open at B: it is read as soon as it is shown, inside the ack's 200 ms batch window.
            awaitUntil("shown at B", stepMs = 20) { p.b.chatRows(atB).isNotEmpty() }
            p.b.look(atB)

            awaitUntil("read at A") { p.a.sentStatus()["are you there?"] == "READ" }
            advanceTimeBy(5_000)
            val inbox = p.b.runtime.diagnostics().inbox
            assertEquals(
                1L to 0L,
                inbox.readMarksOnAcks to inbox.readsSent,
                "one DELIVERY_ACK carried it, no READ of its own",
            )
        }

    @Test
    fun aPhoneWithoutReadReceiptsIsNotSentAMark() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 107) { testScheduler.currentTime }
            val a =
                SimNode("A", air, this, 107 * 31 + 1, capabilities = PeerCapabilities(PeerCapabilities.REACTIONS))
                    .also { it.start() }
            val b = SimNode("B", air, this, 107 * 31 + 2).also { it.start() }
            awaitUntil("a session", maxMs = 60_000) {
                a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
            }
            a.send(a.chatWith(b), "hi")
            awaitUntil("delivered") { a.sentStatus()["hi"] == "DELIVERED" }

            b.look(b.chatWith(a))
            advanceTimeBy(30_000)
            assertEquals(0L, b.runtime.diagnostics().inbox.readsSent)
            assertEquals("DELIVERED", a.sentStatus()["hi"])
            assertEquals(true, b.owedRead(a) != null, "kept, for when that phone updates")
        }

    @Test
    fun typingShowsAtThePeerAndEndsOnStopMessageOrTimeout() =
        runTest(timeout = 5.minutes) {
            val p = linkedPair(seed = 108)
            val atA = p.a.chatWith(p.b)

            p.a.typing(atA, true)
            awaitUntil("B sees A typing", stepMs = 100) { p.a.self in p.b.runtime.typing.value }
            p.a.typing(atA, true)
            p.a.typing(atA, true) // every keystroke: no packet until the refresh time
            p.a.typing(atA, false)
            awaitUntil("a stop ends it", stepMs = 100) { p.b.runtime.typing.value.isEmpty() }
            p.a.typing(atA, false)

            p.a.typing(atA, true)
            awaitUntil("typing again", stepMs = 100) { p.a.self in p.b.runtime.typing.value }
            p.a.send(atA, "here")
            awaitUntil("the message ends it") { p.b.runtime.typing.value.isEmpty() && p.b.received() == listOf("here") }

            p.a.typing(atA, true) // the message ended it at B: the next keystroke is a new start at once
            awaitUntil("typing after the message", stepMs = 100) { p.a.self in p.b.runtime.typing.value }
            advanceTimeBy(5_000)
            p.a.typing(atA, true) // within 10 s of the last start: not sent again
            advanceTimeBy(11_000)
            assertEquals(emptySet(), p.b.runtime.typing.value, "15 s with no renewal: stopped")
            p.a.typing(atA, true)
            awaitUntil("a start after 10 s goes", stepMs = 100) { p.a.self in p.b.runtime.typing.value }
            advanceTimeBy(16_000)
            val before = p.a.runtime.diagnostics().mesh.packetsOut
            p.a.typing(atA, false) // B dropped it already: no stop goes
            advanceTimeBy(1_000)
            assertEquals(before, p.a.runtime.diagnostics().mesh.packetsOut, "no stop packet")
        }

    @Test
    fun typingIsNotSentToAPhoneThatDoesNotAnnounceIt() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 109) { testScheduler.currentTime }
            val a = SimNode("A", air, this, 109 * 31 + 1).also { it.start() }
            val old = SimNode("B", air, this, 109 * 31 + 2, capabilities = PeerCapabilities.NONE).also { it.start() }
            awaitUntil("a session", maxMs = 60_000) {
                a.runtime.nearby.value.isNotEmpty() && old.runtime.nearby.value.isNotEmpty()
            }
            advanceTimeBy(5_000) // link keepalives and hop acks settle

            val before = a.runtime.diagnostics().mesh.packetsOut
            a.typing(a.chatWith(old), true)
            advanceTimeBy(1_000)
            assertEquals(before, a.runtime.diagnostics().mesh.packetsOut, "no TYPING for a phone without it")
            assertEquals(emptySet(), old.runtime.typing.value)
        }

    @Test
    fun typingIsNotSentWithoutADirectLink() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 110) { testScheduler.currentTime }
            // A's mesh lists no neighbour, as if its session with B ran over a relay.
            val a =
                SimNode(
                        "A",
                        air,
                        this,
                        110 * 31 + 1,
                        wrapRouter = { router ->
                            object : MeshRouter by router {
                                override val neighbors: StateFlow<Set<PeerId>> = MutableStateFlow(emptySet())

                                override fun sendDirected(
                                    to: PeerId,
                                    type: PacketType,
                                    payload: ByteArray,
                                    padded: Boolean,
                                    via: LinkId?,
                                ) = router.sendDirected(to, type, payload, padded, via)
                            }
                        },
                    )
                    .also { it.start() }
            val b = SimNode("B", air, this, 110 * 31 + 2).also { it.start() }
            awaitUntil("a session", maxMs = 60_000) {
                listOf(a, b).all { it.runtime.diagnostics().sessions.handshakesCompleted > 0 } &&
                    b.runtime.nearby.value.isNotEmpty()
            }
            advanceTimeBy(5_000)
            assertEquals(
                emptySet(),
                a.runtime.nearby.value,
                "a session alone is not nearby: only a Ready link to the peer is",
            )

            val before = a.runtime.diagnostics().mesh.packetsOut
            a.typing(a.chatWith(b), true)
            advanceTimeBy(1_000)
            assertEquals(before, a.runtime.diagnostics().mesh.packetsOut, "typing is never sent over a relay")
            assertEquals(emptySet(), b.runtime.typing.value)

            a.send(a.chatWith(b), "hi") // messages still go
            awaitUntil("the text is delivered") { a.sentStatus()["hi"] == "DELIVERED" }
        }
}
