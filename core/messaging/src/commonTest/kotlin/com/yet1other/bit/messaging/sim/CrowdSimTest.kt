package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest

class CrowdSimTest {
    @Test
    fun twentyPhonesThatStartTogetherNextToOneAllGetSessionsWithinTheCap() =
        runTest(timeout = 5.minutes) {
            // Review 3.5 findings 5 and 13: 20 peers, out of range of each other, start in the same ms next to X. With
            // the
            // jitter their repeats do not come back together, so the answer cap (16 at once) is never hit by more than
            // one burst.
            val air = SimAir(backgroundScope, 21) { testScheduler.currentTime }
            val names = List(20) { "P$it" }
            for (i in names.indices) for (j in i + 1 until names.size) air.setInRange(names[i], names[j], false)
            val x = SimNode("X", air, this, 21L * 31).also { it.start() }
            val peers = names.mapIndexed { i, name -> SimNode(name, air, this, 21L * 31 + 1 + i) }
            peers.forEach { it.start() }
            awaitUntil("all 20 have a session with X", maxMs = 120_000) {
                x.runtime.nearby.value.size == 20 && peers.all { x.self in it.runtime.nearby.value }
            }
            val limited = x.runtime.diagnostics().sessions.handshakesLimited
            println("crowd: X refused $limited requests at its cap")
            assertTrue(limited <= 16, "at most one burst over the cap: $limited")
            assertEquals(20, x.runtime.diagnostics().sessions.handshakesCompleted.coerceAtMost(20))
        }
}
