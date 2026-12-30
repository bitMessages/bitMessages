package com.yet1other.bit.messaging.sim

import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * No ack stays owed for good. A text right after the link-up, while duplicate links close and the direct one goes: the
 * ack's resend can find no route for a moment. Nobody asks for it again when the sender has the first one already.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OwedAckSimTest {

    @Test
    fun anAckWhoseLinkIsReplacedIsNotOwedForGood() {
        // Each stalls without Inbox.unsent: all that do of the seeds 1..60. A change in core:mesh moves them; then look
        // again.
        for (seed in listOf(22L, 30, 37, 47)) settles(seed, afterMs = 0)
        for (seed in listOf(6L, 9, 11, 22, 30, 33)) settles(seed, afterMs = 1_000)
    }

    private fun settles(seed: Long, afterMs: Long) =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
            val a = SimNode("A", air, this, seed * 31 + 1).also { it.start() }
            SimNode("R", air, this, seed * 31 + 3).start()
            val b = SimNode("B", air, this, seed * 31 + 2).also { it.start() }
            awaitUntil("A and B have a session", maxMs = 60_000) {
                b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
            }
            air.setInRange("A", "B", false)
            advanceTimeBy(afterMs)
            a.send(a.chatWith(b), "hi")
            awaitUntil("seed $seed: delivered", maxMs = 5 * 60_000) { a.sentStatus()["hi"] == "DELIVERED" }
            // An ack and its two resends take 90 s; then it is done, hop-acked or given up.
            awaitUntil("seed $seed: nothing owed", maxMs = 120_000) { b.owedAcks(a) == 0 }
            assertEquals(listOf("hi"), b.received())
        }
}
