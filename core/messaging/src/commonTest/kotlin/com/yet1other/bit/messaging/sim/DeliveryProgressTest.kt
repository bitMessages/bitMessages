package com.yet1other.bit.messaging.sim

import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** `delivering` is what an iPhone stays awake for: true until the last ack, never for what cannot go now. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeliveryProgressTest {

    private suspend fun TestScope.pair(
        of: PeerCapabilities = PeerCapabilities.SUPPORTED,
    ): Triple<SimNode, SimNode, SimAir> {
        val air = SimAir(backgroundScope, 7) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 71).also { it.start() }
        val b = SimNode("B", air, this, 72, capabilities = of).also { it.start() }
        awaitUntil("a session", maxMs = 60_000) {
            a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
        }
        settle()
        return Triple(a, b, air)
    }

    private fun TestScope.settle() {
        advanceTimeBy(5_000)
        runCurrent()
    }

    @Test
    fun itIsTrueFromTheSendToTheLastAck() = runTest {
        val (a, b) = pair()
        assertFalse(a.runtime.delivering.value, "nothing sent yet")

        val chat = a.chatWith(b)
        repeat(3) { a.send(chat, "text $it") }
        runCurrent()
        assertTrue(a.runtime.delivering.value)

        awaitUntil("the last ack", maxMs = 30_000, stepMs = 1) {
            val open = a.sentStatus().values.any { it != "DELIVERED" }
            // The entry goes a moment before the row says so.
            if (!a.runtime.delivering.value)
                assertEquals(0, a.runtime.diagnostics().openDeliveries, "open, but not delivering")
            !open
        }
        assertFalse(a.runtime.delivering.value)
    }

    @Test
    fun aMessageForAPeerOutOfReachDoesNotCount() = runTest {
        val (a, b) = pair()
        val chat = a.chatWith(b)
        b.kill()
        awaitUntil("B is out of reach") { a.runtime.nearby.value.isEmpty() }

        a.send(chat, "for later")
        runCurrent()

        // A peer that just went keeps its session for a few minutes, as its link may come right back.
        awaitUntil("B has no path any more", maxMs = 5 * 60_000L) { !a.runtime.delivering.value }
        assertEquals(1, a.runtime.diagnostics().openDeliveries)

        b.start()
        awaitUntil("delivered") { a.sentStatus()["for later"] == "DELIVERED" }
        assertFalse(a.runtime.delivering.value)
    }

    @Test
    fun aReactionForAPeerThatDoesNotTakeThemDoesNotCount() = runTest {
        val (a, b) = pair(of = PeerCapabilities.NONE)
        val message = a.send(a.chatWith(b), "hello")
        awaitUntil("delivered", maxMs = 30_000) { a.sentStatus()["hello"] == "DELIVERED" }

        a.react(message, "👍")
        settle()

        assertEquals(1, a.runtime.diagnostics().openDeliveries)
        assertFalse(a.runtime.delivering.value)
    }
}
