package com.yet1other.bit.mesh.live

import com.yet1other.bit.mesh.BroadcastSim
import com.yet1other.bit.mesh.wire.LiveVoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** The Live call over several phones: real routers and link managers on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveCallSimTest {
    private class Ear(val numbers: MutableList<Int> = mutableListOf())

    private fun CoroutineScope.ears(sim: BroadcastSim, vararg listeners: Int): Map<Int, Ear> =
        listeners.associateWith { i ->
            val ear = Ear()
            launch { sim[i].router.live.sounds.collect { ear.numbers += it.number } }
            sim[i].router.live.listen(true)
            ear
        }

    private fun BroadcastSim.talk(i: Int) = this[i].router.live.floor.value.talk

    private fun BroadcastSim.known(): BroadcastSim {
        phones.forEach { it.announce() }
        run(8_000)
        return this
    }

    /** Phone [i] talks until its turn is over or [packets] are said. */
    private fun TestScope.speak(sim: BroadcastSim, i: Int, packets: Int = 50) = backgroundScope.launch {
        val live = sim[i].router.live
        live.start()
        delay(1)
        val id = live.floor.value.talk?.takeIf { it.isMine }?.id ?: return@launch
        repeat(packets) {
            live.say(id, ByteArray(LiveVoice.SOUND_SIZE))
            delay(60)
        }
        live.end(id)
    }

    @Test
    fun threeLinksInARowHearTheTalkAndTheFourthOnlyKnowsOfIt() = runTest {
        val sim = BroadcastSim(this, 5, BroadcastSim.chain(5)).linked().known()
        val ears = backgroundScope.ears(sim, 1, 2, 3, 4)
        speak(sim, 0, packets = 100)
        sim.run(3_500)
        assertEquals(listOf(true, true, true, false), (1..4).map { assertNotNull(sim.talk(it)).inReach })
        sim.run(8_000)
        assertTrue(sim.phones.indices.all { sim.talk(it) == null }, "over for everybody")
        for (i in 1..3) {
            // The start takes up to 600 ms for each phone between, and the question comes back the same way.
            val lost = 100 - ears.getValue(i).numbers.size
            assertTrue(lost <= 4 + 14 * (i - 1), "phone $i lost $lost")
            assertEquals(ears.getValue(i).numbers.toSet().size, ears.getValue(i).numbers.size)
        }
        assertTrue(ears.getValue(4).numbers.isEmpty())
    }

    @Test
    fun nothingIsSentWhenNobodyListens() = runTest {
        val sim = BroadcastSim(this, 3, BroadcastSim.chain(3)).linked().known()
        speak(sim, 0)
        sim.run(6_000)
        assertEquals(0, sim.total { liveSounds + liveSoundDrops })
    }

    @Test
    fun twoThatStartTogetherAgreeOnOne() = runTest {
        val sim = BroadcastSim(this, 4, BroadcastSim.chain(4)).linked().known()
        speak(sim, 0, packets = 200)
        sim.run(100)
        speak(sim, 3, packets = 200)
        sim.run(4_000)
        val first = sim.phones.indices.map { assertNotNull(sim.talk(it)).speaker }.toSet()
        assertEquals(1, first.size, "one talk for everybody")
        assertEquals(1, listOf(0, 3).count { sim.talk(it)?.isMine == true })
    }

    @Test
    fun whenTheWayBreaksTheSoundComesAnotherWay() =
        runTest(timeout = 5.minutes) {
            // 0 speaks; 3 hears it over 1 or over 2.
            val sim = BroadcastSim(this, 4, setOf(0 to 1, 0 to 2, 1 to 3, 2 to 3)).linked().known()
            val ear = backgroundScope.ears(sim, 3).getValue(3)
            speak(sim, 0, packets = 400)
            sim.run(5_000)
            assertTrue(ear.numbers.isNotEmpty())
            val over = (1..2).first { sim[it].counters.liveSounds > 0 }
            sim.setInRange(over, 3, false)
            sim.run(8_000)
            val before = ear.numbers.size
            sim.run(3_000)
            assertTrue(ear.numbers.size - before >= 45, "${ear.numbers.size - before} of 50")
        }

    @Test
    fun partsOfTheMeshThatMeetAgreeOnTheEarlierTalk() =
        runTest(timeout = 5.minutes) {
            val sim = BroadcastSim(this, 4, setOf(0 to 1, 2 to 3)).linked().known()
            speak(sim, 0, packets = 900)
            sim.run(5_000)
            speak(sim, 3, packets = 900)
            sim.run(3_000)
            assertEquals(sim[3].id, sim.talk(2)?.speaker)
            sim.setInRange(1, 2, true)
            sim.run(20_000)
            // 2 learned of 0 with the start; its announce follows when it is asked for.
            assertEquals(List(4) { sim[0].id }, sim.phones.indices.map { sim.talk(it)?.speaker })
        }

    @Test
    fun aCrowdAroundOnePhoneHearsItOverOthers() =
        runTest(timeout = 5.minutes) {
            // All seven in range of each other: four get the sound from the speaker, the rest from those.
            val all = (0 until 7).flatMap { a -> (a + 1 until 7).map { a to it } }.toSet()
            val sim = BroadcastSim(this, 7, all).linked().known()
            val ears = backgroundScope.ears(sim, 1, 2, 3, 4, 5, 6)
            speak(sim, 0, packets = 200)
            sim.run(15_000)
            ears.forEach { (i, ear) -> assertTrue(ear.numbers.size > 170, "phone $i heard ${ear.numbers.size} of 200") }
            assertNull(sim.talk(6))
        }
}
