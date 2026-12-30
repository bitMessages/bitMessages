package com.yet1other.bit.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * A small case of the traffic of a group (ADR-061), so that a change of the relays or their limits shows. The full
 * table: `GroupSimRun`.
 */
class GroupSimTest {
    private fun TestScope.group(case: GroupCase) =
        GroupSim(this, case, seed = 1).run().also { println("group: ${listOf(it).report()}") }

    @Test
    fun sixteenInThreeClustersGetEverythingAndTheAuthorsKnowIt() =
        runTest(timeout = 5.minutes) {
            val run = group(GroupCase(16, Place.ThreeClusters, texts = 6))
            assertEquals(run.reached.second, run.reached.first, "every text at everybody with a way to its author")
            assertEquals(0, run.notKnown)
            assertEquals(0, run.noKey)
            assertEquals(
                0L,
                run.refused.getValue("neighbor") + run.refused.getValue("sender") + run.refused.getValue("directed"),
            )
            assertTrue(run.arrival.p(50) < 3, "p50 ${run.arrival.p(50)} s")
        }

    @Test
    fun whoWasAwayGetsEverythingAfterwards() =
        runTest(timeout = 5.minutes) {
            val run = group(GroupCase(8, halfAway = true, texts = 6))
            assertEquals(4 to 0, run.back.size to run.notBack)
        }

    /** Two strangers at the two ends, who hear each other only over both relays, while the group between them talks. */
    @Test
    fun privateTextsOfStrangersPassTheClustersOfAGroup() =
        runTest(timeout = 5.minutes) {
            for (groupTalks in listOf(false, true)) {
                val run = group(GroupCase(6, Place.ThreeClusters, strangers = 10, groupTalks = groupTalks, texts = 6))
                assertTrue(
                    run.private.size > 30 && run.private.all { it.relays in 3..7 },
                    "${run.private.map { it.relays }}",
                )
                assertEquals(0, run.private.count { it.tookMs == null }, "lost, group talks: $groupTalks")
            }
        }
}
