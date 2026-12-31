package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.group.model.Withdrawn
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.group.GroupEpoch
import com.yet1other.bit.messaging.group.GroupInner
import com.yet1other.bit.messaging.group.GroupList
import com.yet1other.bit.messaging.group.GroupPadding
import com.yet1other.bit.messaging.group.model.GroupHead
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.IdentityPacketSigner
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.GroupEpochId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Groups when a phone dies in the middle, comes back with an older state, or lies. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupFaultSimTest {

    private val write = Regex("^\\s*(INSERT|UPDATE|DELETE|REPLACE)", RegexOption.IGNORE_CASE)

    private suspend fun TestScope.group(vararg nodes: SimNode) {
        nodes.forEach { it.start() }
        // Two phones that hear each other over a third one have a session only when somebody writes.
        nodes.drop(1).forEach { nodes[0].send(nodes[0].chatWith(it), "hello") }
        awaitUntil("everybody has a session with the first") {
            nodes[0].invitable().containsAll(nodes.drop(1).map { it.self })
        }
        nodes[0].createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("asked") { nodes.all { it.group() != null } }
        nodes.drop(1).forEach { it.join() }
        awaitUntil("everybody knows that all joined") {
            nodes.all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } }
        }
    }

    /** Fails when this phone encrypted two different things with one key. */
    private suspend fun SimNode.usedNoKeyTwice() {
        val epochs = epochs().open
        val used = HashMap<Triple<GroupEpochId, GroupChain, Long>, String>()
        for ((stamp, message) in groupSaid) {
            val epoch =
                epochs.firstOrNull { GroupOuter.tag(it.tagKey, stamp.timestampMs).contentEquals(message.tag) }
                    ?: continue
            val head =
                GroupHead.decode(
                    GroupOuter.mask(
                        epoch.headKey,
                        stamp.sender.toBytes(),
                        stamp.timestampMs,
                        stamp.packetId.value.toBytes(),
                        message.head,
                    ),
                )!!
            val before = used.put(Triple(epoch.id, head.chain, head.counter), message.ciphertext.toHex())
            assertTrue(
                before == null || before == message.ciphertext.toHex(),
                "$name: the key of ${head.chain} ${head.counter} twice",
            )
        }
    }

    /**
     * The process of [node] dies before its [n]th write from now, to the database or the key store. Returns whether it
     * came that far.
     */
    private fun dieAt(node: SimNode, n: Int): () -> Boolean {
        var writes = 0
        fun step(): Boolean = ++writes >= n
        node.disk.fails = { sql -> write.containsMatchIn(sql) && step() }
        node.store.onWrite = { if (step()) throw CancellationException("dead") }
        return { writes >= n }
    }

    private fun live(node: SimNode) {
        node.kill()
        node.disk.works()
        node.store.onWrite = {}
        node.start()
    }

    @Test
    fun aCrashBetweenAnyTwoWritesOfASendLosesNoTextAndUsesNoKeyTwice() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 71) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 711)
            val b = groupNode("B", air, this, 712)
            group(a, b)
            val sure = ArrayList<String>()
            var n = 1
            while (true) {
                val died = dieAt(a, n)
                for (i in 1..2) {
                    val text = "$n.$i"
                    val result =
                        try {
                            a.runtime.groups.sendText(a.group()!!.chat_id, text, null)
                        } catch (_: Exception) {
                            null
                        }
                    if (result == SendResult.Committed) sure += text
                    testScheduler.advanceTimeBy(1_500)
                }
                // It hears of B too: "what I have" is written in this time.
                testScheduler.advanceTimeBy(8_000)
                val isOver = !died()
                live(a)
                if (isOver) break
                n++
            }
            assertTrue(n > 10, "$n places to die at")
            awaitUntil("B has all that was said to be sent") { b.groupTexts().containsAll(sure) }
            a.say("after all")
            awaitUntil("the same on both") { b.groupTexts() == a.groupTexts() && a.groupTexts().last() == "after all" }
            assertEquals(b.groupTexts().distinct(), b.groupTexts())
            a.usedNoKeyTwice()
        }

    @Test
    fun aCrashBetweenAnyTwoWritesOfReceivingAndJoiningHeals() =
        runTest(timeout = 10.minutes) {
            // From the invitation to the first texts, each time in a new group: B dies at the nth write of all that.
            var n = 1
            while (true) {
                val air = SimAir(backgroundScope, 72) { testScheduler.currentTime }
                val a = groupNode("A$n", air, this, 721)
                val b = groupNode("B$n", air, this, 722)
                a.start()
                b.start()
                awaitUntil("they met") { b.self in a.invitable() }
                val died = dieAt(b, n)
                a.createGroup("Trip", b)
                testScheduler.advanceTimeBy(3_000)
                repeat(3) { a.say("early $it") }
                testScheduler.advanceTimeBy(3_000)
                try {
                    if (b.group() != null) b.runtime.groups.join(b.group()!!.chat_id)
                } catch (_: Exception) {}
                testScheduler.advanceTimeBy(3_000)
                a.say("late")
                testScheduler.advanceTimeBy(10_000)
                val isOver = !died()
                live(b)
                awaitUntil("asked, dead at $n") { b.group() != null }
                if (b.group()!!.membership == GroupState.INVITED) b.join()
                awaitUntil("everything once, dead at $n") {
                    b.groupTexts() == listOf("early 0", "early 1", "early 2", "late")
                }
                b.say("me too")
                awaitUntil("B is heard, dead at $n") { a.groupTexts().last() == "me too" }
                a.say("last")
                awaitUntil("both ways, dead at $n") { a.receipt("last") == "1/1" }
                b.usedNoKeyTwice()
                a.kill()
                b.kill()
                if (isOver) break
                n += 1
            }
            assertTrue(n > 20, "$n places to die at")
        }

    @Test
    fun aCrashOfTheCreatorBetweenAnyTwoWritesOfAChangeHeals() =
        runTest(timeout = 10.minutes) {
            var n = 1
            while (true) {
                val air = SimAir(backgroundScope, 73) { testScheduler.currentTime }
                val (a, b, c) = List(3) { groupNode("${"ABC"[it]}$n", air, this, 731L + it) }
                group(a, b, c)
                val died = dieAt(a, n)
                try {
                    a.runtime.groups.remove(a.group()!!.chat_id, c.self)
                } catch (_: Exception) {}
                testScheduler.advanceTimeBy(20_000)
                val isOver = !died()
                live(a)
                val chat = a.group()!!.chat_id
                if (a.groups.peopleNow(chat).size == 3) a.runtime.groups.remove(chat, c.self)
                awaitUntil("C hears it, dead at $n") { c.group()?.membership == GroupState.REMOVED }
                a.say("two of us")
                awaitUntil("B reads on, dead at $n") {
                    b.groupTexts() == listOf("two of us") && a.receipt("two of us") == "1/1"
                }
                assertEquals(emptyList(), c.groupTexts())
                a.usedNoKeyTwice()
                listOf(a, b, c).forEach { it.kill() }
                if (isOver) break
                n++
            }
            assertTrue(n > 5, "$n places to die at")
        }

    @Test
    fun aKeyStoreOlderThanTheDatabaseUsesNoKeyTwice() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 74) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 741)
            val b = groupNode("B", air, this, 742)
            group(a, b)
            a.say("0")
            val old = a.store.copy()
            repeat(40) { a.say("${it + 1}") }
            awaitUntil("B has all") { b.groupTexts().size == 41 }
            a.kill()
            a.store.restore(old)
            a.start()
            a.say("after")
            awaitUntil("B has it too") { b.groupTexts().lastOrNull() == "after" && a.receipt("after") == "1/1" }
            a.usedNoKeyTwice()
        }

    @Test
    fun aPhoneRestoredAsAWholeGoesOnAfterWhatTheOthersHaveOfIt() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 75) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 751)
            val b = groupNode("B", air, this, 752)
            group(a, b)
            a.say("0")
            val old = a.store.copy()
            repeat(40) { a.say("${it + 1}") }
            awaitUntil("B has all") { b.groupTexts().size == 41 }
            a.kill()
            // The database as it was after the first text, which had counter 1.
            a.sql("DELETE FROM group_message WHERE sender IS NULL AND kind = 'TEXT' AND counter > 1")
            a.sql("DELETE FROM group_packet WHERE author = 0 AND counter > 1")
            a.sql("UPDATE group_seen SET counter = 1 WHERE author = 0")
            a.store.restore(old)
            a.start()
            awaitUntil("they compared what they have") { b.self in a.runtime.nearby.value }
            testScheduler.advanceTimeBy(20_000)
            a.say("after")
            awaitUntil("B has it too") { b.groupTexts().lastOrNull() == "after" && a.receipt("after") == "1/1" }
            a.usedNoKeyTwice()
        }

    @Test
    fun whoWasAwayWhileOver1024TextsExpiredReadsTheNextOne() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 76) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 761)
            val b = groupNode("B", air, this, 762)
            group(a, b)
            b.say("hi")
            awaitUntil("A has it") { a.groupTexts() == listOf("hi") }
            b.kill()
            a.runtime.stop()
            repeat(1_500) { a.say("old $it") }
            a.kill()
            listOf(a, b).forEach { it.wallShiftMs = 4 * 86_400_000L }
            a.start()
            a.say("new")
            b.start()
            awaitUntil("B reads the new one") { b.groupTexts() == listOf("hi", "new") }
            awaitUntil("A knows") { a.receipt("new") == "1/1" }
            assertEquals(1, b.runtime.diagnostics().groups.farJumps)
            b.say("hi again")
            a.say("newer")
            awaitUntil("and on") { b.groupTexts().last() == "newer" && a.groupTexts().contains("hi again") }
            a.usedNoKeyTwice()
        }

    @Test
    fun strangersFormerMembersAndLiarsChangeNothing() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 77) { testScheduler.currentTime }
            val (a, b, liar, stranger) = List(4) { groupNode("${"ABLS"[it]}", air, this, 771L + it) }
            stranger.start()
            group(a, b, liar)
            a.say("one")
            awaitUntil("all have it") { listOf(b, liar).all { it.groupTexts() == listOf("one") } }
            testScheduler.advanceTimeBy(60_000)
            val epoch = liar.epochs().open.single()
            val me = epoch.people.getValue(epoch.me)
            fun counters() = b.runtime.diagnostics().groups
            fun SimNode.throwIn(chain: GroupChain, counter: Long, ciphertext: ByteArray, tag: ByteArray? = null) =
                mesh.broadcastGroup { stamp ->
                    GroupMessage(
                        tag ?: GroupOuter.tag(epoch.tagKey, stamp.timestampMs),
                        GroupOuter.mask(
                            epoch.headKey,
                            stamp.sender.toBytes(),
                            stamp.timestampMs,
                            stamp.packetId.value.toBytes(),
                            GroupHead(chain, counter).encode(),
                        ),
                        ciphertext,
                    )
                }
            val text = GroupPadding.pad(GroupInner.text("lie", a.now(), null, 0).single())
            val before = counters()

            // Somebody who has the tag, and even the text, but is not in the list.
            stranger.throwIn(GroupChain.Content, 2, me.sender.seal(GroupChain.Content, epoch.own.content, text))
            // A member with the place of another one, with a counter far ahead, and with noise.
            val asA = epoch.people.getValue(0).sender
            liar.throwIn(GroupChain.Content, 2, asA.seal(GroupChain.Content, epoch.others.getValue(0).content, text))
            liar.throwIn(GroupChain.Content, 0x7FFF_FFFF, ByteArray(GroupMessage.CIPHERTEXTS[0]))
            liar.throwIn(GroupChain.State, 60_000, ByteArray(GroupMessage.CIPHERTEXTS[0]))
            liar.throwIn(GroupChain.Content, 2, ByteArray(GroupMessage.CIPHERTEXTS[0]), tag = ByteArray(8))
            testScheduler.advanceTimeBy(5_000)
            assertEquals(before.fromStrangers + 1, counters().fromStrangers)
            assertTrue(counters().unreadable >= before.unreadable + 2)
            assertEquals(before.tooFar + 1, counters().tooFar)
            assertEquals(listOf("one"), b.groupTexts())

            liar.send(liar.chatWith(b), "hello")
            awaitUntil("a session") { b.self in liar.sessions.established.value }
            // Lists: of a member who is no creator, signed by nobody, without B, with garbage in it.
            val row = b.group()!!
            val people =
                b.groups.peopleNow(row.chat_id).map {
                    GroupPerson(it.idx.toInt(), it.since, it.fingerprint, it.noise_key, it.signing_key, it.nickname)
                }
            val key = ByteArray(32) { 7 }
            val check = GroupEpochKeys.of(row.group_id, 2, key).keyCheck
            suspend fun invite(people: List<GroupPerson>, signature: ByteArray) =
                liar.sessions.send(
                    b.self,
                    InnerPayload.encode(
                        GroupPayload.Invite(
                            MessageId.of(ByteArray(16)),
                            row.nonce,
                            2,
                            2,
                            "Mine",
                            1,
                            key,
                            people,
                            signature,
                            setOf(0),
                        ),
                    ),
                )
            invite(people, ByteArray(64))
            val list = GroupList("Mine", 1, 2, 2, people)
            val signed = list.sign(liar.epochs().own.signing.privateKey, row.group_id, check)
            invite(people, signed)
            invite(people.filter { it.index != 1 }, signed)
            liar.sessions.send(
                b.self,
                InnerPayload.encode(
                    GroupPayload.KeyUpdate(MessageId.of(ByteArray(16)), row.group_id, 2, 2, check, list.hash, signed),
                ),
            )
            liar.sessions.send(
                b.self,
                InnerPayload.encode(
                    GroupPayload.KeyUpdate(
                        MessageId.of(ByteArray(16)),
                        row.group_id,
                        2,
                        2,
                        check,
                        list.hash,
                        signed,
                        base = 1,
                        key = key,
                    ),
                ),
            )
            testScheduler.advanceTimeBy(5_000)
            assertEquals(before.listsRefused + 5, counters().listsRefused)
            assertEquals(1, b.group()!!.revision)

            // "I have more of you than you wrote": costs counters, no text and no tick.
            val next = epoch.own.state.at(epoch.own.state.counter + 40)
            val lie = GroupPadding.pad(GroupInner.encode(GroupInner.Have(mapOf(1 to 0xFFFF_FFFFL))))
            liar.throwIn(GroupChain.State, next.counter, me.sender.seal(GroupChain.State, next, lie))
            testScheduler.advanceTimeBy(5_000)
            b.say("two")
            assertEquals("0/2", b.receipt("two"), "the liar says so of what did not exist")
            awaitUntil("A has it") { a.groupTexts() == listOf("one", "two") }
            // Its own chain went 40 ahead with the lie, so what it says honestly now looks like a replay: that costs
            // only its own tick.
            testScheduler.advanceTimeBy(60_000)
            assertEquals("1/2", b.receipt("two"))
            assertEquals(0, counters().failures)

            // Out: with the keys of the old epoch, and a clock that is right.
            a.runtime.groups.remove(a.group()!!.chat_id, liar.self)
            awaitUntil("B knows") { b.group()!!.revision == 2L }
            testScheduler.advanceTimeBy(20 * 60_000)
            val strangers = counters().fromStrangers
            liar.throwIn(GroupChain.Content, 2, me.sender.seal(GroupChain.Content, epoch.own.content, text))
            testScheduler.advanceTimeBy(5_000)
            assertEquals(strangers + 1, counters().fromStrangers)
            assertEquals(listOf("one", "two"), b.groupTexts())
            b.usedNoKeyTwice()
        }

    @Test
    fun onlyPeopleThisPhoneCanInviteAndNamesThatFit() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 78) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 781)
            val b = groupNode("B", air, this, 782)
            a.start()
            b.start()
            awaitUntil("met") { b.self in a.invitable() }
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create(" ", setOf(b.self)))
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create("x".repeat(49), setOf(b.self)))
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create("Trip", setOf(a.self)))
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create("Trip", setOf(PeerId(5))))
            a.runtime.block(b.self)
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create("Trip", setOf(b.self)))
            assertEquals(null, a.group())
            assertTrue(a.store.copy().keys.none { it.startsWith("group") }, "no key of a group that is not there")
        }

    /**
     * The wipe seals the database, then the mesh ends, then the keys go: the end of the mesh must not bring one back.
     */
    @Test
    fun afterTheSealOfAWipeNoKeyIsWritten() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 79) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 791)
            val b = groupNode("B", air, this, 792)
            group(a, b)
            b.say("one")
            awaitUntil("A has it") { a.groupTexts() == listOf("one") }
            var writes = 0
            a.wipeGate.seal()
            a.store.restore(emptyMap())
            a.store.onWrite = { writes++ }
            val chat = b.group()!!.chat_id
            for (call in
                listOf<suspend () -> Unit>(
                    { a.runtime.groups.sendText(chat, "late", null) },
                    { a.runtime.groups.create("Late", setOf(b.self)) },
                    { a.runtime.groups.remove(chat, b.self) },
                )) {
                // Nobody sees it: the scope of the caller is gone in a wipe.
                assertFailsWith<CancellationException> { call() }
            }
            b.say("two")
            testScheduler.advanceTimeBy(5_000)
            a.runtime.stop()
            testScheduler.advanceTimeBy(5_000)
            assertEquals(0, writes)
            assertEquals(emptyMap(), a.store.copy())
        }

    /** A and B in a group, and then A alone, with "0" everywhere. */
    private suspend fun TestScope.alone(seed: Long): Pair<SimNode, SimNode> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = groupNode("A", air, this, seed * 10 + 1)
        val b = groupNode("B", air, this, seed * 10 + 2)
        group(a, b)
        a.say("0")
        awaitUntil("B has it and says so") { a.receipt("0") == "1/1" }
        b.kill()
        awaitUntil("A is alone") { a.runtime.nearby.value.isEmpty() && a.mesh.neighbors.value.isEmpty() }
        return a to b
    }

    @Test
    fun aTextDeletedBeforeALinkTookItDoesNotGoOutAndHoldsNothingUp() =
        runTest(timeout = 5.minutes) {
            val (a, b) = alone(80)
            val long = "x".repeat(3_000)
            listOf("1", "2", long, "3", "4").forEach { a.say(it) }
            assertEquals(2, a.unsay("2", long))
            assertEquals(1, a.unsay("4"))
            assertEquals(listOf("0", "1", "3"), a.groupTexts())
            a.kill()
            a.start()
            // Over a start: the counters of "4" are still to be named.
            a.say("5")
            b.start()
            awaitUntil("B has the rest") { b.groupTexts() == listOf("0", "1", "3", "5") }
            awaitUntil("and A knows") { listOf("1", "3", "5").all { a.receipt(it) == "1/1" } }
            testScheduler.advanceTimeBy(10 * 60_000)
            assertEquals(listOf("0", "1", "3", "5"), b.groupTexts())
            a.usedNoKeyTwice()
            assertEquals(0, b.runtime.diagnostics().groups.unreadable)
        }

    @Test
    fun theLastTextDeletedLeavesNothingToRepeat() =
        runTest(timeout = 5.minutes) {
            val (a, b) = alone(81)
            a.say("1")
            assertEquals(1, a.unsay("1"))
            val said = a.groupSaid.size
            b.start()
            awaitUntil("they met") { a.runtime.nearby.value.isNotEmpty() }
            testScheduler.advanceTimeBy(20 * 60_000)
            assertEquals(listOf("0"), b.groupTexts())
            assertTrue(a.groupSaid.size - said < 10, "${a.groupSaid.size - said} packets about nothing")
            a.say("2")
            awaitUntil("on it goes") { b.groupTexts() == listOf("0", "2") && a.receipt("2") == "1/1" }
            a.usedNoKeyTwice()
        }

    @Test
    fun aTextThatWentOutIsDeletedOnlyHere() =
        runTest(timeout = 5.minutes) {
            val (a, b) = alone(82)
            b.start()
            awaitUntil("they met") { a.mesh.neighbors.value.isNotEmpty() }
            a.say("1")
            assertEquals(1, a.unsay("1"))
            a.say("2")
            awaitUntil("B has both") { b.groupTexts() == listOf("0", "1", "2") }
            assertEquals(listOf("0", "2"), a.groupTexts())
        }

    /** So many counters cannot be named: the text goes out rather than hold up all after it. */
    @Test
    fun moreThanOnePacketCanNameIsNotHeldBack() =
        runTest(timeout = 5.minutes) {
            val (a, b) = alone(83)
            repeat(1_030) { a.say("n$it") }
            assertEquals(1, a.unsay("n0"))
            b.start()
            awaitUntil("B has all of them", 4 * 60 * 60_000L, stepMs = 5_000) { b.groupTexts().size == 1_031 }
            a.usedNoKeyTwice()
        }

    @Test
    fun aCrashBetweenAnyTwoWritesOfADeleteLeavesItWholeOrUndone() =
        runTest(timeout = 10.minutes) {
            var n = 1
            while (true) {
                val (a, b) = alone(84L + n)
                listOf("1", "2", "3").forEach { a.say(it) }
                val died = dieAt(a, n)
                try {
                    a.unsay("2")
                } catch (_: Exception) {}
                val isOver = !died()
                live(a)
                val left = a.groupTexts()
                assertTrue(
                    left == listOf("0", "1", "3") || left == listOf("0", "1", "2", "3") && !isOver,
                    "$left, dead at $n",
                )
                b.start()
                awaitUntil("B has the same, dead at $n") { b.groupTexts() == left }
                a.say("4")
                awaitUntil("and on, dead at $n") { a.receipt("4") == "1/1" && a.receipt("3") == "1/1" }
                a.usedNoKeyTwice()
                a.kill()
                b.kill()
                if (isOver) break
                n++
            }
            assertTrue(n > 5, "$n places to die at")
        }

    /** A content packet that [this] signs, as it is kept and handed on, whatever its counter and time. */
    private suspend fun SimNode.frame(epoch: GroupEpoch, counter: Long, atMs: Long, ciphertext: ByteArray): ByteArray {
        val id = Random(counter + atMs).nextBytes(8)
        val head =
            GroupOuter.mask(epoch.headKey, self.toBytes(), atMs, id, GroupHead(GroupChain.Content, counter).encode())
        val packet =
            MeshPacket(
                type = PacketType.GroupMessage,
                initialTtl = MeshPacket.MAX_TTL,
                hops = 0,
                padded = true,
                fragmentOfSigned = false,
                timestampMs = atMs,
                packetId = PacketId(PeerId.of(id).value),
                sender = self,
                recipient = null,
                payload = GroupMessage(GroupOuter.tag(epoch.tagKey, atMs), head, ciphertext).encode(),
                signature = null,
            )
        return PacketCodec.encode(
            packet.withSignature(IdentityPacketSigner(epochs().own).sign(PacketCodec.signedBytes(packet))),
        )
    }

    private suspend fun SimNode.hand(to: SimNode, vararg frames: ByteArray) =
        sessions.send(to.self, InnerPayload.encode(GroupPayload.Data(frames.toList())))

    /**
     * Who invites is a member and joined, so what they hand over is kept until Join; the counter in it proves nothing.
     */
    @Test
    fun aCounterFromTheEndOfTheWorldCostsNothingBeforeJoinAndAfterIt() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 90) { testScheduler.currentTime }
            val liar = groupNode("L", air, this, 901)
            val b = groupNode("B", air, this, 902)
            liar.start()
            b.start()
            awaitUntil("met") { b.self in liar.invitable() }
            liar.createGroup("Trip", b)
            awaitUntil("asked") { b.group() != null }
            testScheduler.advanceTimeBy(5_000)
            val epoch = liar.epochs().open.single()
            val old = liar.now() - 72 * 3_600_000L + 30 * 60_000L
            val noise = ByteArray(GroupMessage.CIPHERTEXTS[0])
            val tooFar = b.runtime.diagnostics().groups.tooFar
            // Far, and as far as is kept.
            liar.hand(b, liar.frame(epoch, 0xFFFF_FFF0, old, noise), liar.frame(epoch, 1_024, old, noise))
            testScheduler.advanceTimeBy(5_000)
            assertEquals(tooFar + 1, b.runtime.diagnostics().groups.tooFar)
            val chat = b.group()!!.chat_id
            assertEquals(1, b.groups.waiting(chat, 9).size)
            // They are 72 h old at the next sweep.
            testScheduler.advanceTimeBy(2 * 3_600_000L)
            assertEquals(0, b.groups.waiting(chat, 9).size)
            assertEquals(emptyMap(), b.groups.seenOfMember(chat, 1, 1))
            b.join()
            awaitUntil("the other one knows") {
                liar.groups.peopleNow(liar.group()!!.chat_id).all { it.joined_epoch != null }
            }
            liar.hand(b, liar.frame(epoch, 0xFFFF_FFF0, liar.now(), noise))
            liar.say("true")
            awaitUntil("it goes on") { b.groupTexts() == listOf("true") && liar.receipt("true") == "1/1" }
            assertEquals(1, b.groups.seenOfMember(chat, 1, 1)[0])
        }

    /** Whatever the database says, one turn hashes a bounded part of it, and the chain gets there all the same. */
    @Test
    fun aChainFarBehindTheDatabaseCatchesUpInSteps() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 91) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 911)
            val b = groupNode("B", air, this, 912)
            group(a, b)
            b.say("one")
            awaitUntil("A has it") { a.groupTexts() == listOf("one") }
            val chat = a.group()!!.chat_id
            a.groups.has(chat, 1, member = 0, mapOf(1 to 5_000L))
            val epochs = a.epochs()
            val chain = { epochs.open.single().others.getValue(1).content.counter }
            val from = chain()
            val steps = ArrayList<Long>()
            while (epochs.isBehind) {
                epochs.catchUp()
                steps += chain() - from
            }
            assertEquals(listOf(1_024L, 2_048L, 3_072L, 4_096L, 5_001L - from), steps)
        }

    /** What the groups do can take long. A private message and the stop of the mesh wait for none of it. */
    @Test
    fun aTurnThatHangsHoldsUpNeitherPrivateMessagesNorTheStop() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 92) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 921)
            val b = groupNode("B", air, this, 922)
            group(a, b)
            val chat = a.group()!!.chat_id
            val gate = CompletableDeferred<Unit>()
            a.store.onWrite = { gate.await() }
            val sending = launch { a.runtime.groups.sendText(chat, "slow", null) }
            val leaving = launch { a.runtime.groups.leave(chat) }
            testScheduler.advanceTimeBy(1_000)
            assertTrue(sending.isActive && leaving.isActive)
            val private = a.send(a.chatWith(b), "quick")
            awaitUntil("delivered") { a.status(private) == "DELIVERED" }
            val stop = launch { a.runtime.stop() }
            testScheduler.advanceTimeBy(10_000)
            assertTrue(stop.isCompleted, "the mesh stops")
            assertTrue(sending.isActive)
            gate.complete(Unit)
            testScheduler.advanceTimeBy(1_000)
            assertTrue(sending.isCompleted && leaving.isCompleted)
            assertEquals(null, a.group())
        }

    /** The last word of C in the old epoch is handed over when D has its index. */
    @Test
    fun aLateLeftDoesNotTakeOutWhoHasTheIndexNow() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 93) { testScheduler.currentTime }
            val (a, b, c, d) = List(4) { groupNode("${"ABCD"[it]}", air, this, 931L + it) }
            d.start()
            group(a, b, c)
            val old = c.epochs().open.single()
            val key = old.own.content
            val left =
                old.people
                    .getValue(old.me)
                    .sender
                    .seal(GroupChain.Content, key, GroupPadding.pad(GroupInner.encode(GroupInner.Left(c.now(), 0))))
            val late = c.frame(old, key.counter, c.now(), left)
            val chat = a.group()!!.chat_id
            a.runtime.groups.remove(chat, c.self)
            a.send(a.chatWith(d), "hello")
            awaitUntil("met") { d.self in a.invitable() }
            a.runtime.groups.add(chat, setOf(d.self))
            awaitUntil("asked") { d.group() != null }
            d.join()
            awaitUntil("D is in") {
                a.groups.peopleNow(chat).any { PeerId.of(it.peer_id) == d.self && it.joined_epoch != null }
            }
            assertEquals(2L, a.groups.peopleNow(chat).single { PeerId.of(it.peer_id) == d.self }.idx, "the index of C")
            b.hand(a, late)
            testScheduler.advanceTimeBy(60_000)
            assertEquals(
                setOf(0L, 1L, 2L),
                a.groups.peopleNow(chat).filter { it.left_epoch == null }.map { it.idx }.toSet(),
            )
            assertEquals(GroupState.MEMBER, d.group()?.membership)
        }

    /** The database has it, and says that it failed: an error behind the commit. */
    @Test
    fun aWriteThatFailsAfterItsCommitGivesNoCounterOutAgain() =
        runTest(timeout = 4.minutes) {
            val air = SimAir(backgroundScope, 94) { testScheduler.currentTime }
            var isFailing = false
            fun <T> T.orFail(): T = also { if (isFailing) error("after the commit") }
            val a =
                groupNode(
                    "A",
                    air,
                    this,
                    941,
                    wrapGroups = { rows ->
                        object : GroupDao by rows {
                            override suspend fun sent(
                                chatId: Long,
                                packets: List<NewGroupPacket>,
                                text: NewGroupText?,
                                nowMs: Long,
                            ) = rows.sent(chatId, packets, text, nowMs).orFail()

                            override suspend fun delete(
                                chatId: Long,
                                messageIds: List<ByteArray>,
                                withdrawn: List<Withdrawn>,
                            ) = rows.delete(chatId, messageIds, withdrawn).orFail()
                        }
                    },
                )
            val b = groupNode("B", air, this, 942)
            group(a, b)
            b.kill()
            testScheduler.advanceTimeBy(60_000)
            val chat = a.group()!!.chat_id
            suspend fun counters() =
                a.groups.packetsAfter(chat, 1, author = 0, counter = 0, count = 99).associate {
                    it.counter to it.packet.toHex()
                }

            a.say("gone")
            a.say("stays")
            isFailing = true
            assertFailsWith<Exception> { a.unsay("gone") }
            isFailing = false
            assertEquals(listOf("stays"), a.groupTexts())
            val renumbered = counters()
            a.say("after it")
            assertEquals(renumbered, counters().filterKeys { it in renumbered }, "nothing took their place")
            assertEquals(renumbered.size + 1, counters().size)

            isFailing = true
            assertFailsWith<Exception> { a.runtime.groups.sendText(chat, "said to have failed", null) }
            isFailing = false
            val before = counters()
            a.say("last")
            assertEquals(before, counters().filterKeys { it in before })
            assertEquals(before.size + 1, counters().size)

            val all = listOf("stays", "after it", "said to have failed", "last")
            b.start()
            awaitUntil("B has all of them, with their ticks") {
                b.groupTexts() == all && all.all { a.receipt(it) == "1/1" }
            }
            a.usedNoKeyTwice()
        }

    /** Every way a list of this phone changes: it is in the newest one each time, and so is the creator. */
    @Test
    fun everyListThatIsStoredHasThisPhoneInIt() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 95) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 951)
            val b = groupNode("B", air, this, 952)
            val c = groupNode("C", air, this, 953)
            group(a, b, c)
            val chat = a.group()!!.chat_id
            suspend fun check(what: String, membership: String) {
                assertEquals(membership, b.group()!!.membership, what)
                for (node in listOf(a, b)) {
                    val people = node.groups.peopleNow(node.group()!!.chat_id)
                    assertTrue(
                        people.any { PeerId.of(it.peer_id) == node.self } &&
                            PeerId.of(people.first().peer_id) == a.self,
                        "$what, ${node.name}",
                    )
                    assertEquals(0, node.epochs().broken, what)
                }
            }
            check("joined", GroupState.MEMBER)
            a.runtime.groups.remove(chat, c.self)
            a.runtime.groups.add(chat, setOf(c.self))
            awaitUntil("two lists in a row") { b.group()!!.revision == a.group()!!.revision }
            check("two lists in a row", GroupState.MEMBER)
            a.runtime.groups.remove(chat, b.self)
            awaitUntil("out") { b.group()!!.membership == GroupState.REMOVED }
            check("removed", GroupState.REMOVED)
            a.runtime.groups.add(chat, setOf(b.self))
            awaitUntil("asked again") { b.group()!!.membership == GroupState.INVITED }
            check("asked again", GroupState.INVITED)
            a.runtime.groups.rename(chat, "Trip 2")
            testScheduler.advanceTimeBy(30_000)
            check("changed while it was asked", GroupState.INVITED)
            b.runtime.groups.leave(b.group()!!.chat_id)
            check("declined, back to the old one", GroupState.REMOVED)
            awaitUntil("A knows") { a.groups.peopleNow(chat).none { PeerId.of(it.peer_id) == b.self } }
            a.runtime.groups.add(chat, setOf(b.self))
            awaitUntil("asked a third time") { b.group()!!.membership == GroupState.INVITED }
            b.join()
            check("joined again", GroupState.MEMBER)
            listOf(a, b).forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
        }

    /** Damage, or a database that came from somewhere else: that group is left out, and nothing else stops. */
    @Test
    fun aGroupWithoutThisPhoneInItIsLeftOutAndTheOthersGoOn() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 96) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 961)
            val b = groupNode("B", air, this, 962)
            group(a, b)
            val good = a.group()!!.chat_id
            val bad = (a.runtime.groups.create("Other", emptySet()) as CreateGroupResult.Created).chat.value
            a.kill()
            a.sql("UPDATE group_member SET peer_id = X'0102030405060708' WHERE chat_id = $bad")
            a.start()
            testScheduler.advanceTimeBy(10_000)
            assertEquals(1, a.runtime.diagnostics().groups.broken)
            val groups = a.runtime.groups
            assertEquals(GroupChangeResult.NotAllowed, groups.remove(bad, b.self))
            assertEquals(GroupChangeResult.NotAllowed, groups.rename(bad, "X"))
            assertEquals(GroupChangeResult.NotAllowed, groups.add(bad, setOf(b.self)))
            assertEquals(SendResult.NoSuchChat, groups.sendText(bad, "x", null))
            assertEquals(false, groups.join(bad))
            assertEquals(0, groups.delete(bad, emptyList()))
            assertEquals(SendResult.Committed, groups.sendText(good, "goes on", null))
            awaitUntil("the other group goes on") { b.groupTexts() == listOf("goes on") }
            // The user can get rid of it, keys too.
            groups.leave(bad)
            assertEquals(listOf(good), a.groups.groups().map { it.chat_id })
            testScheduler.advanceTimeBy(3_700_000)
            assertEquals(
                0 to 1,
                a.runtime.diagnostics().groups.broken to a.store.copy().getValue("group.index").split(',').size,
            )
            assertEquals(0, a.runtime.diagnostics().groups.failures)
        }

    /**
     * One of the two entries of an epoch does not open any more, or the index of all. [other]: a second group of A's,
     * whose keys are whole.
     */
    @Test
    fun aKeyEntryThatDoesNotOpenStopsOnlyItsOwnEpochAndNoKeyIsUsedTwice() =
        runTest(timeout = 5.minutes) {
            for ((round, entry) in listOf("own", "rest", "index").withIndex()) for (isCreator in listOf(false, true)) {
                val what = "$entry, ${if (isCreator) "of the creator" else "of a member"}"
                val seed = 800L + round * 10 + if (isCreator) 1 else 0
                val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
                val a = groupNode("A$seed", air, this, seed * 10)
                val b = groupNode("B$seed", air, this, seed * 10 + 1)
                group(a, b)
                // Somebody away has no key yet, so the creator keeps it: B gets the same one again, and must not begin
                // its chains anew.
                val away = groupNode("C$seed", air, this, seed * 10 + 2)
                away.start()
                a.send(a.chatWith(away), "hello")
                awaitUntil("met") { away.self in a.invitable() }
                away.kill()
                a.runtime.groups.add(a.group()!!.chat_id, setOf(away.self))
                awaitUntil("the second epoch") { b.group()!!.epoch == 2L }
                val hurt = if (isCreator) a else b
                val whole = if (isCreator) b else a
                // Alone in it: nobody could send its key again.
                val alone = (hurt.runtime.groups.create("Alone", emptySet()) as CreateGroupResult.Created).chat.value
                val chat = whole.group()!!.chat_id
                val row = whole.group()!!
                val mine = hurt.groups.groups().first { it.group_id.contentEquals(row.group_id) }.chat_id
                repeat(3) { hurt.say("before $it", mine) }
                awaitUntil("$what: heard") { "before 2" in whole.groupTexts() }
                // Each "what I have" says something else, so the chain of these is checked too.
                repeat(3) {
                    whole.say("early $it")
                    awaitUntil("$what: had") { whole.receipt("early $it") == "1/1" }
                }
                testScheduler.advanceTimeBy(60_000)

                hurt.kill()
                val name = "group.${row.group_id.toHex()}.2"
                hurt.store.damaged +=
                    when (entry) {
                        "own" -> "$name.own"
                        "rest" -> name
                        else -> "group.index"
                    }
                hurt.start()
                testScheduler.advanceTimeBy(5_000)
                assertEquals(
                    SendResult.Committed,
                    hurt.runtime.groups.sendText(alone, "the other group goes on", null),
                    what,
                )
                assertEquals(0, hurt.runtime.diagnostics().groups.failures, what)
                whole.say("to who lost it")
                awaitUntil("$what: whole again") {
                    hurt.runtime.groups.sendText(mine, "after", null) == SendResult.Committed
                }
                awaitUntil("$what: read on") { "after" in whole.groupTexts() }
                whole.say("and back")
                awaitUntil("$what: it says it has all") { whole.receipt("and back") == "1/1" }
                // A lost epoch of the creator's is over: there is a new one at once.
                assertEquals(
                    if (isCreator && entry != "index") 3L else 2L,
                    whole.groups.groups().single { it.chat_id == chat }.epoch,
                    what,
                )
                testScheduler.advanceTimeBy(3_600_000)
                hurt.usedNoKeyTwice()
                whole.usedNoKeyTwice()

                hurt.runtime.groups.leave(alone)
                assertEquals(1, hurt.groups.groups().size, what)
                hurt.kill()
                whole.kill()
            }
        }
}
