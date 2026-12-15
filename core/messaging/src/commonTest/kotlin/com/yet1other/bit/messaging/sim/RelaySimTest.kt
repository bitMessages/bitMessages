package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/** Three phones: A and B reach each other only through R. */
class RelaySimTest {
    @Test
    fun aPeerThatRestartedBehindARelayGetsTheNextTextAfterAMissedDeliveryAck() = runTest(timeout = 5.minutes) {
        // Review 3.5 finding 3: B restarts out of A's range. A keeps its session (heard within 3 min) and seals to keys
        // that B no longer has; B cannot say so. A's missed DELIVERY_ACK must start a handshake beside the session.
        val air = SimAir(backgroundScope, 7) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 7 * 31 + 1).also { it.start() }
        val r = SimNode("R", air, this, 7 * 31 + 3).also { it.start() }
        val b = SimNode("B", air, this, 7 * 31 + 2).also { it.start() }
        awaitUntil("A and B have a session", maxMs = 60_000) {
            b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
        }
        val chat = a.chatWith(b)
        a.send(chat, "before")
        awaitUntil("delivered directly", maxMs = 30_000) { a.sentStatus()["before"] == "DELIVERED" }

        air.setInRange("A", "B", false)
        awaitUntil("A and B only through R", maxMs = 60_000) {
            b.self !in a.runtime.nearby.value && r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
        }
        advanceTimeBy(5_000)
        b.kill()
        advanceTimeBy(1_000)
        runCurrent()
        b.start()
        awaitUntil("B is back next to R", maxMs = 60_000) { r.self in b.runtime.nearby.value }
        advanceTimeBy(30_000) // nothing of B opened at A for more than 30 s: A may doubt the session
        runCurrent()

        val handshakes = a.runtime.diagnostics().sessions.handshakesStarted
        a.send(chat, "after the restart")
        awaitUntil("delivered over R after the restart", maxMs = 90_000) { a.sentStatus()["after the restart"] == "DELIVERED" }
        assertEquals(listOf("before", "after the restart"), b.received().sorted().let { listOf("before") + (it - "before") })
        assertEquals(handshakes + 1, a.runtime.diagnostics().sessions.handshakesStarted, "one handshake beside the session")
    }
}
