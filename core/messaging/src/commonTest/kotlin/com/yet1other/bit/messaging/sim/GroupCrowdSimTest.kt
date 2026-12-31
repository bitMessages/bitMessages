package com.yet1other.bit.messaging.sim

import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.testing.SimAir
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * A big group over a mesh of several hops, with the real packets: what docs/drafts/2026-12-25-group-simulation.md
 * counted with a model.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupCrowdSimTest {

    @Test
    fun aGroupOfSixteenOverSeveralHops() =
        runTest(timeout = 10.minutes) { crowd(columns = 4, rows = 4, range = 1, seed = 161) }

    /**
     * Texts go on from neighbor to neighbor over any distance; the word of having them is a flood, and ends after 7
     * relays.
     */
    @Test
    fun overMoreThanSevenRelaysTheTextsArriveAndTheTickDoesNot() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 162) { testScheduler.currentTime }
            val count = 10
            for (i in 0 until count) for (j in i + 2 until count) air.setInRange("P$i", "P$j", false)
            val nodes = List(count) { groupNode("P$it", air, this, 162L * 31 + it) }
            nodes.forEach { it.start() }
            val creator = nodes[5]
            val others = nodes - creator
            others.forEach { creator.send(creator.chatWith(it), "hello") }
            awaitUntil("the creator met everybody", 60 * 60_000L) { creator.invitable().size == count - 1 }
            creator.createGroup("Trip", *others.toTypedArray())
            awaitUntil("everybody is asked", 60 * 60_000L) { nodes.all { it.group() != null } }
            others.forEach { it.join() }
            awaitUntil("the creator knows that all joined", 60 * 60_000L) {
                creator.groups.peopleNow(creator.group()!!.chat_id).all { it.joined_epoch != null }
            }
            val end = nodes.first()
            awaitUntil("the end knows it too", 60 * 60_000L) {
                end.groups.peopleNow(end.group()!!.chat_id).all { it.joined_epoch != null }
            }
            end.say("from the one end")
            awaitUntil("everybody has it", 60 * 60_000L) { nodes.all { it.groupTexts() == listOf("from the one end") } }
            testScheduler.advanceTimeBy(10 * 60_000)
            // A flood goes over 7 relays, so to the ninth phone: the last one cannot say so.
            assertEquals("8/9", end.receipt("from the one end"))
        }

    /**
     * With 10 columns, 5 rows and range 3, the largest group, it takes half a minute on the JVM: docs/areas/protocol.md
     * has what it measured.
     */
    private suspend fun TestScope.crowd(columns: Int, rows: Int, range: Int, seed: Long) {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val count = columns * rows
        // A grid: everybody hears who is up to [range] places away, and the first one is in a corner. The links make
        // fewer ways than that.
        for (i in 0 until count) for (j in i + 1 until count) {
            val near = abs(i % columns - j % columns) <= range && abs(i / columns - j / columns) <= range
            if (!near) air.setInRange("P$i", "P$j", false)
        }
        val nodes = List(count) { groupNode("P$it", air, this, seed * 31 + it) }
        nodes.forEach { it.start() }
        val creator = nodes.first()
        nodes.drop(1).forEach { creator.send(creator.chatWith(it), "hello") }
        awaitUntil("the creator met everybody", 60 * 60_000L) { creator.invitable().size == count - 1 }
        val met = testScheduler.currentTime
        creator.createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("everybody is asked", 60 * 60_000L, stepMs = 2_000) { nodes.all { it.group() != null } }
        val asked = testScheduler.currentTime
        nodes.drop(1).forEach { it.join() }
        awaitUntil("everybody knows that all joined", 60 * 60_000L, stepMs = 2_000) {
            nodes.all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } }
        }
        val joined = testScheduler.currentTime
        fun said() = nodes.sumOf { it.groupSaid.size }
        val before = said()
        val texts = List(10) { i -> "text $i" }
        texts.forEachIndexed { i, text -> nodes[(i * 7) % count].say(text) }
        awaitUntil("everybody has all", 60 * 60_000L, stepMs = 1_000) {
            nodes.all { it.groupTexts().size == texts.size }
        }
        val had = testScheduler.currentTime
        awaitUntil("everybody said so", 60 * 60_000L, stepMs = 2_000) {
            texts.withIndex().all { (i, text) -> nodes[(i * 7) % count].receipt(text) == "${count - 1}/${count - 1}" }
        }
        val ticked = testScheduler.currentTime
        val packets = said() - before
        assertEquals(
            GroupChangeResult.Done,
            creator.runtime.groups.remove(creator.group()!!.chat_id, nodes.last().self),
        )
        val rest = nodes.dropLast(1)
        awaitUntil("a new epoch everywhere", 60 * 60_000L, stepMs = 2_000) { rest.all { it.group()!!.epoch == 2L } }
        val changed = testScheduler.currentTime
        println(
            "group of $count: asked ${(asked - met) / 1_000} s, all joined ${(joined - asked) / 1_000} s, 10 texts everywhere ${(had - joined) / 1_000} s, " +
                "all ticks ${(ticked - had) / 1_000} s with $packets packets, new epoch ${(changed - ticked) / 1_000} s",
        )
        assertTrue(packets < 40 * count, "$packets packets for 10 texts")
        nodes.forEach { assertEquals(0, it.runtime.diagnostics().groups.failures) }
    }
}
