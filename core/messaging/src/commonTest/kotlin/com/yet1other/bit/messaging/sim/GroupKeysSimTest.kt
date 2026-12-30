package com.yet1other.bit.messaging.sim

import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.database.group.GroupState
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.messaging.group.GroupEpoch
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.vault.MemberChains
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    @Test
    fun whoLeavesKeepsNoKeys() = runTest(timeout = 3.minutes) {
        val air = SimAir(backgroundScope, 84) { testScheduler.currentTime }
        val a = groupNode("A", air, this, 841)
        val b = groupNode("B", air, this, 842)
        group(a, b)
        val seen = Seen(b)
        seen.check("the start")
        b.runtime.groups.leave(b.group()!!.chat_id)
        assertEquals(emptyList(), b.engineEpochs())
        seen.check("left")
        awaitUntil("A hears the last words") { a.groups.peopleNow(a.group()!!.chat_id).none { it.idx != 0L && it.left_epoch == null } }
    }
}
