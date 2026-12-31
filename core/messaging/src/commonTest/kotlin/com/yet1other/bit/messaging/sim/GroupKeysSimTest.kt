package com.yet1other.bit.messaging.sim

import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.messaging.group.GroupEpoch
import com.yet1other.bit.messaging.group.GroupRun
import com.yet1other.bit.messaging.group.Groups
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.GroupEpochId
import com.yet1other.bit.vault.GroupKeyStore
import com.yet1other.bit.vault.MemberChains
import com.yet1other.bit.vault.OwnChains
import com.yet1other.bit.vault.StoredGroupKeys
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The keys of a group that are passed do not stay in the memory, and the ones in use are never taken with them. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupKeysSimTest {

    /** Every chain key that one phone was seen with. */
    private class Seen(private val node: SimNode) {
        private val keys = mutableListOf<ChainKey>()
        val passed
            get() = keys.count { it.isDestroyed }

        val allPassed
            get() = keys.all { it.isDestroyed }

        private fun MemberChains.both() = listOf(content, state)

        private fun GroupEpoch.keys() = own.both() + stored.both() + others.values.flatMap { it.both() }

        suspend fun check(what: String) {
            val now = node.engineEpochs().flatMap { it.keys() }
            assertEquals(
                now.size,
                now.distinctBy { key -> keys.indexOfFirst { it === key }.takeIf { it >= 0 } ?: key }.size,
                "$what: no key in two places",
            )
            for (key in now) if (keys.none { it === key }) keys += key
            for (key in keys) assertEquals(
                now.none { it === key },
                key.isDestroyed,
                "$what: ${node.name}, a key of counter ${key.counter}",
            )
        }
    }

    private suspend fun TestScope.group(vararg nodes: SimNode): Long {
        nodes.forEach { it.start() }
        awaitUntil("sessions") { nodes.first().invitable().containsAll(nodes.drop(1).map { it.self }) }
        val chat = nodes.first().createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("asked") { nodes.drop(1).all { it.group() != null } }
        nodes.drop(1).forEach { it.join() }
        awaitUntil("joined") {
            nodes.all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } }
        }
        return chat
    }

    @Test
    fun aPassedChainKeyIsDestroyedOnBothSides() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 81) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 811)
            val b = groupNode("B", air, this, 812)
            val c = groupNode("C", air, this, 813)
            val chat = group(a, b, c)
            val seen = listOf(a, b, c).map(::Seen)
            suspend fun check(what: String) = seen.forEach { it.check(what) }
            check("the start")
            // More than are written ahead, and one of many parts.
            val texts = List(20) { "text $it" } + "x".repeat(4_096)
            for (text in texts) {
                a.say(text)
                check("said $text".take(20))
            }
            b.say("me too")
            awaitUntil("all have all") { listOf(a, b, c).all { it.groupTexts().size == texts.size + 1 } }
            awaitUntil("all ticks") { a.receipt("text 19") == "2/2" && b.receipt("me too") == "2/2" }
            check("received")
            seen.forEach { assertTrue(it.passed > 4, "${it.passed}") }

            assertEquals(GroupChangeResult.Done, a.runtime.groups.remove(chat, c.self))
            awaitUntil("C is out") { c.group()!!.membership == GroupState.REMOVED && b.group()!!.revision == 2L }
            check("a new epoch")
            a.say("after")
            awaitUntil("it goes on") { b.groupTexts().contains("after") && a.receipt("after") == "1/1" }
            check("the end")
            listOf(a, b, c).forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
        }

    /** What a refusal takes back is the key it was, and what a failure reads again are new ones. */
    @Test
    fun aRefusedSendKeepsTheChainWhole() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 82) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 821)
            val b = groupNode("B", air, this, 822)
            val chat = group(a, b)
            val seen = Seen(a)
            seen.check("the start")
            a.disk.fails = { sql -> sql.contains("INTO group_message(") }
            repeat(3) { assertFailsWith<Exception> { a.runtime.groups.sendText(chat, "refused", null) } }
            a.disk.works()
            a.say("one")
            seen.check("after the refused")
            awaitUntil("it opens there") { b.groupTexts() == listOf("one") && a.receipt("one") == "1/1" }
            seen.check("the end")
        }

    /** The key of an epoch opens all of it, from every author: it goes when everybody has it. */
    @Test
    fun theKeyOfTheEpochIsZeroedWhenEverybodyHasIt() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 83) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 831)
            val b = groupNode("B", air, this, 832)
            listOf(a, b).forEach { it.start() }
            awaitUntil("a session") { b.self in a.invitable() }
            a.createGroup("Trip", b)
            val epoch = a.engineEpochs().single()
            val key = assertNotNull(epoch.key)
            assertTrue(key.any { it != 0.toByte() })
            awaitUntil("asked") { b.group() != null }
            b.join()
            awaitUntil("the key is gone") { epoch.key == null }
            assertContentEquals(ByteArray(32), key)
            assertEquals(null, b.engineEpochs().single().key)
        }

    /** The bytes that opened, for a new group and for a new epoch. The inbox reads first, so they are zeros here. */
    @Test
    fun theOpenedInvitationIsZeroed() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 85) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 851)
            val b = groupNode("B", air, this, 852)
            val c = groupNode("C", air, this, 853)
            b.start()
            val came = mutableListOf<ByteArray>()
            val collecting =
                backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    b.sessions.received.collect { came += it.inner }
                }
            listOf(a, c).forEach { it.start() }
            awaitUntil("sessions") { a.invitable().containsAll(listOf(b.self, c.self)) }
            val chat = a.createGroup("Trip", b, c)
            awaitUntil("asked") { b.group() != null && c.group() != null }
            listOf(b, c).forEach { it.join() }
            awaitUntil("joined") {
                listOf(a, b, c).all { node ->
                    node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null }
                }
            }
            a.runtime.groups.remove(chat, c.self)
            awaitUntil("a new epoch") { b.group()!!.epoch == 2L }
            a.say("it opens")
            awaitUntil("it is there") { b.groupTexts() == listOf("it opens") }
            collecting.cancel()
            val zeroed = came.filter { bytes -> bytes.all { it == 0.toByte() } }
            assertTrue(zeroed.size >= 2, "the invitation and the new epoch: ${zeroed.map { it.size }}")
            val codes = (came - zeroed.toSet()).map { it[0].toInt() }.toSet()
            assertTrue(GroupPayload.INVITE !in codes && GroupPayload.KEY_UPDATE !in codes, "$codes")
        }

    @Test
    fun theKeyOfARefusedInvitationIsZeroedToo() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 86) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 861)
            val b = groupNode("B", air, this, 862)
            group(a, b)
            val engine = b.runtime.groups as Groups
            val row = b.group()!!
            val keys = mutableListOf<ByteArray>()
            fun key() = ByteArray(32) { 7 }.also { keys += it }
            fun id() = MessageId.of(ByteArray(16) { keys.size.toByte() })
            fun invite() =
                GroupPayload.Invite(id(), ByteArray(16), 1, 1, "Camp", 0, key(), emptyList(), ByteArray(64), emptySet())
            fun update(group: ByteArray, base: Long) =
                GroupPayload.KeyUpdate(
                    id(),
                    group,
                    9,
                    9,
                    ByteArray(8),
                    ByteArray(32),
                    ByteArray(64),
                    base = base,
                    key = key(),
                )
            suspend fun check(what: String) {
                testScheduler.advanceTimeBy(2_000)
                keys.forEachIndexed { n, key -> assertContentEquals(ByteArray(32), key, "$what: $n") }
                keys.clear()
            }
            engine.received(a.self, invite())
            check("not signed")
            engine.received(PeerId(0x1234), invite())
            check("of nobody we know")
            engine.received(a.self, update(ByteArray(16), base = 1))
            check("of a group that is not here")
            engine.received(a.self, update(row.group_id, base = 1))
            check("not signed, of a group that is here")
            val dropped = b.runtime.diagnostics().groups.dropped
            repeat(400) { engine.received(a.self, invite()) }
            check("a full mailbox")
            assertTrue(b.runtime.diagnostics().groups.dropped > dropped)
            // While the run ends.
            val stop = launch(start = CoroutineStart.UNDISPATCHED) { b.runtime.stop() }
            repeat(5) { engine.received(a.self, invite()) }
            stop.join()
            engine.received(a.self, invite())
            b.start()
            check("the mesh was off")
            a.say("still a group")
            awaitUntil("it goes on") { b.groupTexts() == listOf("still a group") }
        }

    @Test
    fun whoLeavesKeepsNoKeys() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 84) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 841)
            val b = groupNode("B", air, this, 842)
            group(a, b)
            val seen = Seen(b)
            seen.check("the start")
            val epoch = b.engineEpochs().single()
            val outer = listOf(epoch.tagKey, epoch.headKey)
            val before = a.runtime.diagnostics().groups.received
            b.runtime.groups.leave(b.group()!!.chat_id)
            assertEquals(emptyList(), b.engineEpochs())
            outer.forEach { assertContentEquals(ByteArray(32), it) }
            // Zeros would make a tag and a mask too.
            assertFailsWith<IllegalStateException> { epoch.tagKey }
            assertFailsWith<IllegalStateException> { epoch.headKey }
            seen.check("left")
            awaitUntil("A reads the last words, which need both keys") {
                a.runtime.diagnostics().groups.received == before + 1
            }
            awaitUntil("and knows") {
                a.groups.peopleNow(a.group()!!.chat_id).none { it.idx != 0L && it.left_epoch == null }
            }
        }

    /** They are read again for each thing that the user does meanwhile, and that goes out with the next run. */
    @Test
    fun withTheMeshOffNoKeyIsInTheMemory() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 87) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 871)
            val b = groupNode("B", air, this, 872)
            val chat = group(a, b)
            a.say("on")
            // By a HAVE of B: the place of that chain is only in the memory until it is stored.
            awaitUntil("it opens there") { b.groupTexts() == listOf("on") && a.receipt("on") == "1/1" }
            val seen = Seen(a)
            seen.check("the start")
            val epoch = a.engineEpochs().single()
            val outer = listOf(epoch.tagKey, epoch.headKey)
            val counter = epoch.others.values.single().state.counter

            assertTrue(a.epochs().open.single().others.values.single().state.counter < counter)
            a.runtime.stop()
            runCurrent()
            assertTrue(epoch.isDestroyed)
            outer.forEach { assertContentEquals(ByteArray(32), it) }
            assertTrue(seen.allPassed)

            repeat(3) { a.say("off $it") }
            val again = a.engineEpochs().single()
            assertTrue(again !== epoch && again.isDestroyed, "read for one turn")
            assertTrue(again.others.values.single().state.counter >= counter, "what moved in the run was stored")

            a.start()
            awaitUntil("it goes on") {
                b.groupTexts() == listOf("on", "off 0", "off 1", "off 2") && a.receipt("off 2") == "1/1"
            }
            b.say("and back")
            awaitUntil("both ways") { "and back" in a.groupTexts() }
            assertEquals(1, a.engineEpochs().count { !it.isDestroyed })
            assertEquals(chat, a.group()!!.chat_id)
            assertEquals(0, a.runtime.diagnostics().groups.failures)
        }

    /** Else a text that was deleted before anybody had it goes out: only so many counters can be named as skipped. */
    @Test
    fun aTextWithTheMeshOffTakesOneCounter() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 92) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 921)
            val b = groupNode("B", air, this, 922)
            group(a, b)
            a.runtime.stop()
            val start = a.epochs().open.single().own.content.counter
            repeat(70) { a.say("off $it") }
            assertEquals(start + 70, a.epochs().open.single().own.content.counter)

            assertEquals(1, a.unsay("off 0"))
            a.start()
            awaitUntil("the others are there") { b.groupTexts().size >= 69 }
            advanceTimeBy(120_000)
            assertEquals((1 until 70).map { "off $it" }, b.groupTexts())

            // Over restarts too, of which each may lose what was written ahead in its run.
            b.runtime.stop()
            a.runtime.stop()
            runCurrent()
            val before = a.epochs().open.single().own.content.counter
            repeat(3) { round ->
                repeat(10) { a.say("round $round, $it") }
                a.kill()
                a.start()
                a.runtime.stop()
                runCurrent()
            }
            val used = a.epochs().open.single().own.content.counter - before
            assertTrue(used in 30..30 + 16, "$used for 30 texts")
        }

    /**
     * Whatever is written ahead: before a key is given out the store has the place behind it, so who is killed right
     * after never gives it again.
     */
    @Test
    fun noCounterIsGivenTwice() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 93) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 931)
            val b = groupNode("B", air, this, 932)
            group(a, b)
            a.runtime.stop()
            runCurrent()
            var last = 0L
            for (isRunning in listOf(false, false, true, false, true, true, false)) for (count in listOf(1, 20)) {
                val epochs = a.epochsOver(a.storedGroupKeys)
                epochs.writesAhead = isRunning
                epochs.load()
                val epoch = epochs.open.single()
                repeat(2) {
                    val keys = epochs.take(epoch, GroupChain.Content, count)
                    assertTrue(keys.first().counter > last)
                    last = keys.last().counter
                    assertTrue(a.storedGroupKeys.read(epoch.id)!!.own.chains.content.counter > last)
                }
            }
        }

    /** The last words of a group that was left wait for the next run, with two keys. After a wipe there is none. */
    @Test
    fun theWipeTakesTheKeysOfGroupsToo() =
        runTest(timeout = 3.minutes) {
            for (isOn in listOf(true, false)) {
                val air = SimAir(backgroundScope, 88) { testScheduler.currentTime }
                val a = groupNode("A", air, this, 881)
                val b = groupNode("B", air, this, 882)
                group(a, b)
                val engine = a.runtime.groups as Groups
                val epoch = a.engineEpochs().single()
                if (!isOn) a.runtime.stop()
                val left =
                    if (isOn) null
                    else {
                        a.runtime.groups.leave(a.group()!!.chat_id)
                        a.runtime.stop()
                        runCurrent()
                        engine.farewells.single().also { assertTrue(!it.isDestroyed, "it is for the next run") }
                    }

                a.wipeGate.seal()
                a.runtime.stop()
                runCurrent()
                assertTrue(epoch.isDestroyed, "on $isOn")
                assertEquals(!isOn, left?.isDestroyed == true)
                assertEquals(0, engine.farewells.size)
                b.runtime.stop()
            }
        }

    /** What an epoch was made of goes when it does not come to be. */
    @Test
    fun aGroupThatIsNotStoredLeavesNoKey() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 89) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 891)
            val b = groupNode("B", air, this, 892)
            listOf(a, b).forEach { it.start() }
            awaitUntil("a session") { b.self in a.invitable() }
            val drawn = mutableListOf<ByteArray>()
            a.onDrawn = { if (it.size == 32) drawn += it }
            for (refused in listOf("INTO group_chat(", "FROM group_chat")) {
                // The second time the row is there, and reading it back fails.
                var isWritten = false
                a.disk.fails = { sql ->
                    if ("INTO group_chat(" in sql) isWritten = true
                    isWritten && refused in sql
                }
                assertFailsWith<Exception>(refused) { a.createGroup("Trip", b) }
                a.disk.works()
                assertTrue(drawn.isNotEmpty(), refused)
                drawn.forEach { assertContentEquals(ByteArray(32), it, refused) }
                drawn.clear()
            }
        }

    /** Neither the place that was to be written ahead, nor the keys of an epoch whose rows cannot be read. */
    @Test
    fun whatAStoreRefusesLeavesNoKey() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 91) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 911)
            val b = groupNode("B", air, this, 912)
            group(a, b)
            a.runtime.stop()
            runCurrent()
            val offered = mutableListOf<MemberChains>()
            val read = mutableListOf<StoredGroupKeys>()
            val epochs =
                a.epochsOver(
                    object : GroupKeyStore by a.storedGroupKeys {
                        override suspend fun read(id: GroupEpochId) = a.storedGroupKeys.read(id)?.also { read += it }

                        override suspend fun putOwn(id: GroupEpochId, own: OwnChains) {
                            offered += own.chains
                            error("refused")
                        }
                    },
                )
            a.disk.fails = { "FROM group_member" in it && read.isNotEmpty() }
            assertFailsWith<Exception> { epochs.load() }
            a.disk.works()
            val keys = read.single()
            assertTrue(keys.own.chains.content.isDestroyed && keys.others.values.all { it.state.isDestroyed })
            assertContentEquals(ByteArray(32), keys.tagKey)

            epochs.load()
            val epoch = epochs.open.single()
            assertFailsWith<NotStoredException> { epochs.take(epoch, GroupChain.Content, 1) }
            assertTrue(offered.single().content.isDestroyed)
            assertTrue(
                !offered.single().state.isDestroyed && !epoch.stored.content.isDestroyed,
                "those are still in use",
            )
        }

    /** What waits when a run ends is of sessions that are gone. */
    @Test
    fun whatNobodyTookIsZeroedAtTheStopAndAtTheStart() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 90) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 901)
            val b = groupNode("B", air, this, 902)
            group(a, b)
            b.runtime.stop()
            runCurrent()
            val engine = b.runtime.groups as Groups
            // Its coroutines never run, so nothing takes the mail.
            fun deadRun() =
                GroupRun(
                    b.sessions,
                    b.mesh,
                    MutableStateFlow(emptySet()),
                    CoroutineScope(coroutineContext + Job().also { it.cancel() }),
                )
            fun invite() =
                ByteArray(32) { 7 }
                    .also {
                        engine.received(
                            a.self,
                            GroupPayload.Invite(
                                MessageId.of(ByteArray(16)),
                                ByteArray(16),
                                1,
                                1,
                                "Camp",
                                0,
                                it,
                                emptyList(),
                                ByteArray(64),
                                emptySet(),
                            ),
                        )
                    }
            engine.attach(deadRun())
            val first = invite()
            assertContentEquals(ByteArray(32) { 7 }, first, "it waits")
            engine.attach(deadRun())
            assertContentEquals(ByteArray(32), first)
            val second = invite()
            engine.detach()
            assertContentEquals(ByteArray(32), second)
            // And what the run had taken out of the mailbox, and did not get to.
            val run = Job(backgroundScope.coroutineContext[Job])
            engine.attach(
                GroupRun(
                    b.sessions,
                    b.mesh,
                    MutableStateFlow(emptySet()),
                    CoroutineScope(backgroundScope.coroutineContext + run),
                ),
            )
            runCurrent()
            val third = invite()
            run.cancel()
            assertContentEquals(ByteArray(32) { 7 }, third)
            runCurrent()
            assertContentEquals(ByteArray(32), third)
            engine.detach()
            b.start()
            a.say("still a group")
            awaitUntil("it goes on") { b.groupTexts() == listOf("still a group") }
        }
}
