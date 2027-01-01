package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.messaging.call.sound.FakeCallAudio
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Calls of groups (ADR-065 §2) over the real stack on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupCallSimTest {
    private class Phone(val node: SimNode, val audio: FakeCallAudio) {
        val calls
            get() = node.runtime.groupCalls

        val stage
            get() = calls.call.value?.stage

        val people
            get() = calls.call.value?.people.orEmpty()

        suspend fun chat(): Long = node.group()!!.chat_id

        suspend fun around() = calls.around.first()[chat()]
    }

    /** All in one group, and the others with a link to the first. The voice of each is twice that of the one before. */
    private suspend fun TestScope.phones(air: SimAir, count: Int, seed: Long): List<Phone> {
        val phones =
            List(count) { n ->
                val audio = FakeCallAudio(voice = (VOICE shl n).toShort())
                Phone(groupNode("P$n", air, this, seed * 31 + n, callAudio = audio), audio)
            }
        val nodes = phones.map { it.node }
        nodes.forEach { it.start() }
        nodes.drop(1).forEach { nodes[0].send(nodes[0].chatWith(it), "hello") }
        awaitUntil("everybody has a session with the first") {
            nodes.first().invitable().containsAll(nodes.drop(1).map { it.self })
        }
        nodes.first().createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("everybody is asked", 5 * 60_000L) { nodes.drop(1).all { it.group() != null } }
        nodes.drop(1).forEach { if (it.group()?.membership == GroupState.INVITED) it.join() }
        awaitUntil("everybody is in", 10 * 60_000L) {
            nodes.all { node ->
                node.groups.peopleNow(node.group()!!.chat_id).let { all ->
                    all.size == nodes.size && all.all { it.joined_epoch != null }
                }
            }
        }
        return phones
    }

    private fun air(scope: TestScope, seed: Long) =
        SimAir(scope.backgroundScope, seed) { scope.testScheduler.currentTime }

    private suspend fun TestScope.start(host: Phone, others: List<Phone>) {
        assertTrue(host.calls.start(host.chat()))
        awaitUntil("the group hears of the call", maxMs = 10_000) { others.all { it.around() != null } }
    }

    private suspend fun TestScope.join(host: Phone, vararg guests: Phone) {
        for (guest in guests) assertTrue(guest.calls.join(guest.chat()))
        awaitUntil("they are in the call", maxMs = CallLimits.FIND_HOST_MS + 5_000) {
            guests.all { it.stage is GroupCallStage.Talking }
        }
        awaitUntil("everybody knows who is in it", maxMs = 2_000) { guests.all { it.people == host.people } }
    }

    private suspend fun TestScope.over(phone: Phone, outcome: GroupCallOutcome, maxMs: Long = 5_000) =
        awaitUntil("${phone.node.name} ends with $outcome", maxMs) {
            (phone.stage as? GroupCallStage.Over)?.outcome == outcome
        }

    private fun TestScope.assertSilent(phones: List<Phone>) {
        runCurrent()
        for (phone in phones) assertEquals(0, phone.audio.open, "${phone.node.name} let go of its sound")
    }

    /** Everybody hears the sum of all the others, and nobody themselves. */
    private fun assertHeard(talking: List<Phone>) {
        for (phone in talking) {
            val others = talking.filter { it !== phone }.sumOf { it.audio.voice.toInt() }
            assertEquals(others, phone.audio.played.last().toInt(), "what ${phone.node.name} hears")
        }
    }

    @Test
    fun fourPeopleHearEachOtherAndNobodyThemselves() =
        runTest(timeout = 10.minutes) {
            val phones = phones(air(this, 2_101), 4, 2_101)
            val (host, a, b, c) = phones
            start(host, phones - host)
            assertEquals(listOf(host.node.self), a.around()?.people)
            assertEquals(0, a.audio.lines, "nothing rings and nothing opens")
            join(host, a, b, c)
            assertEquals(phones.map { it.node.self }.toSet(), host.people.values.toSet())
            advanceTimeBy(5_000)
            assertHeard(phones)
            assertEquals(0b1111, a.calls.speaking.value)

            b.audio.voice = 0
            c.calls.mute(true)
            advanceTimeBy(2_000)
            val places = host.people.entries.associate { it.value to it.key }
            val speaking = (1 shl places.getValue(host.node.self)) or (1 shl places.getValue(a.node.self))
            for (phone in phones) assertEquals(speaking, phone.calls.speaking.value, phone.node.name)

            a.calls.leave()
            awaitUntil("the others see it", maxMs = 2_000) { b.people.size == 3 && host.people.size == 3 }
            advanceTimeBy(CallLimits.GROUP_WORD_MS)
            assertEquals(3, a.around()?.people?.size, "the group too")
            join(host, a)

            host.calls.leave()
            for (guest in listOf(a, b, c)) over(guest, GroupCallOutcome.HostLeft)
            awaitUntil("the group hears of the end", maxMs = 10_000) { phones.all { it.around() == null } }
            assertSilent(phones)
            for (phone in phones) {
                assertEquals(1, phone.node.groupLines().count { it.startsWith("CALL") }, phone.node.name)
            }
        }

    @Test
    fun sixAreInAndTheSeventhIsTold() =
        runTest(timeout = 20.minutes) {
            val phones = phones(air(this, 2_102), 7, 2_102)
            val host = phones.first()
            start(host, phones - host)
            join(host, *phones.subList(1, 6).toTypedArray())
            advanceTimeBy(2_000)
            assertHeard(phones.take(6))
            val seventh = phones.last()
            assertTrue(seventh.calls.join(seventh.chat()))
            over(seventh, GroupCallOutcome.Full)
            assertEquals(0, seventh.audio.lines)
            phones[3].calls.leave()
            seventh.calls.dismiss(seventh.calls.call.value!!.id)
            awaitUntil("there is a place", maxMs = 2_000) { host.people.size == 5 && seventh.stage == null }
            join(host, seventh)
        }

    @Test
    fun whoIsTooFarFromTheHostIsTold() =
        runTest(timeout = 10.minutes) {
            val air = air(this, 2_103)
            val (host, a, b) = phones(air, 3, 2_103)
            start(host, listOf(a, b))
            air.setInRange(host.node.name, b.node.name, false)
            awaitUntil("the link is gone", maxMs = 60_000) {
                b.node.runtime.calls.near.value[host.node.self] == null
            }
            assertTrue(b.calls.join(b.chat()), "it hears of the call over the other phone")
            over(b, GroupCallOutcome.TooFar, maxMs = CallLimits.FIND_HOST_MS + 1_000)
            assertEquals(0, b.audio.lines)
            join(host, a)
        }

    @Test
    fun theCallEndsWhenThePhoneOfTheHostIsGone() =
        runTest(timeout = 10.minutes) {
            val phones = phones(air(this, 2_104), 3, 2_104)
            val (host, a, b) = phones
            start(host, listOf(a, b))
            join(host, a, b)
            host.node.kill()
            over(a, GroupCallOutcome.HostGone, maxMs = CallLimits.LOST_MS + 2_000)
            over(b, GroupCallOutcome.HostGone, maxMs = CallLimits.LOST_MS + 2_000)
            assertSilent(listOf(a, b))
            awaitUntil("nobody can join it any more", maxMs = CallLimits.GROUP_WORD_KEPT_MS) { a.around() == null }
            assertTrue(a.calls.start(a.chat()), "anyone can start a new one")
        }

    @Test
    fun oneCallAtATimeOfAnyKind() =
        runTest(timeout = 10.minutes) {
            val (host, a, b) = phones(air(this, 2_105), 3, 2_105)
            start(host, listOf(a, b))
            join(host, a)
            assertFalse(a.node.runtime.calls.call(host.node.self))
            assertFalse(a.calls.start(a.chat()))
            awaitUntil("they can call", maxMs = 60_000) {
                b.node.runtime.calls.near.value[host.node.self] == true
            }
            assertTrue(b.node.runtime.calls.call(host.node.self))
            awaitUntil("the host is busy", maxMs = 5_000) {
                (b.node.runtime.calls.call.value?.stage as? CallStage.Over)?.outcome == CallOutcome.Busy
            }
            assertIs<GroupCallStage.Talking>(host.stage)
        }

    @Test
    fun aStopOfTheMeshEndsTheCallForEverybodyAtOnce() =
        runTest(timeout = 10.minutes) {
            val phones = phones(air(this, 2_106), 3, 2_106)
            val (host, a, b) = phones
            start(host, listOf(a, b))
            join(host, a, b)
            host.node.runtime.stop()
            assertEquals(null, host.stage)
            over(a, GroupCallOutcome.HostLeft, maxMs = 1_000)
            over(b, GroupCallOutcome.HostLeft, maxMs = 1_000)
            assertSilent(phones)
        }

    @Test
    fun whoIsRemovedFromTheGroupLosesTheSound() =
        runTest(timeout = 10.minutes) {
            val phones = phones(air(this, 2_107), 3, 2_107)
            val (host, a, b) = phones
            start(host, listOf(a, b))
            join(host, a, b)
            host.node.runtime.groups.remove(host.chat(), a.node.self)
            awaitUntil("they are out", maxMs = 10_000) { a.stage is GroupCallStage.Over && host.people.size == 2 }
            assertSilent(listOf(a))
            advanceTimeBy(1_000)
            assertHeard(listOf(host, b))
        }

    private companion object {
        /** Of the first phone. Six of them doubled, and the sum, fit 16 bits. */
        const val VOICE = 510
    }
}
