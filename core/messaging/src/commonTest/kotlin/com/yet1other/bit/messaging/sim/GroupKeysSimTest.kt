package com.yet1other.bit.messaging.sim

import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.database.group.GroupState
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.messaging.MessageId
import com.yet1other.bit.messaging.group.GroupEpoch
import com.yet1other.bit.messaging.group.Groups
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.MemberChains
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** The keys of a group that are passed do not stay in the memory, and the ones in use are never taken with them. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupKeysSimTest {

    /** Every chain key that one phone was seen with. */
    private class Seen(private val node: SimNode) {
        private val keys = mutableListOf<ChainKey>()
        val passed get() = keys.count { it.isDestroyed }

        private fun MemberChains.both() = listOf(content, state)
        private fun GroupEpoch.keys() = own.both() + stored.both() + others.values.flatMap { it.both() }

        suspend fun check(what: String) {
            val now = node.engineEpochs().flatMap { it.keys() }
            assertEquals(now.size, now.distinctBy { key -> keys.indexOfFirst { it === key }.takeIf { it >= 0 } ?: key }.size, "$what: no key in two places")
            for (key in now) if (keys.none { it === key }) keys += key
            for (key in keys) assertEquals(now.none { it === key }, key.isDestroyed, "$what: ${node.name}, a key of counter ${key.counter}")
        }
    }

    private suspend fun TestScope.group(vararg nodes: SimNode): Long {
        nodes.forEach { it.start() }
        awaitUntil("sessions") { nodes.first().invitable().containsAll(nodes.drop(1).map { it.self }) }
        val chat = nodes.first().createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("asked") { nodes.drop(1).all { it.group() != null } }
        nodes.drop(1).forEach { it.join() }
        awaitUntil("joined") { nodes.all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } } }
        return chat
    }

    @Test
    fun aPassedChainKeyIsDestroyedOnBothSides() = runTest(timeout = 3.minutes) {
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
    fun aRefusedSendKeepsTheChainWhole() = runTest(timeout = 3.minutes) {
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
    fun theKeyOfTheEpochIsZeroedWhenEverybodyHasIt() = runTest(timeout = 3.minutes) {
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
    fun theOpenedInvitationIsZeroed() = runTest(timeout = 3.minutes) {
        val air = SimAir(backgroundScope, 85) { testScheduler.currentTime }
        val a = groupNode("A", air, this, 851)
        val b = groupNode("B", air, this, 852)
        val c = groupNode("C", air, this, 853)
        b.start()
        val came = mutableListOf<ByteArray>()
        val collecting = backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { b.sessions.received.collect { came += it.inner } }
        listOf(a, c).forEach { it.start() }
        awaitUntil("sessions") { a.invitable().containsAll(listOf(b.self, c.self)) }
        val chat = a.createGroup("Trip", b, c)
        awaitUntil("asked") { b.group() != null && c.group() != null }
        listOf(b, c).forEach { it.join() }
        awaitUntil("joined") { listOf(a, b, c).all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } } }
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
    fun theKeyOfARefusedInvitationIsZeroedToo() = runTest(timeout = 3.minutes) {
        val air = SimAir(backgroundScope, 86) { testScheduler.currentTime }
        val a = groupNode("A", air, this, 861)
        val b = groupNode("B", air, this, 862)
        group(a, b)
        val engine = b.runtime.groups as Groups
        val row = b.group()!!
        val keys = mutableListOf<ByteArray>()
        fun key() = ByteArray(32) { 7 }.also { keys += it }
        fun id() = MessageId.of(ByteArray(16) { keys.size.toByte() })
        fun invite() = GroupPayload.Invite(id(), ByteArray(16), 1, 1, "Camp", 0, key(), emptyList(), ByteArray(64), emptySet())
        fun update(group: ByteArray, base: Long) = GroupPayload.KeyUpdate(id(), group, 9, 9, ByteArray(8), ByteArray(32), ByteArray(64), base = base, key = key())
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
    fun whoLeavesKeepsNoKeys() = runTest(timeout = 3.minutes) {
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
        awaitUntil("A reads the last words, which need both keys") { a.runtime.diagnostics().groups.received == before + 1 }
        awaitUntil("and knows") { a.groups.peopleNow(a.group()!!.chat_id).none { it.idx != 0L && it.left_epoch == null } }
    }
}
