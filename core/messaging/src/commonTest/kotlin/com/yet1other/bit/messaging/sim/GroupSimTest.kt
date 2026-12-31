package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Groups over the whole stack: real packets, sessions, tables and key stores. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupSimTest {

    private suspend fun TestScope.phones(air: SimAir, count: Int, seed: Long): List<SimNode> {
        val nodes = List(count) { groupNode("P$it", air, this, seed * 31 + it) }
        nodes.forEach { it.start() }
        // Two phones that hear each other over a third one have a session only when somebody writes.
        nodes.drop(1).forEach { nodes[0].send(nodes[0].chatWith(it), "hello") }
        meet(nodes)
        return nodes
    }

    private suspend fun TestScope.meet(nodes: List<SimNode>) =
        awaitUntil("everybody has a session with the first") {
            nodes.first().invitable().containsAll(nodes.drop(1).map { it.self })
        }

    /** A group of all of them, joined. */
    private suspend fun TestScope.group(nodes: List<SimNode>) {
        nodes.first().createGroup("Trip", *nodes.drop(1).toTypedArray())
        joinAll(nodes)
    }

    private suspend fun TestScope.joinAll(nodes: List<SimNode>) {
        awaitUntil("everybody is asked", 5 * 60_000L) { nodes.drop(1).all { it.group() != null } }
        nodes.drop(1).forEach { if (it.group()?.membership == GroupState.INVITED) it.join() }
        awaitUntil("everybody knows that all joined", 10 * 60_000L) {
            nodes.all { node ->
                node.groups.peopleNow(node.group()!!.chat_id).let { all ->
                    all.size == nodes.size && all.all { it.joined_epoch != null }
                }
            }
        }
    }

    private suspend fun TestScope.awaitTexts(nodes: List<SimNode>, vararg texts: String, maxMs: Long = 15 * 60_000L) =
        awaitUntil("everybody has every text once", maxMs) { nodes.all { it.groupTexts().sorted() == texts.sorted() } }

    @Test
    fun fivePhonesWriteAtOnce() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 61) { testScheduler.currentTime }
            val nodes = phones(air, 5, 61)
            group(nodes)
            nodes.forEach { it.say("from ${it.name}") }
            val long = "x".repeat(4_096)
            nodes[2].say(long)
            awaitTexts(nodes, *nodes.map { "from ${it.name}" }.toTypedArray(), long)
            awaitUntil("everybody said so") { nodes.all { it.receipt("from ${it.name}") == "4/4" } }
            assertEquals("4/4", nodes[2].receipt(long))
            nodes.forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
        }

    @Test
    fun itHealsWithLossOnTheLinks() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 62) { testScheduler.currentTime }
            val nodes = phones(air, 5, 62)
            group(nodes)
            air.impairment = Impairment(loss = 0.15, duplicate = 0.05, reorder = 0.05)
            val texts = (1..4).flatMap { round -> nodes.map { "$round ${it.name}" } }
            texts.forEachIndexed { i, text -> nodes[i % nodes.size].say(text) }
            awaitTexts(nodes, *texts.toTypedArray())
            air.impairment = Impairment()
            awaitUntil("everybody said so", 20 * 60_000L) {
                texts.withIndex().all { (i, text) -> nodes[i % nodes.size].receipt(text) == "4/4" }
            }
        }

    @Test
    fun oneAwayForAnHourGetsEverythingAlsoOfSomebodyWhoWent() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 63) { testScheduler.currentTime }
            val nodes = phones(air, 5, 63)
            group(nodes)
            val away = nodes[4]
            away.kill()
            testScheduler.advanceTimeBy(30_000)
            nodes[3].say("before I go")
            repeat(20) { nodes[it % 3].say("text $it") }
            val here = nodes.take(4)
            awaitTexts(here, "before I go", *Array(20) { "text $it" })
            nodes[3].kill()
            testScheduler.advanceTimeBy(3_600_000)
            away.start()
            awaitTexts(nodes.take(3) + away, "before I go", *Array(20) { "text $it" })
            away.say("back")
            awaitTexts(nodes.take(3) + away, "before I go", "back", *Array(20) { "text $it" })
        }

    @Test
    fun whoIsOutReadsNothingMoreAndWhoIsNewNothingFromBefore() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 64) { testScheduler.currentTime }
            val nodes = phones(air, 5, 64)
            val (creator, a, out, b, new) = nodes
            val first = listOf(creator, a, out, b)
            group(first)
            a.say("one")
            awaitTexts(first, "one")
            val chat = creator.group()!!.chat_id
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.remove(chat, out.self))
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.add(chat, setOf(new.self)))
            awaitUntil("all know") {
                out.group()?.membership == GroupState.REMOVED &&
                    new.group() != null &&
                    listOf(a, b).all { it.group()!!.revision == 3L }
            }
            new.join()
            listOf(creator, a, b).forEach { it.say("two ${it.name}") }
            val two = arrayOf("two P0", "two P1", "two P3")
            awaitTexts(listOf(creator, a, b), "one", *two)
            awaitTexts(listOf(new), *two)
            testScheduler.advanceTimeBy(600_000)
            assertEquals(listOf("one"), out.groupTexts())
            assertEquals(two.toList(), new.groupTexts().sorted())
            assertEquals(GroupChangeResult.NotAllowed, a.runtime.groups.rename(a.group()!!.chat_id, "Mine"))
        }

    @Test
    fun theGroupGoesOnWithoutItsCreator() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 65) { testScheduler.currentTime }
            val nodes = phones(air, 4, 65)
            group(nodes)
            val rest = nodes.drop(1)
            nodes[0].runtime.groups.leave(nodes[0].group()!!.chat_id)
            assertNull(nodes[0].group())
            awaitUntil("the others hear it") {
                rest.all { node -> node.groups.peopleNow(node.group()!!.chat_id).first().left_epoch != null }
            }
            nodes[0].kill()
            rest.forEach { it.say("from ${it.name}") }
            awaitTexts(rest, *rest.map { "from ${it.name}" }.toTypedArray())
            awaitUntil("everybody said so") { rest.all { it.receipt("from ${it.name}") == "2/2" } }
        }

    /** Their last word is a text as the others: whoever has it hands it on for 72 h. */
    @Test
    fun whoJoinsLaterHearsThatTheCreatorLeft() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 69) { testScheduler.currentTime }
            val nodes = phones(air, 3, 69)
            val (creator, a, late) = nodes
            val chat = creator.createGroup("Trip", a, late)
            awaitUntil("asked") { nodes.all { it.group() != null } }
            a.join()
            awaitUntil("the creator knows") { creator.groups.peopleNow(chat).count { it.joined_epoch != null } == 2 }
            late.kill()
            creator.runtime.groups.leave(chat)
            suspend fun SimNode.knows() = groups.header(group()!!.chat_id).first()!!.creator_left
            awaitUntil("A hears it") { a.knows() }
            creator.kill()
            testScheduler.advanceTimeBy(3_600_000)
            late.start()
            testScheduler.advanceTimeBy(60_000)
            late.join()
            a.send(a.chatWith(late), "a session")
            awaitUntil("who was away hears it too") { late.knows() }
        }

    @Test
    fun leavingDecliningAndRenaming() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 66) { testScheduler.currentTime }
            val nodes = phones(air, 4, 66)
            val (creator, a, declines, leaves) = nodes
            creator.createGroup("Trip", a, declines, leaves)
            awaitUntil("asked") { nodes.all { it.group() != null } }
            a.join()
            leaves.join()
            declines.runtime.groups.leave(declines.group()!!.chat_id)
            val chat = creator.group()!!.chat_id
            awaitUntil("one is out") { creator.groups.peopleNow(chat).size == 3 }
            a.say("hello")
            awaitTexts(listOf(creator, a, leaves), "hello")
            leaves.runtime.groups.leave(leaves.group()!!.chat_id)
            awaitUntil("two are out") {
                creator.groups.peopleNow(chat).size == 2 && a.groups.peopleNow(a.group()!!.chat_id).size == 2
            }
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.rename(chat, "Walk"))
            awaitUntil("renamed") { a.group()?.name == "Walk" }
            testScheduler.advanceTimeBy(3_600_000)
            assertNull(declines.group())
            assertNull(leaves.group())
            creator.say("bye")
            awaitTexts(listOf(creator, a), "hello", "bye")
        }

    @Test
    fun theAvatarGoesTheWayOfTheName() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 68) { testScheduler.currentTime }
            val nodes = phones(air, 3, 68)
            val (creator, a, late) = nodes
            // Of a later version: nobody here can draw it, and it comes through as it is.
            val strange = 0x7F_1234
            val chat =
                (creator.runtime.groups.create("Trip", setOf(a.self, late.self), strange) as CreateGroupResult.Created)
                    .chat
                    .value
            awaitUntil("asked") { nodes.all { it.group() != null } }
            assertEquals(listOf(strange.toLong()), nodes.map { it.group()!!.avatar }.distinct())
            a.join()
            testScheduler.advanceTimeBy(60_000)
            val lines = creator.groupLines()
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.setAvatar(chat, strange))
            assertEquals(lines to 1L, creator.groupLines() to creator.group()!!.revision, "the same again is no change")
            assertEquals(GroupChangeResult.NotAllowed, a.runtime.groups.setAvatar(a.group()!!.chat_id, 1))

            a.kill()
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.rename(chat, "Walk"))
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.setAvatar(chat, 0x10_0203))
            awaitUntil("who is asked sees it") { late.group()!!.let { it.name == "Walk" && it.avatar == 0x10_0203L } }
            assertEquals(listOf(GroupMessageKind.INVITED), late.groupLines(), "no line before Join")
            testScheduler.advanceTimeBy(60_000)
            a.start()
            val revisions = LinkedHashSet<Long>()
            awaitUntil("who was away has both", stepMs = 10) {
                a.group()!!.also { revisions += it.revision }.revision == 3L
            }
            assertEquals(listOf<Any>("Walk", 0x10_0203L, 1L), a.group()!!.let { listOf(it.name, it.avatar, it.epoch) })
            assertEquals(setOf(1L, 3L), revisions, "in one message")
            assertEquals(setOf(GroupMessageKind.RENAMED, GroupMessageKind.AVATAR), a.groupLines().takeLast(2).toSet())
            assertEquals(GroupChangeResult.Done, creator.runtime.groups.setAvatar(chat, null))
            awaitUntil("back to none") { a.group()!!.avatar == 0xFF_FFFFL }
            listOf(creator, a, late).forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
        }

    @Test
    fun aGroupGoesOnWithSomebodyBlockedInIt() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 67) { testScheduler.currentTime }
            val nodes = phones(air, 3, 67)
            val (creator, a, blocked) = nodes
            group(nodes)
            a.runtime.block(blocked.self)
            blocked.say("not for A")
            a.say("for both")
            creator.say("hello")
            awaitTexts(listOf(creator, blocked), "not for A", "for both", "hello")
            awaitTexts(listOf(a), "for both", "hello")
            awaitUntil("everybody said so") { a.receipt("for both") == "2/2" && blocked.receipt("not for A") == "2/2" }

            // Nor does an invitation of theirs come through.
            blocked.send(blocked.chatWith(a), "hello?")
            awaitUntil("they can ask") { a.self in blocked.invitable() }
            blocked.createGroup("Again", a)
            testScheduler.advanceTimeBy(60_000)
            assertEquals("Trip", a.group()?.name)
        }

    /** From the profile, or anywhere else. */
    @Test
    fun aBlockEndsTheOpenInvitationAndAnUnblockDoesNotBringItBack() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 70) { testScheduler.currentTime }
            val nodes = phones(air, 2, 70)
            val (creator, a) = nodes
            val chat = creator.createGroup("Trip", a)
            awaitUntil("asked") { a.group() != null }
            val mine = a.group()!!.chat_id
            assertEquals(1, a.groups.summaries().first().single().unread)
            a.runtime.block(creator.self)
            assertNull(a.group())
            assertEquals(false, a.runtime.groups.join(mine))
            testScheduler.advanceTimeBy(1_000)
            assertEquals(emptyList(), a.epochs().open)
            assertEquals(
                false,
                "group.index" in a.store.copy() && a.store.copy().getValue("group.index").isNotEmpty(),
                "no key of it is left",
            )

            a.runtime.unblock(creator.self)
            testScheduler.advanceTimeBy(3_600_000)
            assertNull(a.group())
            assertEquals(2, creator.groups.peopleNow(chat).size, "nobody told them")
            creator.runtime.groups.remove(chat, a.self)
            creator.runtime.groups.add(chat, setOf(a.self))
            awaitUntil("added anew, it asks again") { a.group()?.membership == GroupState.INVITED }

            // In it, out of it and asked once more: the block goes back to what was before.
            a.join()
            a.say("one")
            awaitTexts(nodes, "one")
            creator.runtime.groups.remove(chat, a.self)
            awaitUntil("out") { a.group()!!.membership == GroupState.REMOVED }
            creator.runtime.groups.add(chat, setOf(a.self))
            awaitUntil("asked") { a.group()!!.membership == GroupState.INVITED }
            val asked = a.group()!!.epoch
            a.runtime.block(creator.self)
            testScheduler.advanceTimeBy(1_000)
            assertEquals(GroupState.REMOVED, a.group()!!.membership)
            assertEquals(listOf("one"), a.groupTexts())
            assertEquals(false, a.epochs().open.any { it.epoch == asked })
            assertEquals(1, a.store.copy().getValue("group.index").split(',').size, "only of the epoch from before")
            listOf(creator, a).forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
        }

    /**
     * The sheet of an invitation has both buttons. Out of the group, asked again: whichever of the two is first, what
     * was there before stays.
     */
    @Test
    fun aDeclineThatMeetsABlockTakesNothingAndTellsNobody() =
        runTest(timeout = 5.minutes) {
            for (isBlockFirst in listOf(true, false)) {
                val air = SimAir(backgroundScope, 71) { testScheduler.currentTime }
                val nodes = phones(air, 2, if (isBlockFirst) 710 else 720)
                val (creator, a) = nodes
                group(nodes)
                a.say("from before")
                awaitTexts(listOf(creator, a), "from before")
                val chat = creator.group()!!.chat_id
                creator.runtime.groups.remove(chat, a.self)
                awaitUntil("out") { a.group()!!.membership == GroupState.REMOVED }
                creator.runtime.groups.add(chat, setOf(a.self))
                awaitUntil("asked") { a.group()!!.membership == GroupState.INVITED }
                val mine = a.group()!!.chat_id

                val works =
                    listOf<suspend () -> Unit>({ a.runtime.block(creator.self) }, { a.runtime.groups.leave(mine) })
                (if (isBlockFirst) works else works.reversed()).forEach { launch { it() } }
                testScheduler.advanceTimeBy(5_000)
                assertEquals(GroupState.REMOVED, a.group()?.membership, "block first: $isBlockFirst")
                assertEquals(listOf("from before"), a.groupTexts())
                assertEquals(emptyList(), a.waitingEvents(), "nothing goes to who is blocked")
                assertEquals(0, a.runtime.diagnostics().groups.failures)
                creator.kill()
                a.kill()
            }
        }

    /**
     * Two phones that hear each other over a third one, after a start: what the app of the other one knows is stored,
     * and else a session is begun to hear it.
     */
    @Test
    fun whatAnAppKnowsIsRememberedAndAskedFor() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 68) { testScheduler.currentTime }
            air.setInRange("P0", "P2", false)
            val nodes = phones(air, 3, 68)
            val (a, between, b) = nodes
            nodes.forEach { it.kill() }
            a.start()
            assertEquals(setOf(between.self, b.self), a.invitable(), "after a start, and with nobody there")
            a.sql("UPDATE peer SET capabilities = NULL")
            between.start()
            b.start()
            awaitUntil("in reach") { b.self in a.runtime.groups.reachable.value }
            testScheduler.advanceTimeBy(60_000)
            assertEquals(setOf(between.self), a.invitable(), "a session with the neighbor only")
            a.runtime.groups.meet(setOf(b.self))
            awaitUntil("it said so") { b.self in a.invitable() }
        }

    @Test
    fun whoDeclinesAfterARemovalKeepsWhatTheyHad() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 69) { testScheduler.currentTime }
            val nodes = phones(air, 3, 69)
            val (creator, a, b) = nodes
            group(nodes)
            a.say("old")
            awaitTexts(nodes, "old")
            val chat = creator.group()!!.chat_id
            suspend fun state() = b.group()?.membership
            suspend fun inList() = creator.groups.peopleNow(chat).any { PeerId.of(it.peer_id) == b.self }
            creator.runtime.groups.remove(chat, b.self)
            awaitUntil("b is out") { state() == GroupState.REMOVED }
            repeat(2) { round ->
                creator.runtime.groups.add(chat, setOf(b.self))
                awaitUntil("asked, $round") { state() == GroupState.INVITED }
                b.runtime.groups.leave(b.group()!!.chat_id)
                assertEquals(GroupState.REMOVED, state())
                assertEquals(listOf("old"), b.groupTexts())
                awaitUntil("the creator knows, $round") { !inList() }
                testScheduler.advanceTimeBy(10 * 60_000)
                assertEquals(GroupState.REMOVED, state(), "it is not asked again")
            }
            // Taken back before the answer: the same.
            creator.runtime.groups.add(chat, setOf(b.self))
            awaitUntil("asked") { state() == GroupState.INVITED }
            creator.runtime.groups.remove(chat, b.self)
            awaitUntil("back") { state() == GroupState.REMOVED }
            assertEquals(listOf("old"), b.groupTexts())
            b.runtime.groups.leave(b.group()!!.chat_id)
            assertNull(b.group())
        }
}
