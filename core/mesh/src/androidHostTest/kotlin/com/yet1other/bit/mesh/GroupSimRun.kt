package com.yet1other.bit.mesh

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest

/**
 * The full table for ADR-061, off in the normal suite. It takes long: `GROUP_SIM="a1,a3,b,c,d" GROUP_SIZES="16,32,50"
 * GROUP_SEEDS=20 ./gradlew :core:mesh:testAndroidHostTest --tests '*GroupSimRun*' --rerun -i`
 */
class GroupSimRun {
    private val cases by lazy {
        mapOf<String, (Int) -> GroupCase>(
            "a1" to { n -> GroupCase(n, central = 1) },
            "a3" to { n -> GroupCase(n) },
            "b" to { n -> GroupCase(n, Place.ThreeClusters) },
            "c" to { n -> GroupCase(n, halfAway = true) },
            "d" to { n -> GroupCase(n, strangers = 10) },
            "d0" to { n -> GroupCase(n, strangers = 10, groupTalks = false) },
            "a1slow" to { n -> GroupCase(n, central = 1, oneLinkAtATime = true) },
            "a3slow" to { n -> GroupCase(n, oneLinkAtATime = true) },
            "bslow" to { n -> GroupCase(n, Place.ThreeClusters, oneLinkAtATime = true) },
            // A lively group: a text every 2 s.
            "a3busy" to { n -> GroupCase(n, texts = 150, everyS = 2) },
            "bbusy" to { n -> GroupCase(n, Place.ThreeClusters, texts = 150, everyS = 2) },
            // The Live area: somebody writes every second.
            "live1" to { n -> GroupCase(n, central = 1, live = true, texts = 300, everyS = 1) },
            "live" to { n -> GroupCase(n, live = true, texts = 300, everyS = 1) },
            "liveb" to { n -> GroupCase(n, Place.ThreeClusters, live = true, texts = 300, everyS = 1) },
            "livef" to { n -> GroupCase(n, Place.Field, live = true, texts = 300, everyS = 1) },
            "livefslow" to
                { n ->
                    GroupCase(n, Place.Field, live = true, texts = 300, everyS = 1, oneLinkAtATime = true)
                },
            // Announces only.
            "quietf" to { n -> GroupCase(n, Place.Field, groupTalks = false) },
            "f" to { n -> GroupCase(n, Place.Field) },
            "bd" to { n -> GroupCase(n, Place.ThreeClusters, strangers = 10) },
            "bd0" to { n -> GroupCase(n, Place.ThreeClusters, strangers = 10, groupTalks = false) },
            // Proposals.
            "a1-ask" to { n -> GroupCase(n, central = 1, rules = ask) },
            "a3-ask" to { n -> GroupCase(n, rules = ask) },
            "b-ask" to { n -> GroupCase(n, Place.ThreeClusters, rules = ask) },
            "c-ask" to { n -> GroupCase(n, halfAway = true, rules = ask) },
            "a3slow-ask" to { n -> GroupCase(n, oneLinkAtATime = true, rules = ask) },
            "bslow-ask" to { n -> GroupCase(n, Place.ThreeClusters, oneLinkAtATime = true, rules = ask) },
            "bbusy-ask" to { n -> GroupCase(n, Place.ThreeClusters, texts = 150, everyS = 2, rules = ask) },
            "a3busy-ask" to { n -> GroupCase(n, texts = 150, everyS = 2, rules = ask) },
            "a1-calm" to { n -> GroupCase(n, central = 1, rules = calm) },
            "a3-calm" to { n -> GroupCase(n, rules = calm) },
            "b-calm" to { n -> GroupCase(n, Place.ThreeClusters, rules = calm) },
            "c-calm" to { n -> GroupCase(n, halfAway = true, rules = calm) },
            "a3slow-calm" to { n -> GroupCase(n, oneLinkAtATime = true, rules = calm) },
            "bslow-calm" to { n -> GroupCase(n, Place.ThreeClusters, oneLinkAtATime = true, rules = calm) },
            "bbusy-calm" to { n -> GroupCase(n, Place.ThreeClusters, texts = 150, everyS = 2, rules = calm) },
            "a3busy-calm" to { n -> GroupCase(n, texts = 150, everyS = 2, rules = calm) },
        )
    }

    private val ask = GroupRules(askNeighbor = true)

    /** The same, and "what I have" after 10 to 30 s, the first repeat after 40 s, and it names who lacks the text. */
    private val calm =
        GroupRules(
            ackMs = 10_000L..30_000L,
            repeatMs = listOf(40_000, 80_000, 160_000, 300_000),
            repeatNames = true,
            askNeighbor = true,
        )

    @Test
    fun table() {
        val names = System.getenv("GROUP_SIM")?.split(",") ?: return
        val sizes = (System.getenv("GROUP_SIZES") ?: "16,32,50").split(",").map(String::toInt)
        val seeds = (System.getenv("GROUP_SEEDS") ?: "20").toInt()
        val pool = Executors.newFixedThreadPool(3)
        for (name in names) for (n in sizes) {
            val from = System.nanoTime()
            val runs =
                (1L..seeds)
                    .map { seed -> pool.submit(Callable { one(cases.getValue(name)(n), seed) }) }
                    .map { it.get() }
            println(
                "GROUP $name $n (${runs.size} seeds, ${(System.nanoTime() - from) / 1_000_000_000} s): ${runs.report()}",
            )
        }
        pool.shutdown()
    }

    private fun one(case: GroupCase, seed: Long): GroupResult {
        var result: GroupResult? = null
        runTest(timeout = 120.minutes) { result = GroupSim(this, case, seed).run() }
        return result!!
    }
}
